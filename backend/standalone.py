"""Small, frozen-friendly DRScan API using ONNX Runtime on the CPU."""
from __future__ import annotations

import base64
import json
import os
import sqlite3
import sys
from contextlib import asynccontextmanager
from datetime import datetime, timezone
from pathlib import Path
from typing import Any

import cv2
import numpy as np
import onnxruntime as ort
from fastapi import FastAPI, File, Form, HTTPException, UploadFile
from fastapi.middleware.cors import CORSMiddleware
import uvicorn


def _resource_root() -> Path:
    if getattr(sys, "frozen", False):
        return Path(sys._MEIPASS)
    return Path(__file__).resolve().parents[1]


MODEL_DIR = _resource_root() / "models"
MODEL_PATH = MODEL_DIR / "drscan.onnx"
WEIGHTS_PATH = MODEL_DIR / "classifier_weights.json"
DB_PATH = Path(os.environ.get("DRSCAN_DB_PATH", Path.home() / "AppData" / "Local" / "DRScan" / "history.sqlite3"))
GRADE_NAMES = ["No DR", "Mild", "Moderate", "Severe", "Proliferative"]
DISCLAIMER = "DRScan is a screening support tool and does not replace diagnosis by a qualified eye specialist."


def _connect_db() -> sqlite3.Connection:
    DB_PATH.parent.mkdir(parents=True, exist_ok=True)
    con = sqlite3.connect(DB_PATH)
    con.row_factory = sqlite3.Row
    return con


def _init_db() -> None:
    with _connect_db() as con:
        con.execute("""CREATE TABLE IF NOT EXISTS scans (
            id INTEGER PRIMARY KEY AUTOINCREMENT, patient_id TEXT, patient_name TEXT, age INTEGER,
            created_at TEXT NOT NULL, grade INTEGER NOT NULL, confidence REAL NOT NULL,
            probabilities_json TEXT NOT NULL, recommendation TEXT NOT NULL, explanation TEXT NOT NULL,
            quality TEXT NOT NULL, quality_reason TEXT NOT NULL, heatmap_base64 TEXT NOT NULL,
            original_image_base64 TEXT, original_image_mime TEXT)""")
        columns = {row[1] for row in con.execute("PRAGMA table_info(scans)")}
        if "original_image_base64" not in columns:
            con.execute("ALTER TABLE scans ADD COLUMN original_image_base64 TEXT")
        if "original_image_mime" not in columns:
            con.execute("ALTER TABLE scans ADD COLUMN original_image_mime TEXT")


@asynccontextmanager
async def lifespan(app: FastAPI):
    _init_db()
    if not MODEL_PATH.is_file() or not WEIGHTS_PATH.is_file():
        raise RuntimeError(f"Bundled DRScan ONNX assets are missing from {MODEL_DIR}")
    app.state.session = ort.InferenceSession(str(MODEL_PATH), providers=["CPUExecutionProvider"])
    app.state.device = "cpu"
    classifier = json.loads(WEIGHTS_PATH.read_text(encoding="utf-8"))
    app.state.classifier_weights = np.asarray(classifier["weights"], dtype=np.float32)
    app.state.classifier_bias = np.asarray(classifier["bias"], dtype=np.float32)
    yield
    del app.state.session


app = FastAPI(title="DRScan Local API", version="1.1.0", lifespan=lifespan)
app.add_middleware(CORSMiddleware, allow_origins=["*"], allow_credentials=False, allow_methods=["*"], allow_headers=["*"])


def _recommendation(grade: int) -> tuple[str, str]:
    if grade == 0:
        return ("No diabetic retinopathy signs were detected by this screening model. Continue routine eye examinations as advised by an eye-care professional.",
                "The model assigned the image to grade 0, which represents no visible diabetic retinopathy in this grading scheme.")
    if grade == 1:
        return ("Arrange routine follow-up with an eye-care professional and continue recommended diabetes eye screening.",
                "The model assigned the image to grade 1, which represents mild signs in this grading scheme.")
    return ("Please arrange a timely assessment with a qualified eye specialist. A specialist can confirm the findings and advise on care.",
            f"The model assigned the image to grade {grade} ({GRADE_NAMES[grade]}). Grades 2-4 are flagged as referable for specialist review.")


def _crop_and_prepare(decoded_bgr: np.ndarray) -> tuple[np.ndarray, np.ndarray]:
    gray = cv2.cvtColor(decoded_bgr, cv2.COLOR_BGR2GRAY)
    ys, xs = np.where(gray > max(8, int(gray.max() * 0.05)))
    crop = decoded_bgr[ys.min():ys.max() + 1, xs.min():xs.max() + 1] if xs.size else decoded_bgr
    resized = cv2.resize(crop, (384, 384), interpolation=cv2.INTER_AREA)
    rgb01 = cv2.cvtColor(resized, cv2.COLOR_BGR2RGB).astype(np.float32) / 255.0
    return resized, np.ascontiguousarray(rgb01.transpose(2, 0, 1)[None, ...])


def _quality(image: np.ndarray) -> dict[str, str]:
    gray = cv2.cvtColor(image, cv2.COLOR_BGR2GRAY)
    sharpness, brightness = float(cv2.Laplacian(gray, cv2.CV_64F).var()), float(gray.mean())
    issues = []
    if sharpness < 40: issues.append(f"image may be blurry (sharpness score {sharpness:.1f}; target ≥ 40)")
    if brightness < 25: issues.append(f"image may be too dark (mean brightness {brightness:.1f}/255)")
    elif brightness > 225: issues.append(f"image may be overexposed (mean brightness {brightness:.1f}/255)")
    return {"status": "Poor", "reason": "; ".join(issues)} if issues else {"status": "Good", "reason": f"sharpness {sharpness:.1f}, mean brightness {brightness:.1f}/255"}


def _heatmap(prepared_bgr: np.ndarray, feature: np.ndarray, grade: int) -> str:
    cam = np.maximum(np.tensordot(app.state.classifier_weights[grade], feature, axes=(0, 0)), 0)
    cam = cv2.resize(cam.astype(np.float32), (384, 384), interpolation=cv2.INTER_CUBIC)
    high = float(cam.max())
    cam = cam / high if high > 1e-8 else np.zeros_like(cam)
    colors = cv2.applyColorMap(np.uint8(np.clip(cam * 255, 0, 255)), cv2.COLORMAP_JET)
    alpha = (cam[..., None] * .42).astype(np.float32)
    overlay = np.clip(prepared_bgr.astype(np.float32) * (1 - alpha) + colors.astype(np.float32) * alpha, 0, 255).astype(np.uint8)
    ok, encoded = cv2.imencode(".png", overlay)
    if not ok: raise RuntimeError("Could not encode the focus map")
    return base64.b64encode(encoded.tobytes()).decode("ascii")


@app.get("/health")
def health() -> dict[str, Any]:
    return {"status": "ok", "gpu_used": False, "device": "cpu"}


@app.post("/predict")
async def predict(image: UploadFile = File(...), patient_id: str | None = Form(default=None), patient_name: str | None = Form(default=None), age: int | None = Form(default=None)) -> dict[str, Any]:
    if age is not None and not 0 <= age <= 120: raise HTTPException(422, "age must be between 0 and 120")
    raw = await image.read()
    decoded = cv2.imdecode(np.frombuffer(raw, dtype=np.uint8), cv2.IMREAD_COLOR) if raw else None
    if decoded is None: raise HTTPException(400, "Could not decode image; upload a PNG or JPEG fundus image")
    quality = _quality(decoded)
    prepared, tensor = _crop_and_prepare(decoded)
    try:
        logits, features = app.state.session.run(["logits", "feature_maps"], {"image": tensor})
    except Exception as exc:
        raise HTTPException(500, f"ONNX inference failed: {exc}") from exc
    logits = logits[0].astype(np.float64)
    exp = np.exp(logits - logits.max()); probs = exp / exp.sum()
    grade = int(np.argmax(probs)); confidence = float(probs[grade])
    recommendation, explanation = _recommendation(grade)
    heat = _heatmap(prepared, features[0], grade)
    probabilities = {str(i): round(float(p), 6) for i, p in enumerate(probs)}
    created = datetime.now(timezone.utc).isoformat()
    with _connect_db() as con:
        mime = image.content_type if image.content_type in {"image/png", "image/jpeg"} else "image/jpeg"
        original = base64.b64encode(raw).decode("ascii")
        cur = con.execute("""INSERT INTO scans (patient_id,patient_name,age,created_at,grade,confidence,probabilities_json,recommendation,explanation,quality,quality_reason,heatmap_base64,original_image_base64,original_image_mime)
            VALUES (?,?,?,?,?,?,?,?,?,?,?,?,?,?)""", (patient_id, patient_name, age, created, grade, confidence, json.dumps(probabilities), recommendation, explanation, quality["status"], quality["reason"], heat, original, mime))
        scan_id = int(cur.lastrowid)
    return {"scan_id": scan_id, "grade": grade, "grade_name": GRADE_NAMES[grade], "confidence_percent": round(confidence * 100, 2), "probabilities": probabilities,
            "referable": grade >= 2, "recommendation": recommendation, "explanation": explanation, "image_quality": quality, "grad_cam_png_base64": heat, "disclaimer": DISCLAIMER}


def _serialize(row: sqlite3.Row, include_heat: bool = False) -> dict[str, Any]:
    result = {"id": row["id"], "patient_id": row["patient_id"], "patient_name": row["patient_name"], "age": row["age"], "date": row["created_at"],
              "grade": row["grade"], "grade_name": GRADE_NAMES[row["grade"]], "confidence_percent": round(row["confidence"] * 100, 2),
              "probabilities": json.loads(row["probabilities_json"]), "referable": row["grade"] >= 2, "recommendation": row["recommendation"],
              "explanation": row["explanation"], "image_quality": {"status": row["quality"], "reason": row["quality_reason"]}}
    if include_heat:
        result["grad_cam_png_base64"] = row["heatmap_base64"]
        original = row["original_image_base64"] if "original_image_base64" in row.keys() else None
        mime = row["original_image_mime"] if "original_image_mime" in row.keys() else None
        result["original_image_data_url"] = f"data:{mime or 'image/jpeg'};base64,{original}" if original else None
    return result


@app.get("/history")
def history(limit: int = 100, offset: int = 0) -> dict[str, Any]:
    if not 1 <= limit <= 500 or offset < 0: raise HTTPException(422, "limit must be 1-500 and offset non-negative")
    with _connect_db() as con: rows = con.execute("SELECT * FROM scans ORDER BY id DESC LIMIT ? OFFSET ?", (limit, offset)).fetchall()
    return {"items": [_serialize(row) for row in rows], "limit": limit, "offset": offset}


@app.get("/history/{scan_id}")
def history_item(scan_id: int) -> dict[str, Any]:
    with _connect_db() as con: row = con.execute("SELECT * FROM scans WHERE id=?", (scan_id,)).fetchone()
    if row is None: raise HTTPException(404, "Scan not found")
    return _serialize(row, True)


def main() -> None:
    uvicorn.run(app, host="127.0.0.1", port=int(os.environ.get("DRSCAN_PORT", "18765")), log_level="warning")


if __name__ == "__main__":
    main()
