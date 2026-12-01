"""Export the DRScan EfficientNet-B0 checkpoint for fully offline Android inference.

The ONNX input is a cropped 384x384 RGB image in [0, 1]. Ben Graham contrast
enhancement and ImageNet normalization are embedded in the exported graph.
"""

from __future__ import annotations

import argparse
import json
import random
import shutil
from pathlib import Path

import cv2
import numpy as np
import onnx
import onnxruntime as ort
import pandas as pd
import timm
import torch
from torch import nn
from torch.nn import functional as F

ROOT = Path(__file__).resolve().parents[1]
CHECKPOINT = ROOT / "models" / "drscan_effnet_b0.pth"
TRAIN_IMAGES = ROOT / "data" / "train_images"
PROCESSED_IMAGES = ROOT / "data" / "processed"
TEST_SPLIT = ROOT / "data" / "test_split.csv"
ANDROID_ASSETS = ROOT / "android-app" / "app" / "src" / "main" / "assets"
IMAGE_SIZE = 384
MEAN = (0.485, 0.456, 0.406)
STD = (0.229, 0.224, 0.225)
GAUSSIAN_SIGMA = 10.0
GAUSSIAN_KERNEL_SIZE = 61


def gaussian_kernel(size: int, sigma: float) -> torch.Tensor:
    coords = torch.arange(size, dtype=torch.float32) - (size - 1) / 2
    one_d = torch.exp(-(coords**2) / (2 * sigma**2))
    one_d = one_d / one_d.sum()
    return one_d / one_d.sum()


class MobileInputWrapper(nn.Module):
    """Add Graham filtering and ImageNet normalization ahead of timm EfficientNet."""

    def __init__(self, model: nn.Module) -> None:
        super().__init__()
        self.model = model
        kernel = gaussian_kernel(GAUSSIAN_KERNEL_SIZE, GAUSSIAN_SIGMA)
        self.register_buffer("blur_kernel_x", kernel.view(1, 1, 1, GAUSSIAN_KERNEL_SIZE).repeat(3, 1, 1, 1))
        self.register_buffer("blur_kernel_y", kernel.view(1, 1, GAUSSIAN_KERNEL_SIZE, 1).repeat(3, 1, 1, 1))
        self.register_buffer("mean", torch.tensor(MEAN, dtype=torch.float32).view(1, 3, 1, 1))
        self.register_buffer("std", torch.tensor(STD, dtype=torch.float32).view(1, 3, 1, 1))

    def forward(self, image: torch.Tensor) -> tuple[torch.Tensor, torch.Tensor]:
        radius = GAUSSIAN_KERNEL_SIZE // 2
        padded_x = F.pad(image, (radius, radius, 0, 0), mode="reflect")
        blurred_x = F.conv2d(padded_x, self.blur_kernel_x, groups=3)
        padded_y = F.pad(blurred_x, (0, 0, radius, radius), mode="reflect")
        blurred = F.conv2d(padded_y, self.blur_kernel_y, groups=3)
        enhanced = torch.clamp(4.0 * image - 4.0 * blurred + 0.5, 0.0, 1.0)
        normalized = (enhanced - self.mean) / self.std
        feature_maps = self.model.forward_features(normalized)
        logits = self.model.forward_head(feature_maps)
        return logits, feature_maps


def load_checkpoint() -> tuple[nn.Module, dict]:
    if not CHECKPOINT.is_file():
        raise FileNotFoundError(f"Model checkpoint not found: {CHECKPOINT}")
    checkpoint = torch.load(CHECKPOINT, map_location="cpu", weights_only=False)
    model = timm.create_model("efficientnet_b0", pretrained=False, num_classes=5)
    model.load_state_dict(checkpoint.get("model_state_dict", checkpoint))
    model.eval()
    return model, checkpoint


def cropped_rgb_01(path: Path) -> tuple[np.ndarray, np.ndarray]:
    """Return uncooked cropped/resized RGB [0,1] plus training-preprocessed RGB."""
    bgr = cv2.imread(str(path), cv2.IMREAD_COLOR)
    if bgr is None:
        raise RuntimeError(f"Could not read fundus image: {path}")
    gray = cv2.cvtColor(bgr, cv2.COLOR_BGR2GRAY)
    threshold = max(8, int(gray.max() * 0.05))
    ys, xs = np.where(gray > threshold)
    if xs.size:
        bgr = bgr[int(ys.min()):int(ys.max()) + 1, int(xs.min()):int(xs.max()) + 1]
    resized = cv2.resize(bgr, (IMAGE_SIZE, IMAGE_SIZE), interpolation=cv2.INTER_AREA)
    raw_rgb = cv2.cvtColor(resized, cv2.COLOR_BGR2RGB).astype(np.float32) / 255.0
    blurred = cv2.GaussianBlur(resized, (0, 0), sigmaX=GAUSSIAN_SIGMA, sigmaY=GAUSSIAN_SIGMA)
    graham_bgr = cv2.addWeighted(resized, 4.0, blurred, -4.0, 128.0)
    graham_rgb = cv2.cvtColor(graham_bgr, cv2.COLOR_BGR2RGB).astype(np.float32) / 255.0
    return raw_rgb, graham_rgb


def chw_tensor(rgb: np.ndarray) -> torch.Tensor:
    normalized = (rgb - np.asarray(MEAN, dtype=np.float32)) / np.asarray(STD, dtype=np.float32)
    return torch.from_numpy(np.ascontiguousarray(normalized.transpose(2, 0, 1))).unsqueeze(0)


def export(model: nn.Module, checkpoint: dict, onnx_path: Path, weights_path: Path) -> None:
    wrapped = MobileInputWrapper(model).eval()
    dummy = torch.zeros(1, 3, IMAGE_SIZE, IMAGE_SIZE, dtype=torch.float32)
    onnx_path.parent.mkdir(parents=True, exist_ok=True)
    torch.onnx.export(
        wrapped,
        (dummy,),
        str(onnx_path),
        export_params=True,
        opset_version=17,
        do_constant_folding=True,
        input_names=["image"],
        output_names=["logits", "feature_maps"],
        dynamic_axes={"image": {0: "batch"}, "logits": {0: "batch"}, "feature_maps": {0: "batch"}},
        dynamo=False,
    )
    onnx.checker.check_model(onnx.load(str(onnx_path)))

    classifier = model.get_classifier()
    weights = {
        "model_version": "efficientnet_b0_drscan_epoch_" + str(checkpoint.get("epoch", "unknown")),
        "epoch": checkpoint.get("epoch"),
        "validation_qwk": checkpoint.get("val_qwk"),
        "num_classes": 5,
        "feature_channels": int(classifier.in_features),
        "class_names": ["No DR", "Mild", "Moderate", "Severe", "Proliferative"],
        "weights": classifier.weight.detach().cpu().tolist(),
        "bias": classifier.bias.detach().cpu().tolist(),
    }
    weights_path.parent.mkdir(parents=True, exist_ok=True)
    weights_path.write_text(json.dumps(weights, separators=(",", ":")), encoding="utf-8")


def compare_predictions(model: nn.Module, onnx_path: Path, count: int = 20) -> float:
    if not TEST_SPLIT.is_file():
        raise FileNotFoundError(f"Test split missing: {TEST_SPLIT}")
    rows = pd.read_csv(TEST_SPLIT)
    if len(rows) < count:
        raise ValueError(f"Need at least {count} test rows; found {len(rows)}")
    samples = rows.sample(n=count, random_state=42).reset_index(drop=True)
    session = ort.InferenceSession(str(onnx_path), providers=["CPUExecutionProvider"])
    matches = 0
    for row in samples.itertuples(index=False):
        identifier = str(row.id_code)
        original_path = TRAIN_IMAGES / f"{identifier}.png"
        processed_path = PROCESSED_IMAGES / f"{identifier}.png"
        if not processed_path.is_file():
            raise FileNotFoundError(f"Processed test image missing: {processed_path}")
        raw_rgb, _ = cropped_rgb_01(original_path)
        onnx_input = np.ascontiguousarray(raw_rgb.transpose(2, 0, 1)[None, ...], dtype=np.float32)
        onnx_logits = session.run(["logits"], {"image": onnx_input})[0]
        processed_bgr = cv2.imread(str(processed_path), cv2.IMREAD_COLOR)
        processed_rgb = cv2.cvtColor(processed_bgr, cv2.COLOR_BGR2RGB).astype(np.float32) / 255.0
        with torch.inference_mode():
            pytorch_logits = model(chw_tensor(processed_rgb))
        if int(np.argmax(onnx_logits[0])) == int(pytorch_logits.argmax(dim=1).item()):
            matches += 1
    rate = matches / count
    print(f"Prediction matches: {matches}/{count} ({rate:.1%})")
    return rate


def main() -> None:
    parser = argparse.ArgumentParser(description=__doc__)
    parser.add_argument("--count", type=int, default=20, help="number of held-out images for parity check")
    parser.add_argument("--onnx-out", type=Path, default=ANDROID_ASSETS / "drscan.onnx")
    parser.add_argument("--weights-out", type=Path, default=ANDROID_ASSETS / "classifier_weights.json")
    args = parser.parse_args()
    random.seed(42)
    np.random.seed(42)
    torch.manual_seed(42)
    model, checkpoint = load_checkpoint()
    export(model, checkpoint, args.onnx_out, args.weights_out)
    match_rate = compare_predictions(model, args.onnx_out, args.count)
    print(f"ONNX model: {args.onnx_out} ({args.onnx_out.stat().st_size / 1024 / 1024:.2f} MB)")
    print(f"Classifier weights: {args.weights_out}")
    if match_rate < 0.9:
        raise SystemExit("Prediction parity is below 90%; investigate preprocessing/export before using the mobile model.")


if __name__ == "__main__":
    main()
