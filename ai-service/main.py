from datetime import datetime, timezone
from typing import Dict, List, Union

import numpy as np
from fastapi import FastAPI, File, Form, HTTPException, UploadFile

from face_service import (
    FaceServiceError,
    extract_face_embedding,
    verify_face,
    verify_face_with_liveness,
)
from voice_service import (
    VoiceServiceError,
    extract_voice_embedding,
    verify_voice,
)

app = FastAPI(
    title="AI Attendance Verification Service",
    description="Python FastAPI microservice for face recognition, liveness check, and voice verification.",
    version="0.4.0",
)


@app.get("/health")
async def health_check() -> Dict[str, str]:
    """Return service health metadata for Spring Boot connectivity checks."""
    return {
        "status": "UP",
        "service": "ai-service",
        "numpyVersion": np.__version__,
        "timestamp": datetime.now(timezone.utc).isoformat(),
    }


@app.post("/face/enroll")
async def face_enroll(file: UploadFile = File(...)) -> Dict[str, List[float]]:
    """Detect a single face in the uploaded image and return its embedding vector."""
    image_bytes = await file.read()
    try:
        embedding = extract_face_embedding(image_bytes)
    except FaceServiceError as exc:
        raise HTTPException(status_code=400, detail=str(exc)) from exc
    return {"embedding": embedding}


@app.post("/face/verify")
async def face_verify(
    file: UploadFile = File(...),
    stored_embedding: str = Form(...),
) -> Dict[str, Union[bool, float]]:
    """Compare a live face image against a stored JSON embedding via Cosine Similarity."""
    image_bytes = await file.read()
    try:
        is_match, score, threshold = verify_face(image_bytes, stored_embedding)
    except FaceServiceError as exc:
        raise HTTPException(status_code=400, detail=str(exc)) from exc
    return {
        "match": is_match,
        "score": score,
        "threshold": threshold,
    }


@app.post("/face/verify-liveness")
async def face_verify_liveness(
    file1: UploadFile = File(...),
    file2: UploadFile = File(...),
    stored_embedding: str = Form(...),
    expected_direction: str = Form("ANY"),
) -> Dict[str, Union[bool, float, str, List[str]]]:
    """Verify identity on BOTH frames, passive screen anti-spoofing, and head-turn movement."""
    frame1_bytes = await file1.read()
    frame2_bytes = await file2.read()
    try:
        return verify_face_with_liveness(
            frame1_bytes,
            frame2_bytes,
            stored_embedding,
            expected_direction=expected_direction,
        )
    except FaceServiceError as exc:
        raise HTTPException(status_code=400, detail=str(exc)) from exc


@app.post("/voice/enroll")
async def voice_enroll(file: UploadFile = File(...)) -> Dict[str, List[float]]:
    """Convert uploaded audio (.wav/.webm/etc.) to 16 kHz mono WAV and return its voice embedding."""
    audio_bytes = await file.read()
    try:
        embedding = extract_voice_embedding(audio_bytes, filename=file.filename or "audio.wav")
    except VoiceServiceError as exc:
        raise HTTPException(status_code=400, detail=str(exc)) from exc
    return {"embedding": embedding}


@app.post("/voice/verify")
async def voice_verify(
    file: UploadFile = File(...),
    stored_embedding: str = Form(...),
) -> Dict[str, Union[bool, float]]:
    """Compare a live voice clip (.wav/.webm/etc.) against a stored JSON voice embedding."""
    audio_bytes = await file.read()
    try:
        is_match, score, threshold = verify_voice(
            audio_bytes,
            stored_embedding,
            filename=file.filename or "audio.wav",
        )
    except VoiceServiceError as exc:
        raise HTTPException(status_code=400, detail=str(exc)) from exc
    return {
        "match": is_match,
        "score": score,
        "threshold": threshold,
    }
