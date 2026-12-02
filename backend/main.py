"""FastAPI backend for DRScan image screening support."""

from __future__ import annotations

import base64
import os
import sqlite3
from contextlib import asynccontextmanager
from datetime import datetime, timezone
from pathlib import Path
from typing import Any

import cv2
import numpy as np
import timm
import torch
from fastapi import FastAPI, File, Form, HTTPException, UploadFile
from fastapi.middleware.cors import CORSMiddleware
from pydantic import BaseModel
from pytorch_grad_cam import GradCAM
from pytorch_grad_cam.utils.image import show_cam_on_image

from src.preprocess import IMAGE_SIZE, preprocess_image


ROOT = Path(__file__).resolve().parents[1]
MODEL_PATH = ROOT / "models" / "drscan_effnet_b0.pth"
DB_PATH = Path(os.environ.get("DRSCAN_DB_PATH", ROOT / "backend" / "drscan_history.sqlite3"))
GRADE_NAMES = ["No DR", "Mild", "Moderate", "Severe", "Proliferative"]
MEAN = np.array([0.485, 0.456, 0.406], dtype=np.float32)
STD = np.array([0.229, 0.224, 0.225], dtype=np.float32)
DISCLAIMER = "DRScan is a screening support tool and does not replace diagnosis by a qualified eye specialist."


class HealthResponse(BaseModel):
    status: str
    gpu_used: bool
    device: str


def _connect_db() -> sqlite3.Connection:
    DB_PATH.parent.mkdir(parents=True, exist_ok=True)
    connection = sqlite3.connect(DB_PATH)
    connection.row_factory = sqlite3.Row
    return connection


def _init_db() -> None:
    with _connect_db() as connection:
        connection.execute(
            """CREATE TABLE IF NOT EXISTS scans (
                id INTEGER PRIMARY KEY AUTOINCREMENT,
                patient_id TEXT,
                patient_name TEXT,
                age INTEGER,
                created_at TEXT NOT NULL,
                grade INTEGER NOT NULL,
                confidence REAL NOT NULL,
                probabilities_json TEXT NOT NULL,
                recommendation TEXT NOT NULL,
                explanation TEXT NOT NULL,
                quality TEXT NOT NULL,
                quality_reason TEXT NOT NULL,
                heatmap_base64 TEXT NOT NULL,
                original_image_base64 TEXT,
                original_image_mime TEXT
            )"""
        )
        columns = {row[1] for row in connection.execute("PRAGMA table_info(scans)")}
        if "original_image_base64" not in columns:
            connection.execute("ALTER TABLE scans ADD COLUMN original_image_base64 TEXT")
        if "original_image_mime" not in columns:
            connection.execute("ALTER TABLE scans ADD COLUMN original_image_mime TEXT")


def _quality_check(image_bgr: np.ndarray) -> dict[str, str]:
    gray = cv2.cvtColor(image_bgr, cv2.COLOR_BGR2GRAY)
    blur_score = float(cv2.Laplacian(gray, cv2.CV_64F).var())
    brightness = float(gray.mean())
    problems: list[str] = []
    if blur_score < 40.0:
        problems.append(f"image may be blurry (sharpness score {blur_score:.1f}; target ≥ 40)")
    if brightness < 25.0:
        problems.append(f"image may be too dark (mean brightness {brightness:.1f}/255)")
    elif brightness > 225.0:
        problems.append(f"image may be overexposed (mean brightness {brightness:.1f}/255)")
    if problems:
        return {"status": "Poor", "reason": "; ".join(problems)}
    return {"status": "Good", "reason": f"sharpness {blur_score:.1f}, mean brightness {brightness:.1f}/255"}


def _tensor_for_model(processed_bgr: np.ndarray, device: torch.device) -> torch.Tensor:
    rgb = cv2.cvtColor(processed_bgr, cv2.COLOR_BGR2RGB).astype(np.float32) / 255.0
    normalized = (rgb - MEAN) / STD
    chw = np.ascontiguousarray(normalized.transpose(2, 0, 1))
    return torch.from_numpy(chw).unsqueeze(0).to(device)


def _recommendation(grade: int) -> tuple[str, str]:
    if grade == 0:
        return (
            "No diabetic retinopathy signs were detected by this screening model. Continue routine eye examinations as advised by an eye-care professional.",
            "The model assigned the image to grade 0, which represents no visible diabetic retinopathy in this grading scheme.",
        )
    if grade == 1:
        return (
            "Arrange routine follow-up with an eye-care professional and continue recommended diabetes eye screening.",
            "The model assigned the image to grade 1, which represents mild signs in this grading scheme.",
        )
    return (
        "Please arrange a timely assessment with a qualified eye specialist. A specialist can confirm the findings and advise on care.",
        f"The model assigned the image to grade {grade} ({GRADE_NAMES[grade]}). Grades 2-4 are flagged as referable for specialist review.",
    )


def _serialize_scan(row: sqlite3.Row, *, include_heatmap: bool = False) -> dict[str, Any]:
    import json

    result = {
        "id": row["id"],
        "patient_id": row["patient_id"],
        "patient_name": row["patient_name"],
        "age": row["age"],
        "date": row["created_at"],
        "grade": row["grade"],
        "grade_name": GRADE_NAMES[row["grade"]],
        "confidence_percent": round(row["confidence"] * 100.0, 2),
        "probabilities": json.loads(row["probabilities_json"]),
        "referable": row["grade"] >= 2,
        "recommendation": row["recommendation"],
        "explanation": row["explanation"],
        "image_quality": {"status": row["quality"], "reason": row["quality_reason"]},
    }
    if include_heatmap:
        result["grad_cam_png_base64"] = row["heatmap_base64"]
        original = row["original_image_base64"] if "original_image_base64" in row.keys() else None
        mime = row["original_image_mime"] if "original_image_mime" in row.keys() else None
        result["original_image_data_url"] = f"data:{mime or 'image/jpeg'};base64,{original}" if original else None
    return result


@asynccontextmanager
async def lifespan(app: FastAPI):
    _init_db()
    if not MODEL_PATH.is_file():
        raise RuntimeError(f"Model checkpoint not found: {MODEL_PATH}")
    # Keep the Windows desktop inference path CPU-only for simple, portable installs.
    device = torch.device("cpu")
    checkpoint = torch.load(MODEL_PATH, map_location="cpu", weights_only=False)
    model = timm.create_model("efficientnet_b0", pretrained=False, num_classes=5)
    state_dict = checkpoint.get("model_state_dict", checkpoint)
    model.load_state_dict(state_dict)
    model.to(device).eval()
    app.state.model = model
    app.state.device = device
    app.state.gpu_used = device.type == "cuda"
    yield
    del app.state.model


app = FastAPI(
    title="DRScan API",
    description=f"Diabetic retinopathy screening support API. {DISCLAIMER}",
    version="1.0.0",
    lifespan=lifespan,
)
app.add_middleware(
    CORSMiddleware,
    allow_origins=["*"],
    allow_credentials=False,
    allow_methods=["*"],
    allow_headers=["*"],
)


@app.get("/health", response_model=HealthResponse)
def health() -> HealthResponse:
    device = getattr(app.state, "device", torch.device("cpu"))
    return HealthResponse(status="ok", gpu_used=bool(getattr(app.state, "gpu_used", False)), device=str(device))


@app.post("/predict")
async def predict(
    image: UploadFile = File(...),
    patient_id: str | None = Form(default=None),
    patient_name: str | None = Form(default=None),
    age: int | None = Form(default=None),
) -> dict[str, Any]:
    if age is not None and not 0 <= age <= 120:
        raise HTTPException(status_code=422, detail="age must be between 0 and 120")
    raw = await image.read()
    if not raw:
        raise HTTPException(status_code=400, detail="Uploaded image is empty")
    decoded = cv2.imdecode(np.frombuffer(raw, dtype=np.uint8), cv2.IMREAD_COLOR)
    if decoded is None:
        raise HTTPException(status_code=400, detail="Could not decode image; upload a PNG or JPEG fundus image")

    quality = _quality_check(decoded)
    processed = preprocess_image(decoded)
    tensor = _tensor_for_model(processed, app.state.device)
    model: torch.nn.Module = app.state.model
    try:
        with torch.enable_grad():
            with GradCAM(model=model, target_layers=[model.conv_head]) as cam:
                with torch.autocast(device_type="cuda", dtype=torch.float16, enabled=app.state.device.type == "cuda"):
                    logits = model(tensor)
                probabilities_tensor = torch.softmax(logits.float(), dim=1)
                grade = int(probabilities_tensor.argmax(dim=1).item())
                confidence = float(probabilities_tensor[0, grade].item())
                grayscale_cam = cam(input_tensor=tensor, targets=None)[0]
    except Exception as exc:
        raise HTTPException(status_code=500, detail=f"Prediction or CAM focus map generation failed: {exc}") from exc

    probabilities = {str(i): round(float(probabilities_tensor[0, i].item()), 6) for i in range(5)}
    recommendation, explanation = _recommendation(grade)
    processed_rgb = cv2.cvtColor(processed, cv2.COLOR_BGR2RGB).astype(np.float32) / 255.0
    heatmap_rgb = show_cam_on_image(processed_rgb, grayscale_cam, use_rgb=True)
    success, encoded = cv2.imencode(".png", cv2.cvtColor(heatmap_rgb, cv2.COLOR_RGB2BGR))
    if not success:
        raise HTTPException(status_code=500, detail="Could not encode CAM focus map")
    heatmap_base64 = base64.b64encode(encoded.tobytes()).decode("ascii")
    original_image_base64 = base64.b64encode(raw).decode("ascii")
    original_image_mime = image.content_type if image.content_type in {"image/png", "image/jpeg"} else "image/jpeg"
    created_at = datetime.now(timezone.utc).isoformat()

    with _connect_db() as connection:
        cursor = connection.execute(
            """INSERT INTO scans (
                patient_id, patient_name, age, created_at, grade, confidence,
                probabilities_json, recommendation, explanation, quality,
                quality_reason, heatmap_base64, original_image_base64, original_image_mime
            ) VALUES (?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?)""",
            (
                patient_id,
                patient_name,
                age,
                created_at,
                grade,
                confidence,
                __import__("json").dumps(probabilities),
                recommendation,
                explanation,
                quality["status"],
                quality["reason"],
                heatmap_base64,
                original_image_base64,
                original_image_mime,
            ),
        )
        scan_id = int(cursor.lastrowid)

    return {
        "scan_id": scan_id,
        "grade": grade,
        "grade_name": GRADE_NAMES[grade],
        "confidence_percent": round(confidence * 100.0, 2),
        "probabilities": probabilities,
        "referable": grade >= 2,
        "recommendation": recommendation,
        "explanation": explanation,
        "image_quality": quality,
        "grad_cam_png_base64": heatmap_base64,
        "disclaimer": DISCLAIMER,
    }


@app.get("/history")
def history(limit: int = 100, offset: int = 0) -> dict[str, Any]:
    if not 1 <= limit <= 500 or offset < 0:
        raise HTTPException(status_code=422, detail="limit must be 1–500 and offset must be non-negative")
    with _connect_db() as connection:
        rows = connection.execute(
            "SELECT * FROM scans ORDER BY id DESC LIMIT ? OFFSET ?", (limit, offset)
        ).fetchall()
    return {"items": [_serialize_scan(row) for row in rows], "limit": limit, "offset": offset}


@app.delete("/history")
def clear_history() -> dict[str, int]:
    with _connect_db() as connection:
        deleted = connection.execute("SELECT COUNT(*) FROM scans").fetchone()[0]
        connection.execute("DELETE FROM scans")
    return {"deleted": deleted}


@app.get("/history/{scan_id}")
def history_item(scan_id: int) -> dict[str, Any]:
    with _connect_db() as connection:
        row = connection.execute("SELECT * FROM scans WHERE id = ?", (scan_id,)).fetchone()
    if row is None:
        raise HTTPException(status_code=404, detail="Scan not found")
    return _serialize_scan(row, include_heatmap=True)

