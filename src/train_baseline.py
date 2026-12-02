"""Train a four-block CNN baseline from scratch for five-class DR grading."""
from __future__ import annotations

import math
import sys
from pathlib import Path

import pandas as pd
import torch
from torch import nn
from tqdm import tqdm

ROOT = Path(__file__).resolve().parents[1]
sys.path.insert(0, str(Path(__file__).resolve().parent))
from train import (  # noqa: E402
    EPOCHS, INITIAL_BATCH_SIZE, SEED, TRAIN_CSV, VAL_CSV,
    get_class_weights, make_loaders, seed_everything, validate,
)

MODEL_PATH = ROOT / "models" / "baseline_cnn.pth"
LOG_PATH = ROOT / "results" / "baseline_training_log.csv"
CURVES_PATH = ROOT / "results" / "baseline_training_curves.png"


def plot_curves(history: list[dict[str, float]]) -> None:
    """Write baseline curves without touching the EfficientNet training plot."""
    import matplotlib
    matplotlib.use("Agg")
    import matplotlib.pyplot as plt

    frame = pd.DataFrame(history)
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


class BaselineCNN(nn.Module):
    """Simple CNN with spatial feature maps suitable for class activation maps."""
    def __init__(self, num_classes: int = 5) -> None:
        super().__init__()
        layers: list[nn.Module] = []
        in_channels = 3
        for out_channels in (32, 64, 128, 256):
            layers.extend([
                nn.Conv2d(in_channels, out_channels, kernel_size=3, padding=1, bias=False),
                nn.BatchNorm2d(out_channels),
                nn.ReLU(inplace=True),
                nn.MaxPool2d(kernel_size=2, stride=2),
            ])
            in_channels = out_channels
        self.features = nn.Sequential(*layers)
        self.pool = nn.AdaptiveAvgPool2d((1, 1))
        self.classifier = nn.Linear(in_channels, num_classes)

    def forward(self, x: torch.Tensor) -> torch.Tensor:
        x = self.features(x)
        x = self.pool(x).flatten(1)
        return self.classifier(x)


def main() -> None:
    for path in (TRAIN_CSV, VAL_CSV, ROOT / "data" / "processed"):
        if not path.exists():
            raise FileNotFoundError(f"Required training input is missing: {path}")
    seed_everything(SEED)
    device = torch.device("cuda:0" if torch.cuda.is_available() else "cpu")
    print(f"Device: {device}; GPU: {torch.cuda.get_device_name(0) if device.type == 'cuda' else 'not used'}")
    batch_size = INITIAL_BATCH_SIZE
    model = None
    try:
        train_loader, val_loader = make_loaders(batch_size)
        model = BaselineCNN().to(device)
        # Probe the intended batch once; use the requested fallback only on OOM.
        model.train()
        probe_images, probe_labels = next(iter(train_loader))
        criterion = nn.CrossEntropyLoss(weight=get_class_weights().to(device))
        with torch.autocast(device_type="cuda", dtype=torch.float16, enabled=device.type == "cuda"):
            probe_loss = criterion(model(probe_images.to(device)), probe_labels.to(device))
        probe_loss.backward()
        model.zero_grad(set_to_none=True)
        del probe_images, probe_labels, probe_loss
        if device.type == "cuda":
            torch.cuda.empty_cache()
    except torch.cuda.OutOfMemoryError:
        if device.type != "cuda" or batch_size != 16:
            raise
        print("GPU out of memory at batch size 16; retrying with batch size 8.", flush=True)
        del model
        torch.cuda.empty_cache()
        batch_size = 8
        train_loader, val_loader = make_loaders(batch_size)
        model = BaselineCNN().to(device)
    except RuntimeError as exc:
        if "out of memory" not in str(exc).lower() or device.type != "cuda" or batch_size != 16:
            raise
        print("GPU out of memory at batch size 16; retrying with batch size 8.", flush=True)
        del model
        torch.cuda.empty_cache()
        batch_size = 8
        train_loader, val_loader = make_loaders(batch_size)
        model = BaselineCNN().to(device)

    class_weights = get_class_weights().to(device)
    criterion = nn.CrossEntropyLoss(weight=class_weights)
    optimizer = torch.optim.AdamW(model.parameters(), lr=1e-4)
    scheduler = torch.optim.lr_scheduler.CosineAnnealingLR(optimizer, T_max=EPOCHS)
    scaler = torch.amp.GradScaler("cuda", enabled=device.type == "cuda")
    MODEL_PATH.parent.mkdir(parents=True, exist_ok=True)
    LOG_PATH.parent.mkdir(parents=True, exist_ok=True)
    history: list[dict[str, float]] = []
    best_kappa = -math.inf

    for epoch in range(1, EPOCHS + 1):
        model.train()
        loss_sum = 0.0
        seen = 0
        progress = tqdm(train_loader, desc=f"Epoch {epoch}/{EPOCHS}")
        for images, labels in progress:
            images = images.to(device, non_blocking=True)
            labels = labels.to(device, non_blocking=True)
            optimizer.zero_grad(set_to_none=True)
            with torch.autocast(device_type="cuda", dtype=torch.float16, enabled=device.type == "cuda"):
                logits = model(images)
                loss = criterion(logits, labels)
            scaler.scale(loss).backward()
            scaler.step(optimizer)
            scaler.update()
            loss_sum += float(loss.item()) * labels.size(0)
            seen += labels.size(0)
            progress.set_postfix(loss=f"{loss_sum / max(seen, 1):.4f}")

        train_loss = loss_sum / max(seen, 1)
        val_loss, val_accuracy, val_kappa = validate(model, val_loader, criterion, device)
        scheduler.step()
        row = {
            "epoch": float(epoch), "train_loss": train_loss, "val_loss": val_loss,
            "val_accuracy": val_accuracy, "val_qwk": val_kappa,
            "learning_rate": float(optimizer.param_groups[0]["lr"]),
        }
        history.append(row)
        pd.DataFrame(history).to_csv(LOG_PATH, index=False, float_format="%.6f")
        plot_curves(history)
        print(f"Epoch {epoch:02d}/{EPOCHS} | train_loss={train_loss:.4f} | val_loss={val_loss:.4f} | val_accuracy={val_accuracy:.4f} | val_qwk={val_kappa:.4f}", flush=True)
        if val_kappa > best_kappa:
            best_kappa = val_kappa
            torch.save({
                "model_name": "baseline_cnn", "num_classes": 5, "image_size": 384,
                "mean": [0.485, 0.456, 0.406], "std": [0.229, 0.224, 0.225],
                "epoch": epoch, "val_qwk": val_kappa, "model_state_dict": model.state_dict(),
            }, MODEL_PATH)
            print(f"Saved best checkpoint (validation QWK={val_kappa:.4f}) to {MODEL_PATH}", flush=True)
    print(f"Training complete; best validation QWK={best_kappa:.4f}; batch size={batch_size}")


if __name__ == "__main__":
    main()
