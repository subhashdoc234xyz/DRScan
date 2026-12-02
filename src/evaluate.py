"""Evaluate DRScan and baseline checkpoints on the held-out test split."""
from __future__ import annotations

import argparse
import json
import platform
import random
import subprocess
import sys
import time
from pathlib import Path

import matplotlib
matplotlib.use("Agg")
import matplotlib.pyplot as plt
import numpy as np
import pandas as pd
import torch
from sklearn.metrics import (accuracy_score, cohen_kappa_score, confusion_matrix,
                             f1_score, precision_recall_fscore_support, roc_auc_score)
from torch import nn
from torch.utils.data import DataLoader

ROOT = Path(__file__).resolve().parents[1]
sys.path.insert(0, str(Path(__file__).resolve().parent))
from train import DATA_DIR, FundusDataset, IMAGE_SIZE, MEAN, STD  # noqa: E402
from train_baseline import BaselineCNN  # noqa: E402

TEST_CSV = ROOT / "data" / "test_split.csv"
MODEL_PATHS = {
    "EfficientNet-B0": ROOT / "models" / "drscan_effnet_b0.pth",
    "Baseline CNN": ROOT / "models" / "baseline_cnn.pth",
}
ONNX_CANDIDATES = [
    ROOT / "drscan.onnx",
    ROOT / "android-app" / "app" / "src" / "main" / "assets" / "drscan.onnx",
    ROOT / "windows-app" / "backend-dist" / "drscan-backend" / "_internal" / "models" / "drscan.onnx",
]


def load_model(checkpoint_path: Path, device: torch.device) -> tuple[nn.Module, dict]:
    checkpoint = torch.load(checkpoint_path, map_location="cpu", weights_only=False)
    model_name = checkpoint.get("model_name", "")
    if model_name == "baseline_cnn":
        model = BaselineCNN(num_classes=int(checkpoint.get("num_classes", 5)))
    elif model_name == "efficientnet_b0":
        import timm
        model = timm.create_model("efficientnet_b0", pretrained=False, num_classes=int(checkpoint.get("num_classes", 5)))
    else:
        raise ValueError(f"Unsupported model_name {model_name!r} in {checkpoint_path}")
    model.load_state_dict(checkpoint["model_state_dict"])
    model.to(device).eval()
    return model, checkpoint


def compute_metrics(y_true: np.ndarray, pred: np.ndarray, probs: np.ndarray, seed: int) -> dict:
    labels = list(range(5))
    p, r, f, support = precision_recall_fscore_support(y_true, pred, labels=labels, zero_division=0)
    hard_ref = pred >= 2
    true_ref = y_true >= 2
    tn = int(np.sum(~true_ref & ~hard_ref))
    fp = int(np.sum(~true_ref & hard_ref))
    fn = int(np.sum(true_ref & ~hard_ref))
    tp = int(np.sum(true_ref & hard_ref))
    def div(a: int, b: int) -> float:
        return float(a / b) if b else 0.0
    referable = {
        "sensitivity": div(tp, tp + fn), "specificity": div(tn, tn + fp),
        "precision": div(tp, tp + fp),
        "auc": float(roc_auc_score(true_ref.astype(int), probs[:, 2:].sum(axis=1))),
        "confusion": {"tn": tn, "fp": fp, "fn": fn, "tp": tp},
    }
    rng = np.random.default_rng(seed)
    boot: dict[str, list[float]] = {key: [] for key in ("sensitivity", "specificity", "precision", "auc")}
    n = len(y_true)
    for _ in range(1000):
        idx = rng.integers(0, n, size=n)
        bt = true_ref[idx]
        bp = hard_ref[idx]
        btp = int(np.sum(bt & bp)); bfn = int(np.sum(bt & ~bp))
        btn = int(np.sum(~bt & ~bp)); bfp = int(np.sum(~bt & bp))
        boot["sensitivity"].append(div(btp, btp + bfn))
        boot["specificity"].append(div(btn, btn + bfp))
        boot["precision"].append(div(btp, btp + bfp))
        if np.unique(bt).size == 2:
            boot["auc"].append(float(roc_auc_score(bt.astype(int)[...], probs[idx, 2:].sum(axis=1))))
    referable["bootstrap_95_ci"] = {
        key: [float(np.percentile(values, 2.5)), float(np.percentile(values, 97.5))]
        for key, values in boot.items()
    }
    cm = confusion_matrix(y_true, pred, labels=labels)
    return {
        "accuracy": float(accuracy_score(y_true, pred)),
        "quadratic_weighted_kappa": float(cohen_kappa_score(y_true, pred, weights="quadratic")),
        "macro_f1": float(f1_score(y_true, pred, labels=labels, average="macro", zero_division=0)),
        "per_class": {
            str(i): {"precision": float(p[i]), "recall": float(r[i]), "f1": float(f[i]), "support": int(support[i])}
            for i in labels
        },
        "referable_dr": referable,
        "confusion_matrix": cm.tolist(),
    }


def save_confusion(cm: list[list[int]], model_label: str, output: Path) -> None:
    fig, ax = plt.subplots(figsize=(6, 5))
    image = ax.imshow(cm, cmap="Blues")
    ax.set(title=f"{model_label} — test confusion matrix", xlabel="Predicted grade", ylabel="True grade", xticks=range(5), yticks=range(5))
    for i in range(5):
        for j in range(5):
            ax.text(j, i, str(cm[i][j]), ha="center", va="center", color="black")
    fig.colorbar(image, ax=ax)
    fig.tight_layout()
    fig.savefig(output, dpi=160)
    plt.close(fig)


def measure_cpu_latency(model: nn.Module, images: torch.Tensor) -> dict:
    model = model.to("cpu").eval()
    sample = images[:1].contiguous()
    with torch.inference_mode():
        for _ in range(10):
            model(sample)
        timings = []
        for i in range(100):
            item = images[i % len(images): i % len(images) + 1].contiguous()
            start = time.perf_counter()
            model(item)
            timings.append((time.perf_counter() - start) * 1000.0)
    return {"warmup_images": 10, "timed_images": 100,
            "average_ms_per_image": float(np.mean(timings)),
            "median_ms_per_image": float(np.median(timings))}


def main() -> None:
    parser = argparse.ArgumentParser()
    parser.add_argument("--bootstrap-repeats", type=int, default=1000)
    args = parser.parse_args()
    if args.bootstrap_repeats != 1000:
        raise ValueError("This report is defined to use exactly 1,000 bootstrap repeats")
    if not TEST_CSV.exists():
        raise FileNotFoundError(TEST_CSV)
    device = torch.device("cuda:0" if torch.cuda.is_available() else "cpu")
    test_dataset = FundusDataset(TEST_CSV, augment=False)
    loader = DataLoader(test_dataset, batch_size=16, shuffle=False, num_workers=0)
    y_true = pd.read_csv(TEST_CSV)["diagnosis"].astype(int).to_numpy()
    images_all: list[torch.Tensor] = []
    for images, _ in loader:
        images_all.append(images)
    images_cpu = torch.cat(images_all, dim=0)
    cpu_name = platform.processor() or platform.machine()
    if platform.system() == "Windows":
        try:
            cpu_name = subprocess.check_output(
                ["powershell", "-NoProfile", "-Command", "(Get-CimInstance Win32_Processor | Select-Object -First 1 -ExpandProperty Name)"],
                text=True, stderr=subprocess.DEVNULL,
            ).strip() or cpu_name
        except (OSError, subprocess.CalledProcessError):
            pass
    gpu_name = torch.cuda.get_device_name(0) if torch.cuda.is_available() else None
    onnx_path = next((p for p in ONNX_CANDIDATES if p.is_file()), None)
    onnx_size_mb = onnx_path.stat().st_size / (1024**2) if onnx_path else None
    records: dict[str, dict] = {}
    csv_rows: list[dict] = []

    for seed, (label, checkpoint_path) in enumerate(MODEL_PATHS.items(), start=1):
        if not checkpoint_path.is_file():
            raise FileNotFoundError(f"Required checkpoint is missing: {checkpoint_path}")
        model, checkpoint = load_model(checkpoint_path, device)
        all_probs: list[np.ndarray] = []
        all_preds: list[int] = []
        model.eval()
        with torch.inference_mode():
            for batch, _ in loader:
                batch = batch.to(device)
                with torch.autocast(device_type="cuda", dtype=torch.float16, enabled=device.type == "cuda"):
                    logits = model(batch)
                probs = torch.softmax(logits.float(), dim=1)
                all_probs.append(probs.cpu().numpy())
                all_preds.extend(probs.argmax(dim=1).cpu().tolist())
        probs_np = np.concatenate(all_probs)
        pred_np = np.asarray(all_preds, dtype=int)
        metrics = compute_metrics(y_true, pred_np, probs_np, seed=20261202 + seed)
        latency = measure_cpu_latency(model, images_cpu)
        params = int(sum(parameter.numel() for parameter in model.parameters()))
        checkpoint_mb = checkpoint_path.stat().st_size / (1024**2)
        record = {
            "checkpoint": str(checkpoint_path.relative_to(ROOT)).replace("\\", "/"),
            "selected_epoch": checkpoint.get("epoch"), "test_count": len(y_true),
            "metrics": metrics, "measurements": {
                "parameter_count": params, "checkpoint_size_mb": checkpoint_mb,
                "onnx_path": str(onnx_path.relative_to(ROOT)).replace("\\", "/") if onnx_path else None,
                "onnx_size_mb": onnx_size_mb, "cpu_average_prediction_ms_per_image": latency["average_ms_per_image"],
                "cpu_median_prediction_ms_per_image": latency["median_ms_per_image"],
                "latency_warmup_images": 10, "latency_timed_images": 100,
            },
        }
        records[label] = record
        cm_path = ROOT / "results" / ("efficientnet_test_confusion_matrix.png" if seed == 1 else "baseline_test_confusion_matrix.png")
        save_confusion(metrics["confusion_matrix"], label, cm_path)
        ref = metrics["referable_dr"]
        row = {
            "model": label, "accuracy": metrics["accuracy"], "quadratic_weighted_kappa": metrics["quadratic_weighted_kappa"],
            "macro_f1": metrics["macro_f1"], "referable_sensitivity": ref["sensitivity"],
            "referable_sensitivity_ci_lower": ref["bootstrap_95_ci"]["sensitivity"][0], "referable_sensitivity_ci_upper": ref["bootstrap_95_ci"]["sensitivity"][1],
            "referable_specificity": ref["specificity"], "referable_specificity_ci_lower": ref["bootstrap_95_ci"]["specificity"][0], "referable_specificity_ci_upper": ref["bootstrap_95_ci"]["specificity"][1],
            "referable_precision": ref["precision"], "referable_precision_ci_lower": ref["bootstrap_95_ci"]["precision"][0], "referable_precision_ci_upper": ref["bootstrap_95_ci"]["precision"][1],
            "referable_auc": ref["auc"], "referable_auc_ci_lower": ref["bootstrap_95_ci"]["auc"][0], "referable_auc_ci_upper": ref["bootstrap_95_ci"]["auc"][1],
            "parameter_count": params, "checkpoint_size_mb": checkpoint_mb, "onnx_size_mb": onnx_size_mb,
            "cpu_average_ms_per_image": latency["average_ms_per_image"], "cpu_median_ms_per_image": latency["median_ms_per_image"],
            "cpu_model": cpu_name, "gpu_model": gpu_name,
        }
        for grade, values in metrics["per_class"].items():
            for metric_name in ("precision", "recall", "f1"):
                row[f"grade_{grade}_{metric_name}"] = values[metric_name]
        csv_rows.append(row)
        print(f"{label}: accuracy={metrics['accuracy']:.6f}, QWK={metrics['quadratic_weighted_kappa']:.6f}, macro-F1={metrics['macro_f1']:.6f}")
        print(f"  referable sensitivity={ref['sensitivity']:.6f} CI={ref['bootstrap_95_ci']['sensitivity']}; specificity={ref['specificity']:.6f}; precision={ref['precision']:.6f}; AUC={ref['auc']:.6f}")
        print(f"  parameters={params}, checkpoint={checkpoint_mb:.3f} MB, CPU avg/median={latency['average_ms_per_image']:.3f}/{latency['median_ms_per_image']:.3f} ms")
        del model
        if device.type == "cuda":
            torch.cuda.empty_cache()

    results_dir = ROOT / "results"
    results_dir.mkdir(parents=True, exist_ok=True)
    metadata = {"test_split": "data/test_split.csv", "test_count": len(y_true), "bootstrap_repeats": 1000,
                "latency_method": "CPU model forward only; 10 warm-up images then 100 timed single-image predictions",
                "cpu_model": cpu_name, "gpu_model": gpu_name, "cuda_available": torch.cuda.is_available(),
                "onnx_path": str(onnx_path.relative_to(ROOT)).replace("\\", "/") if onnx_path else None,
                "onnx_size_mb": onnx_size_mb, "models": records}
    (results_dir / "test_metrics.json").write_text(json.dumps(metadata, indent=2), encoding="utf-8")
    comparison = pd.DataFrame(csv_rows)
    comparison.to_csv(results_dir / "comparison.csv", index=False, float_format="%.8f")
    lines = ["# Test metrics and baseline comparison", "", f"Test images: {len(y_true)}. Bootstrap intervals use 1,000 percentile resamples.",
             f"CPU: {cpu_name}. GPU: {gpu_name or 'not available'}.", f"ONNX artifact: {metadata['onnx_path'] or 'not found'} ({onnx_size_mb if onnx_size_mb is not None else 'n/a'} MB).", "",
             "## Overall and referable DR metrics", "",
             "| Model | Accuracy | QWK | Macro F1 | Ref. sensitivity (95% CI) | Ref. specificity (95% CI) | Ref. precision (95% CI) | Ref. AUC (95% CI) | Parameters | .pth MB | ONNX MB | CPU avg ms | CPU median ms |",
             "|---|---:|---:|---:|---:|---:|---:|---:|---:|---:|---:|---:|---:|"]
    for row in csv_rows:
        def ci(metric: str) -> str:
            return f"{row[f'referable_{metric}']:.4f} ({row[f'referable_{metric}_ci_lower']:.4f}–{row[f'referable_{metric}_ci_upper']:.4f})"
        lines.append(f"| {row['model']} | {row['accuracy']:.4f} | {row['quadratic_weighted_kappa']:.4f} | {row['macro_f1']:.4f} | {ci('sensitivity')} | {ci('specificity')} | {ci('precision')} | {ci('auc')} | {row['parameter_count']} | {row['checkpoint_size_mb']:.2f} | {row['onnx_size_mb']:.2f} | {row['cpu_average_ms_per_image']:.2f} | {row['cpu_median_ms_per_image']:.2f} |")
    for label, record in records.items():
        lines += ["", f"## {label}: per-class metrics", "", "| Grade | Precision | Recall | F1 | Support |", "|---:|---:|---:|---:|---:|"]
        for grade, values in record["metrics"]["per_class"].items():
            lines.append(f"| {grade} | {values['precision']:.4f} | {values['recall']:.4f} | {values['f1']:.4f} | {values['support']} |")
        lines += ["", f"Confusion matrix image: `results/{'efficientnet' if label == 'EfficientNet-B0' else 'baseline'}_test_confusion_matrix.png`."]
    (results_dir / "test_metrics.md").write_text("\n".join(lines) + "\n", encoding="utf-8")
    print(f"Saved {results_dir / 'test_metrics.json'}, {results_dir / 'test_metrics.md'}, {results_dir / 'comparison.csv'}")


if __name__ == "__main__":
    main()

