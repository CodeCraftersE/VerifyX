"""Smoke test for /face/enroll, /face/verify, and face error handling using FastAPI TestClient."""

from __future__ import annotations

import json
import sys
from pathlib import Path

import cv2
import numpy as np
from fastapi.testclient import TestClient

from main import app


def make_blank_png() -> bytes:
    img = np.full((300, 300, 3), 240, dtype=np.uint8)
    ok, buf = cv2.imencode(".png", img)
    assert ok
    return buf.tobytes()


def make_two_face_png(img_a: Path, img_b: Path) -> bytes:
    a = cv2.imread(str(img_a))
    b = cv2.imread(str(img_b))
    assert a is not None and b is not None
    h = 400
    a_r = cv2.resize(a, (int(a.shape[1] * h / a.shape[0]), h))
    b_r = cv2.resize(b, (int(b.shape[1] * h / b.shape[0]), h))
    combined = np.hstack([a_r, b_r])
    ok, buf = cv2.imencode(".png", combined)
    assert ok
    return buf.tobytes()


def run_tests(person_a_enroll: Path, person_a_live: Path, person_b: Path) -> None:
    client = TestClient(app)

    # 1. Health check
    h = client.get("/health")
    assert h.status_code == 200, h.text
    print("HEALTH:", h.json())

    # 2. Enroll Person A
    enroll = client.post(
        "/face/enroll",
        files={"file": ("person_a_enroll.png", person_a_enroll.read_bytes(), "image/png")},
    )
    assert enroll.status_code == 200, enroll.text
    embedding = enroll.json()["embedding"]
    assert isinstance(embedding, list) and len(embedding) > 100
    print(f"ENROLL OK: embedding length = {len(embedding)}")

    stored_json = json.dumps(embedding)

    # 3. Verify same person (Person A live)
    same = client.post(
        "/face/verify",
        files={"file": ("person_a_live.png", person_a_live.read_bytes(), "image/png")},
        data={"stored_embedding": stored_json},
    )
    assert same.status_code == 200, same.text
    print("SAME PERSON:", same.json())

    # 4. Verify different person (Person B)
    diff = client.post(
        "/face/verify",
        files={"file": ("person_b.png", person_b.read_bytes(), "image/png")},
        data={"stored_embedding": stored_json},
    )
    assert diff.status_code == 200, diff.text
    print("DIFFERENT PERSON:", diff.json())

    # 5. No face detected error
    no_face = client.post(
        "/face/enroll",
        files={"file": ("blank.png", make_blank_png(), "image/png")},
    )
    assert no_face.status_code == 400, no_face.text
    print("NO FACE ERROR (400):", no_face.json())

    # 6. Multiple faces detected error
    multi_face = client.post(
        "/face/enroll",
        files={"file": ("two_faces.png", make_two_face_png(person_a_enroll, person_b), "image/png")},
    )
    assert multi_face.status_code == 400, multi_face.text
    print("MULTI FACE ERROR (400):", multi_face.json())


if __name__ == "__main__":
    if len(sys.argv) != 4:
        print("Usage: python test_face_api.py <person_a_enroll> <person_a_live> <person_b>")
        sys.exit(1)
    run_tests(Path(sys.argv[1]), Path(sys.argv[2]), Path(sys.argv[3]))
