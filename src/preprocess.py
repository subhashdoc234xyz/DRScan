"""Preprocess DRScan fundus images and create stratified data splits."""

from __future__ import annotations

import argparse
from pathlib import Path

import cv2
import numpy as np
import pandas as pd
from sklearn.model_selection import train_test_split
from tqdm import tqdm


PROJECT_ROOT = Path(__file__).resolve().parents[1]
IMAGE_DIR = PROJECT_ROOT / "data" / "train_images"
CSV_PATH = PROJECT_ROOT / "data" / "train.csv"
PROCESSED_DIR = PROJECT_ROOT / "data" / "processed"
RESULTS_DIR = PROJECT_ROOT / "results"
IMAGE_SIZE = (384, 384)
SEED = 42


def crop_black_border(image: np.ndarray) -> np.ndarray:
    """Crop dark outer background while retaining the circular retinal field."""
    if image is None or image.size == 0:
        raise ValueError("Cannot crop an empty image")
    gray = cv2.cvtColor(image, cv2.COLOR_BGR2GRAY)
    # Threshold relative to the brightest center to tolerate dark image edges.
    threshold = max(8, int(gray.max() * 0.05))
    mask = gray > threshold
    ys, xs = np.where(mask)
    if xs.size == 0 or ys.size == 0:
        return image
    x0, x1 = int(xs.min()), int(xs.max()) + 1
    y0, y1 = int(ys.min()), int(ys.max()) + 1
    return image[y0:y1, x0:x1]


def preprocess_image(image: np.ndarray) -> np.ndarray:
    """Crop border, resize, then apply Ben Graham local contrast enhancement."""
    cropped = crop_black_border(image)
    resized = cv2.resize(cropped, IMAGE_SIZE, interpolation=cv2.INTER_AREA)
    blurred = cv2.GaussianBlur(resized, (0, 0), sigmaX=10, sigmaY=10)
    # Graham preprocessing: retain a base brightness while subtracting the blur.
    enhanced = cv2.addWeighted(resized, 4.0, blurred, -4.0, 128.0)
    return enhanced


def make_example_sheet(rows: pd.DataFrame) -> None:
    """Save one raw and processed example for each diagnosis grade."""
    tiles: list[np.ndarray] = []
    tile_w, tile_h = 384, 430
    for grade in range(5):
        example = rows.loc[rows["diagnosis"] == grade].iloc[0]
        filename = f"{example['id_code']}.png"
        raw = cv2.imread(str(IMAGE_DIR / filename), cv2.IMREAD_COLOR)
        processed = cv2.imread(str(PROCESSED_DIR / filename), cv2.IMREAD_COLOR)
        if raw is None or processed is None:
            raise RuntimeError(f"Could not read example image {filename}")
        raw_view = cv2.resize(crop_black_border(raw), IMAGE_SIZE, interpolation=cv2.INTER_AREA)
        raw_view = cv2.copyMakeBorder(raw_view, 30, 0, 0, 0, cv2.BORDER_CONSTANT, value=(255, 255, 255))
        processed_view = cv2.copyMakeBorder(processed, 30, 0, 0, 0, cv2.BORDER_CONSTANT, value=(255, 255, 255))
        cv2.putText(raw_view, "Before", (12, 21), cv2.FONT_HERSHEY_SIMPLEX, 0.58, (0, 0, 0), 1, cv2.LINE_AA)
        cv2.putText(processed_view, "After", (12, 21), cv2.FONT_HERSHEY_SIMPLEX, 0.58, (0, 0, 0), 1, cv2.LINE_AA)
        row = np.hstack((raw_view, processed_view))
        label = np.full((36, tile_w * 2, 3), 255, dtype=np.uint8)
        cv2.putText(label, f"Diagnosis grade {grade} | {filename}", (10, 25), cv2.FONT_HERSHEY_SIMPLEX, 0.6, (0, 0, 0), 1, cv2.LINE_AA)
        tiles.append(np.vstack((label, row)))
    sheet = np.vstack(tiles)
    RESULTS_DIR.mkdir(parents=True, exist_ok=True)
    output = RESULTS_DIR / "preprocessing_examples.png"
    if not cv2.imwrite(str(output), sheet):
        raise RuntimeError(f"Could not write {output}")


def run() -> None:
    if not CSV_PATH.is_file():
        raise FileNotFoundError(f"Training CSV not found: {CSV_PATH}")
    if not IMAGE_DIR.is_dir():
        raise FileNotFoundError(f"Image folder not found: {IMAGE_DIR}")

    rows = pd.read_csv(CSV_PATH)
    required = {"id_code", "diagnosis"}
    if not required.issubset(rows.columns):
        raise ValueError(f"train.csv must contain columns {sorted(required)}")
    rows["id_code"] = rows["id_code"].astype(str)
    rows["diagnosis"] = pd.to_numeric(rows["diagnosis"], errors="raise").astype(int)
    if not rows["diagnosis"].isin(range(5)).all():
        raise ValueError("diagnosis must contain integer grades 0 through 4")
    if rows["id_code"].duplicated().any():
        raise ValueError("train.csv contains duplicate id_code values")

    files = list(IMAGE_DIR.glob("*.png"))
    available = {path.stem for path in files}
    missing = sorted(set(rows["id_code"]) - available)
    extras = sorted(available - set(rows["id_code"]))
    print(f"CSV rows: {len(rows)}")
    print(f"PNG images: {len(files)}")
    print(f"CSV IDs without matching image: {len(missing)}")
    if missing:
        print("First missing IDs:", missing[:10])
        raise FileNotFoundError("Some id_code values have no matching .png image")
    print(f"Images without CSV row: {len(extras)}")
    print("Overall class counts:")
    print(rows["diagnosis"].value_counts().sort_index().to_string())

    PROCESSED_DIR.mkdir(parents=True, exist_ok=True)
    by_stem = {path.stem: path for path in files}
    for identifier in tqdm(rows["id_code"], desc="Preprocessing images", unit="image"):
        source = by_stem[identifier]
        image = cv2.imread(str(source), cv2.IMREAD_COLOR)
        if image is None:
            raise RuntimeError(f"OpenCV could not read {source}")
        result = preprocess_image(image)
        target = PROCESSED_DIR / source.name
        if not cv2.imwrite(str(target), result):
            raise RuntimeError(f"Could not write {target}")

    train, remainder = train_test_split(
        rows, test_size=0.2, random_state=SEED, stratify=rows["diagnosis"]
    )
    validation, test = train_test_split(
        remainder, test_size=0.5, random_state=SEED, stratify=remainder["diagnosis"]
    )
    splits = {
        "train": train.sort_values("id_code").reset_index(drop=True),
        "val": validation.sort_values("id_code").reset_index(drop=True),
        "test": test.sort_values("id_code").reset_index(drop=True),
    }
    for name, frame in splits.items():
        path = PROJECT_ROOT / "data" / f"{name}_split.csv"
        frame.to_csv(path, index=False)
        print(f"\n{name.title()} split: {len(frame)} rows; class counts:")
        print(frame["diagnosis"].value_counts().sort_index().to_string())

    make_example_sheet(rows)
    print(f"\nProcessed images: {len(rows)} in {PROCESSED_DIR}")
    print(f"Example sheet: {RESULTS_DIR / 'preprocessing_examples.png'}")


if __name__ == "__main__":
    parser = argparse.ArgumentParser(description=__doc__)
    parser.parse_args()
    run()
