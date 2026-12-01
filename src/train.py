"""Fine-tune EfficientNet-B0 for five-class diabetic retinopathy grading."""

from __future__ import annotations

import csv
import math
import random
from pathlib import Path

import cv2
import matplotlib
matplotlib.use("Agg")
import matplotlib.pyplot as plt
import numpy as np
import pandas as pd
import timm
import torch
from sklearn.metrics import cohen_kappa_score
from torch import nn
from torch.utils.data import DataLoader, Dataset
from tqdm import tqdm


ROOT = Path(__file__).resolve().parents[1]
DATA_DIR = ROOT / "data"
IMAGE_DIR = DATA_DIR / "processed"
TRAIN_CSV = DATA_DIR / "train_split.csv"
VAL_CSV = DATA_DIR / "val_split.csv"
MODEL_PATH = ROOT / "models" / "drscan_effnet_b0.pth"
LOG_PATH = ROOT / "results" / "training_log.csv"
CURVES_PATH = ROOT / "results" / "training_curves.png"
IMAGE_SIZE = 384
EPOCHS = 20
INITIAL_BATCH_SIZE = 16
SEED = 42
MEAN = np.array([0.485, 0.456, 0.406], dtype=np.float32)
STD = np.array([0.229, 0.224, 0.225], dtype=np.float32)


def seed_everything(seed: int = SEED) -> None:
    random.seed(seed)
    np.random.seed(seed)
    torch.manual_seed(seed)
    torch.cuda.manual_seed_all(seed)


class FundusDataset(Dataset):
    def __init__(self, csv_path: Path, augment: bool = False) -> None:
        self.rows = pd.read_csv(csv_path)
        self.augment = augment

    def __len__(self) -> int:
        return len(self.rows)

    def __getitem__(self, index: int) -> tuple[torch.Tensor, torch.Tensor]:
        row = self.rows.iloc[index]
        path = IMAGE_DIR / f"{row.id_code}.png"
        image = cv2.imread(str(path), cv2.IMREAD_COLOR)
        if image is None:
            raise FileNotFoundError(f"Could not read processed image: {path}")
        image = cv2.cvtColor(image, cv2.COLOR_BGR2RGB)
        if image.shape[:2] != (IMAGE_SIZE, IMAGE_SIZE):
            image = cv2.resize(image, (IMAGE_SIZE, IMAGE_SIZE), interpolation=cv2.INTER_AREA)

        if self.augment:
            if random.random() < 0.5:
                image = cv2.flip(image, 1)
            if random.random() < 0.5:
                image = cv2.flip(image, 0)
            angle = random.uniform(-30.0, 30.0)
            matrix = cv2.getRotationMatrix2D((IMAGE_SIZE / 2, IMAGE_SIZE / 2), angle, 1.0)
            image = cv2.warpAffine(image, matrix, (IMAGE_SIZE, IMAGE_SIZE), borderMode=cv2.BORDER_REFLECT_101)
            alpha = random.uniform(0.8, 1.2)
            beta = random.uniform(-20.0, 20.0)
            image = cv2.convertScaleAbs(image, alpha=alpha, beta=beta)

        array = image.astype(np.float32) / 255.0
        array = (array - MEAN) / STD
        tensor = torch.from_numpy(np.ascontiguousarray(array.transpose(2, 0, 1)))
        return tensor, torch.tensor(int(row.diagnosis), dtype=torch.long)


def make_loaders(batch_size: int) -> tuple[DataLoader, DataLoader]:
    train_ds = FundusDataset(TRAIN_CSV, augment=True)
    val_ds = FundusDataset(VAL_CSV, augment=False)
    kwargs = dict(batch_size=batch_size, num_workers=0, pin_memory=True)
    return (
        DataLoader(train_ds, shuffle=True, **kwargs),
        DataLoader(val_ds, shuffle=False, **kwargs),
    )


def get_class_weights() -> torch.Tensor:
    labels = pd.read_csv(TRAIN_CSV)["diagnosis"].astype(int).to_numpy()
    counts = np.bincount(labels, minlength=5)
    weights = len(labels) / (5.0 * np.maximum(counts, 1))
    return torch.tensor(weights, dtype=torch.float32)


def validate(model: nn.Module, loader: DataLoader, criterion: nn.Module, device: torch.device) -> tuple[float, float, float]:
    model.eval()
    loss_sum = 0.0
    total = 0
    predictions: list[int] = []
    targets: list[int] = []
    with torch.inference_mode():
        for images, labels in tqdm(loader, desc="Validation", leave=False):
            images = images.to(device, non_blocking=True)
            labels = labels.to(device, non_blocking=True)
            with torch.autocast(device_type="cuda", dtype=torch.float16, enabled=device.type == "cuda"):
                logits = model(images)
                loss = criterion(logits, labels)
            loss_sum += loss.item() * labels.size(0)
            total += labels.size(0)
            predictions.extend(logits.argmax(dim=1).cpu().tolist())
            targets.extend(labels.cpu().tolist())
    accuracy = float(np.mean(np.asarray(predictions) == np.asarray(targets)))
    kappa = float(cohen_kappa_score(targets, predictions, weights="quadratic"))
    return loss_sum / max(total, 1), accuracy, kappa


def plot_curves(log: list[dict[str, float]]) -> None:
    frame = pd.DataFrame(log)
    fig, axes = plt.subplots(1, 3, figsize=(15, 4.5))
    axes[0].plot(frame.epoch, frame.train_loss, label="Train")
    axes[0].plot(frame.epoch, frame.val_loss, label="Validation")
    axes[0].set_title("Loss")
    axes[0].legend()
    axes[1].plot(frame.epoch, frame.val_accuracy, color="tab:green")
    axes[1].set_title("Validation accuracy")
    axes[2].plot(frame.epoch, frame.val_qwk, color="tab:purple")
    axes[2].set_title("Validation quadratic weighted kappa")
    for axis in axes:
        axis.set_xlabel("Epoch")
        axis.grid(True, alpha=0.25)
    fig.tight_layout()
    fig.savefig(CURVES_PATH, dpi=160)
    plt.close(fig)


def main() -> None:
    for required in (TRAIN_CSV, VAL_CSV, IMAGE_DIR):
        if not required.exists():
            raise FileNotFoundError(f"Preprocessing output is missing: {required}")

    seed_everything()
    if not torch.cuda.is_available():
        raise RuntimeError("CUDA is unavailable; refusing to begin GPU training")
    device = torch.device("cuda:0")
    print(f"CUDA available: {torch.cuda.is_available()}")
    print(f"GPU: {torch.cuda.get_device_name(0)}")
    print(f"PyTorch: {torch.__version__}")

    batch_size = INITIAL_BATCH_SIZE
    try:
        train_loader, val_loader = make_loaders(batch_size)
        model = timm.create_model("efficientnet_b0", pretrained=True, num_classes=5).to(device)
        # Probe one representative training batch before committing to a batch size.
        model.train()
        images, labels = next(iter(train_loader))
        probe_optimizer = torch.optim.AdamW(model.parameters(), lr=1e-4)
        probe_optimizer.zero_grad(set_to_none=True)
        with torch.autocast(device_type="cuda", dtype=torch.float16):
            probe_loss = nn.CrossEntropyLoss(weight=get_class_weights().to(device))(model(images.to(device)), labels.to(device))
        probe_loss.backward()
        probe_optimizer.zero_grad(set_to_none=True)
        del images, labels, probe_loss, probe_optimizer
        torch.cuda.empty_cache()
    except torch.cuda.OutOfMemoryError:
        if batch_size != 16:
            raise
        print("GPU out of memory at batch size 16; retrying with batch size 8.")
        del model
        torch.cuda.empty_cache()
        batch_size = 8
        train_loader, val_loader = make_loaders(batch_size)
        model = timm.create_model("efficientnet_b0", pretrained=True, num_classes=5).to(device)

    print(f"GPU preflight succeeded with batch size {batch_size}; starting training.")
    class_weights = get_class_weights().to(device)
    criterion = nn.CrossEntropyLoss(weight=class_weights)
    optimizer = torch.optim.AdamW(model.parameters(), lr=1e-4)
    scheduler = torch.optim.lr_scheduler.CosineAnnealingLR(optimizer, T_max=EPOCHS)
    scaler = torch.amp.GradScaler("cuda")
    MODEL_PATH.parent.mkdir(parents=True, exist_ok=True)
    LOG_PATH.parent.mkdir(parents=True, exist_ok=True)
    history: list[dict[str, float]] = []
    best_kappa = -math.inf

    for epoch in range(1, EPOCHS + 1):
        model.train()
        running_loss = 0.0
        seen = 0
        progress = tqdm(train_loader, desc=f"Epoch {epoch}/{EPOCHS}")
        for images, labels in progress:
            images = images.to(device, non_blocking=True)
            labels = labels.to(device, non_blocking=True)
            optimizer.zero_grad(set_to_none=True)
            with torch.autocast(device_type="cuda", dtype=torch.float16):
                logits = model(images)
                loss = criterion(logits, labels)
            scaler.scale(loss).backward()
            scaler.step(optimizer)
            scaler.update()
            running_loss += loss.item() * labels.size(0)
            seen += labels.size(0)
            progress.set_postfix(loss=f"{running_loss / max(seen, 1):.4f}")

        train_loss = running_loss / max(seen, 1)
        val_loss, val_accuracy, val_kappa = validate(model, val_loader, criterion, device)
        scheduler.step()
        record = {
            "epoch": float(epoch),
            "train_loss": train_loss,
            "val_loss": val_loss,
            "val_accuracy": val_accuracy,
            "val_qwk": val_kappa,
            "learning_rate": float(optimizer.param_groups[0]["lr"]),
        }
        history.append(record)
        pd.DataFrame(history).to_csv(LOG_PATH, index=False, float_format="%.6f")
        plot_curves(history)
        print(
            f"Epoch {epoch:02d}/{EPOCHS} | train_loss={train_loss:.4f} | "
            f"val_loss={val_loss:.4f} | val_accuracy={val_accuracy:.4f} | val_qwk={val_kappa:.4f}",
            flush=True,
        )
        if val_kappa > best_kappa:
            best_kappa = val_kappa
            torch.save(
                {
                    "model_name": "efficientnet_b0",
                    "num_classes": 5,
                    "image_size": IMAGE_SIZE,
                    "mean": MEAN.tolist(),
                    "std": STD.tolist(),
                    "epoch": epoch,
                    "val_qwk": val_kappa,
                    "model_state_dict": model.state_dict(),
                },
                MODEL_PATH,
            )
            print(f"Saved new best model (QWK={best_kappa:.4f}) to {MODEL_PATH}", flush=True)

    print(f"Training complete. Best validation QWK: {best_kappa:.4f}")
    print(f"Training log: {LOG_PATH}")
    print(f"Training curves: {CURVES_PATH}")
    print(f"Best checkpoint: {MODEL_PATH}")


if __name__ == "__main__":
    main()
