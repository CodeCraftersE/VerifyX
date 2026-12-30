"""Smoke test for /voice/enroll, /voice/verify (.wav + .webm), and error handling."""

from __future__ import annotations

import json
import sys
from pathlib import Path

from fastapi.testclient import TestClient

from main import app


def run_tests(speaker_a_enroll: Path, speaker_a_webm: Path, speaker_b: Path) -> None:
    client = TestClient(app)

    # 1. Enroll Speaker A (.wav)
    enroll = client.post(
        "/voice/enroll",
        files={"file": (speaker_a_enroll.name, speaker_a_enroll.read_bytes(), "audio/wav")},
    )
    assert enroll.status_code == 200, enroll.text
    embedding = enroll.json()["embedding"]
    assert isinstance(embedding, list) and len(embedding) == 256
    print(f"VOICE ENROLL OK: embedding length = {len(embedding)}")

    stored_json = json.dumps(embedding)

    # 2. Verify Same Speaker (.webm -> converted to .wav internally via ffmpeg)
    same = client.post(
        "/voice/verify",
        files={"file": (speaker_a_webm.name, speaker_a_webm.read_bytes(), "audio/webm")},
        data={"stored_embedding": stored_json},
    )
    assert same.status_code == 200, same.text
    print("SAME SPEAKER (.webm):", same.json())

    # 3. Verify Different Speaker (.wav)
    diff = client.post(
        "/voice/verify",
        files={"file": (speaker_b.name, speaker_b.read_bytes(), "audio/wav")},
        data={"stored_embedding": stored_json},
    )
    assert diff.status_code == 200, diff.text
    print("DIFFERENT SPEAKER (.wav):", diff.json())

    # 4. Empty audio file error
    empty = client.post(
        "/voice/enroll",
        files={"file": ("empty.wav", b"", "audio/wav")},
    )
    assert empty.status_code == 400, empty.text
    print("EMPTY AUDIO ERROR (400):", empty.json())


if __name__ == "__main__":
    if len(sys.argv) != 4:
        print("Usage: python test_voice_api.py <speaker_a_enroll.wav> <speaker_a_verify.webm> <speaker_b.wav>")
        sys.exit(1)
    run_tests(Path(sys.argv[1]), Path(sys.argv[2]), Path(sys.argv[3]))
