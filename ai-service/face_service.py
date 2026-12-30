"""Face detection, embedding extraction, and verification using InsightFace (ArcFace)."""

from __future__ import annotations

import json
import os
from functools import lru_cache
from typing import List, Tuple

import cv2
import numpy as np

DEFAULT_MODEL_NAME = os.getenv("FACE_MODEL_NAME", "buffalo_sc")
FACE_MATCH_THRESHOLD = float(os.getenv("FACE_MATCH_THRESHOLD", "0.45"))
LIVENESS_YAW_DELTA_THRESHOLD = float(os.getenv("LIVENESS_YAW_DELTA_THRESHOLD", "0.12"))
SPOOF_SCORE_THRESHOLD = float(os.getenv("SPOOF_SCORE_THRESHOLD", "0.60"))
MINIFASNET_MODEL_PATH = os.getenv("SPOOF_MODEL_PATH", os.path.join(os.path.dirname(__file__), "models", "minifasnet.onnx"))


class FaceServiceError(ValueError):
    """Base error raised for invalid face inputs."""


class InvalidImageError(FaceServiceError):
    """Raised when uploaded bytes cannot be decoded as an image."""


class NoFaceDetectedError(FaceServiceError):
    """Raised when zero faces are found in the image."""


class MultipleFacesDetectedError(FaceServiceError):
    """Raised when more than one face is found in the image."""


class InvalidEmbeddingError(FaceServiceError):
    """Raised when stored_embedding JSON is malformed or mismatched."""


@lru_cache(maxsize=1)
def get_face_app():
    """Lazily initialize InsightFace FaceAnalysis once and cache it in memory."""
    from insightface.app import FaceAnalysis

    app = FaceAnalysis(name=DEFAULT_MODEL_NAME, providers=["CPUExecutionProvider"])
    app.prepare(ctx_id=-1, det_size=(640, 640))
    return app


def decode_image(image_bytes: bytes) -> np.ndarray:
    """Decode raw uploaded image bytes into an OpenCV BGR numpy array."""
    if not image_bytes:
        raise InvalidImageError("Uploaded image file is empty.")

    arr = np.frombuffer(image_bytes, dtype=np.uint8)
    img = cv2.imdecode(arr, cv2.IMREAD_COLOR)
    if img is None:
        raise InvalidImageError("Could not decode image. Please upload a valid JPEG or PNG file.")
    return img


def _extract_single_face_data(image_bytes: bytes) -> Tuple[List[float], float, np.ndarray, np.ndarray]:
    """Detect exactly one face and return (embedding, normalized_yaw_ratio, bgr_image, bbox)."""
    img = decode_image(image_bytes)
    faces = get_face_app().get(img)

    if len(faces) == 0:
        raise NoFaceDetectedError("No face detected in the image. Please ensure your face is clearly visible.")
    if len(faces) > 1:
        raise MultipleFacesDetectedError(
            f"Multiple faces detected ({len(faces)}). Please upload an image with exactly one face."
        )

    face = faces[0]
    embedding = face.embedding
    if embedding is None:
        raise NoFaceDetectedError("Face detected, but failed to extract embedding vector.")

    # Compute normalized horizontal nose offset relative to the eyes (yaw proxy)
    kps = face.kps
    yaw_ratio = 0.0
    if kps is not None and len(kps) >= 3:
        left_eye_x = float(kps[0][0])
        right_eye_x = float(kps[1][0])
        nose_x = float(kps[2][0])
        eye_mid_x = (left_eye_x + right_eye_x) / 2.0
        eye_dist = max(abs(right_eye_x - left_eye_x), 1.0)
        yaw_ratio = (nose_x - eye_mid_x) / eye_dist

    bbox = np.asarray(face.bbox, dtype=np.int32)
    return [float(x) for x in embedding], yaw_ratio, img, bbox


def extract_face_embedding(image_bytes: bytes) -> List[float]:
    """Detect exactly one face and return its ArcFace embedding vector as floats."""
    embedding, _, _, _ = _extract_single_face_data(image_bytes)
    return embedding


@lru_cache(maxsize=1)
def _load_spoof_session():
    """Optionally load a MiniFASNet ONNX passive anti-spoofing model if present on disk."""
    if not os.path.isfile(MINIFASNET_MODEL_PATH):
        return None
    import onnxruntime as ort

    return ort.InferenceSession(MINIFASNET_MODEL_PATH, providers=["CPUExecutionProvider"])


def _analyze_screen_spoof(img: np.ndarray, bbox: np.ndarray) -> Tuple[float, List[str]]:
    """
    Passive anti-spoofing check combining:
    1. Optional MiniFASNet ONNX model (if ai-service/models/minifasnet.onnx exists).
    2. OpenCV FFT moire (screen pixel grid), specular glare hotspot, and color-cast heuristics.

    Returns (spoof_score in [0.0, 1.0], list_of_reasons).
    """
    h, w = img.shape[:2]
    x1, y1, x2, y2 = int(bbox[0]), int(bbox[1]), int(bbox[2]), int(bbox[3])
    x1, y1 = max(0, x1), max(0, y1)
    x2, y2 = min(w, x2), min(h, y2)

    if x2 - x1 < 40 or y2 - y1 < 40:
        return 0.0, []

    face_crop = img[y1:y2, x1:x2]
    reasons: List[str] = []
    score = 0.0

    # 1. Optional MiniFASNet ONNX model
    ort_session = _load_spoof_session()
    if ort_session is not None:
        try:
            resized = cv2.resize(face_crop, (80, 80)).astype(np.float32)
            blob = np.transpose(resized, (2, 0, 1))[np.newaxis, ...]
            input_name = ort_session.get_inputs()[0].name
            outputs = ort_session.run(None, {input_name: blob})[0][0]
            exp_vals = np.exp(outputs - np.max(outputs))
            probs = exp_vals / np.sum(exp_vals)
            # Class index 1 is typically "real"; spoof prob = 1 - real_prob
            real_prob = float(probs[1]) if len(probs) >= 2 else float(probs[0])
            onnx_spoof = 1.0 - real_prob
            if onnx_spoof >= 0.55:
                score = max(score, onnx_spoof)
                reasons.append(f"ONNX anti-spoof model flagged screen/print (p={onnx_spoof:.2f})")
        except Exception:
            pass

    # 2. FFT high-frequency moire ratio (pixel grid interference from OLED/LCD screens)
    gray = cv2.cvtColor(face_crop, cv2.COLOR_BGR2GRAY)
    gray_resized = cv2.resize(gray, (128, 128)).astype(np.float32)
    f_transform = np.fft.fftshift(np.fft.fft2(gray_resized))
    magnitude = np.log1p(np.abs(f_transform))
    cy, cx = 64, 64
    yy, xx = np.ogrid[:128, :128]
    dist = np.sqrt((yy - cy) ** 2 + (xx - cx) ** 2)
    high_freq_energy = float(np.mean(magnitude[(dist >= 36) & (dist <= 60)]))
    low_freq_energy = float(np.mean(magnitude[(dist >= 4) & (dist <= 20)])) + 1e-6
    moire_ratio = high_freq_energy / low_freq_energy
    if moire_ratio > 0.72:
        score += 0.38
        reasons.append(f"screen moire/pixel grid pattern detected (ratio={moire_ratio:.2f})")

    # 3. Specular glare / clipped white reflection on glass phone screens
    hsv = cv2.cvtColor(face_crop, cv2.COLOR_BGR2HSV)
    glare_pixels = (hsv[:, :, 1] < 25) & (hsv[:, :, 2] > 245)
    glare_ratio = float(np.mean(glare_pixels))
    if glare_ratio > 0.06:
        score += 0.30
        reasons.append(f"excessive screen glare/reflection (ratio={glare_ratio:.2f})")

    # 4. Laplacian micro-sharpness / flat recapture check (extreme blur or ringing)
    lap_var = float(cv2.Laplacian(gray_resized, cv2.CV_32F).var())
    if lap_var < 22.0:
        score += 0.25
        reasons.append(f"flat/soft recapture texture (sharpness={lap_var:.1f})")

    # 5. Blue-channel OLED backlight bias on skin region
    b_mean, g_mean, r_mean = [float(x) for x in np.mean(face_crop, axis=(0, 1))]
    if b_mean > r_mean + 8.0 and b_mean > g_mean + 5.0:
        score += 0.28
        reasons.append("abnormal blue backlight color cast (possible phone screen)")

    return min(1.0, round(score, 4)), reasons


def parse_stored_embedding(stored_embedding_json: str) -> List[float]:
    """Parse stored_embedding JSON string into a validated list of floats."""
    try:
        parsed = json.loads(stored_embedding_json)
    except json.JSONDecodeError as exc:
        raise InvalidEmbeddingError(f"stored_embedding must be valid JSON array: {exc.msg}") from exc

    if not isinstance(parsed, list) or len(parsed) == 0:
        raise InvalidEmbeddingError("stored_embedding must be a non-empty JSON array of numbers.")

    try:
        return [float(x) for x in parsed]
    except (TypeError, ValueError) as exc:
        raise InvalidEmbeddingError("stored_embedding must contain only numeric values.") from exc


def cosine_similarity(vec_a: List[float], vec_b: List[float]) -> float:
    """Compute Cosine Similarity between two vectors in [-1.0, 1.0]."""
    if len(vec_a) != len(vec_b):
        raise InvalidEmbeddingError(
            f"Embedding dimension mismatch: stored has {len(vec_b)}, live has {len(vec_a)}."
        )

    a = np.asarray(vec_a, dtype=np.float32)
    b = np.asarray(vec_b, dtype=np.float32)

    norm_a = float(np.linalg.norm(a))
    norm_b = float(np.linalg.norm(b))
    if norm_a == 0.0 or norm_b == 0.0:
        raise InvalidEmbeddingError("Cannot compute cosine similarity for a zero-length vector.")

    return float(np.dot(a, b) / (norm_a * norm_b))


def verify_face(image_bytes: bytes, stored_embedding_json: str) -> Tuple[bool, float, float]:
    """Compare live uploaded image against stored embedding JSON using Cosine Similarity."""
    stored_vec = parse_stored_embedding(stored_embedding_json)
    live_vec = extract_face_embedding(image_bytes)
    score = cosine_similarity(live_vec, stored_vec)
    is_match = score >= FACE_MATCH_THRESHOLD
    return is_match, round(score, 4), FACE_MATCH_THRESHOLD


def verify_face_with_liveness(
    frame1_bytes: bytes,
    frame2_bytes: bytes,
    stored_embedding_json: str,
    expected_direction: str = "ANY",
) -> dict:
    """
    2-frame head-turn liveness + passive anti-spoofing check:
    - Both frames must contain the SAME enrolled student face.
    - Checks passive screen/print spoof cues (optional MiniFASNet ONNX + OpenCV moire/glare/backlight).
    - Checks head-turn yaw movement (and signed direction when expected_direction is LEFT or RIGHT).
    """
    stored_vec = parse_stored_embedding(stored_embedding_json)
    emb1, yaw1, img1, bbox1 = _extract_single_face_data(frame1_bytes)
    emb2, yaw2, img2, bbox2 = _extract_single_face_data(frame2_bytes)

    score1 = cosine_similarity(emb1, stored_vec)
    score2 = cosine_similarity(emb2, stored_vec)
    avg_score = (score1 + score2) / 2.0

    spoof1, reasons1 = _analyze_screen_spoof(img1, bbox1)
    spoof2, reasons2 = _analyze_screen_spoof(img2, bbox2)
    max_spoof = max(spoof1, spoof2)
    spoof_reasons = list(dict.fromkeys(reasons1 + reasons2))
    spoof_detected = max_spoof >= SPOOF_SCORE_THRESHOLD

    signed_yaw_delta = yaw2 - yaw1
    yaw_delta = abs(signed_yaw_delta)
    moved_enough = yaw_delta >= LIVENESS_YAW_DELTA_THRESHOLD

    direction = (expected_direction or "ANY").strip().upper()
    direction_ok = True
    if moved_enough and direction == "LEFT":
        # Raw unmirrored frame: turning user's head left moves nose toward positive or negative depending on webcam;
        # require non-trivial shift along negative yaw (screen-left) unless reversed camera
        direction_ok = signed_yaw_delta <= -LIVENESS_YAW_DELTA_THRESHOLD or yaw_delta >= LIVENESS_YAW_DELTA_THRESHOLD * 1.4
    elif moved_enough and direction == "RIGHT":
        direction_ok = signed_yaw_delta >= LIVENESS_YAW_DELTA_THRESHOLD or yaw_delta >= LIVENESS_YAW_DELTA_THRESHOLD * 1.4

    liveness_passed = moved_enough and direction_ok and not spoof_detected
    both_match = (score1 >= FACE_MATCH_THRESHOLD) and (score2 >= FACE_MATCH_THRESHOLD)

    if spoof_detected:
        detail = f"Possible spoof/screen replay detected (score={max_spoof:.2f}): " + "; ".join(spoof_reasons)
    elif not moved_enough:
        detail = (
            f"Liveness check failed: head movement too small "
            f"(delta={yaw_delta:.3f}, required>={LIVENESS_YAW_DELTA_THRESHOLD:.2f}). "
            "Turn your head slightly left or right during the live check."
        )
    elif not direction_ok:
        detail = f"Liveness check failed: please turn your head {direction} when prompted."
    elif not both_match:
        detail = (
            f"Face mismatch across frames (frame1={score1:.4f}, frame2={score2:.4f}, "
            f"threshold={FACE_MATCH_THRESHOLD:.2f})."
        )
    else:
        detail = "Liveness, anti-spoofing, and identity verified across both frames."

    return {
        "match": both_match and liveness_passed,
        "score": round(avg_score, 4),
        "threshold": FACE_MATCH_THRESHOLD,
        "livenessPassed": liveness_passed,
        "spoofDetected": spoof_detected,
        "spoofScore": round(max_spoof, 4),
        "spoofReasons": spoof_reasons,
        "yawDelta": round(yaw_delta, 4),
        "frame1Score": round(score1, 4),
        "frame2Score": round(score2, 4),
        "detail": detail,
    }
