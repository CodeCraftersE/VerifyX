"""Speaker verification and voice embedding extraction using Resemblyzer."""

from __future__ import annotations

import os
import subprocess
import tempfile
from functools import lru_cache
from pathlib import Path
from typing import List, Tuple

import numpy as np

from face_service import (
    InvalidEmbeddingError,
    cosine_similarity,
    parse_stored_embedding,
)

VOICE_MATCH_THRESHOLD = float(os.getenv("VOICE_MATCH_THRESHOLD", "0.75"))
TARGET_SAMPLE_RATE = 16000


class VoiceServiceError(ValueError):
    """Base error raised for invalid voice inputs or audio processing failures."""


class InvalidAudioError(VoiceServiceError):
    """Raised when uploaded audio is empty, corrupted, or cannot be converted."""


class AudioConversionError(VoiceServiceError):
    """Raised when ffmpeg fails to convert a non-WAV audio clip to 16 kHz mono WAV."""


@lru_cache(maxsize=1)
def get_voice_encoder():
    """Lazily initialize Resemblyzer's pretrained VoiceEncoder once in memory."""
    from resemblyzer import VoiceEncoder

    return VoiceEncoder(device="cpu")


def _convert_to_wav_16k_mono(input_path: Path, output_path: Path) -> None:
    """Convert any browser-recorded audio (.webm, .ogg, .m4a, .wav) to 16 kHz mono PCM WAV."""
    cmd = [
        "ffmpeg",
        "-y",
        "-loglevel",
        "error",
        "-i",
        str(input_path),
        "-ac",
        "1",
        "-ar",
        str(TARGET_SAMPLE_RATE),
        "-f",
        "wav",
        str(output_path),
    ]
    try:
        result = subprocess.run(cmd, capture_output=True, text=True, check=False)
    except FileNotFoundError as exc:
        raise AudioConversionError(
            "ffmpeg is not installed or not on PATH. Install ffmpeg to convert .webm audio files."
        ) from exc

    if result.returncode != 0 or not output_path.exists() or output_path.stat().st_size == 0:
        detail = result.stderr.strip() or "unknown ffmpeg conversion error"
        raise AudioConversionError(f"Failed to convert audio to WAV: {detail}")


def extract_voice_embedding(audio_bytes: bytes, filename: str = "audio.wav") -> List[float]:
    """Convert uploaded audio to 16 kHz mono WAV if needed and extract a 256-dim voice embedding."""
    if not audio_bytes:
        raise InvalidAudioError("Uploaded audio file is empty.")

    suffix = Path(filename or "audio.wav").suffix.lower() or ".wav"

    with tempfile.TemporaryDirectory() as tmp_dir:
        tmp_path = Path(tmp_dir)
        input_path = tmp_path / f"input{suffix}"
        wav_path = tmp_path / "normalized.wav"
        input_path.write_bytes(audio_bytes)

        # Always normalize through ffmpeg so .webm, .ogg, .mp3, and mismatched WAV sample rates work reliably.
        _convert_to_wav_16k_mono(input_path, wav_path)

        from resemblyzer import preprocess_wav

        try:
            wav = preprocess_wav(wav_path)
        except Exception as exc:
            raise InvalidAudioError(f"Could not decode audio waveform: {exc}") from exc

        if wav is None or len(wav) < int(TARGET_SAMPLE_RATE * 0.4):
            raise InvalidAudioError(
                "Audio clip is too short or silent. Please record at least 1-2 seconds of clear speech."
            )

        encoder = get_voice_encoder()
        embedding = encoder.embed_utterance(wav)
        if embedding is None or np.allclose(embedding, 0.0):
            raise InvalidAudioError("Failed to extract a valid voice embedding from the audio clip.")

        return [float(x) for x in embedding]


def verify_voice(
    audio_bytes: bytes,
    stored_embedding_json: str,
    filename: str = "audio.wav",
) -> Tuple[bool, float, float]:
    """Compare a live voice clip against a stored JSON voice embedding via Cosine Similarity."""
    try:
        stored_vec = parse_stored_embedding(stored_embedding_json)
    except InvalidEmbeddingError as exc:
        raise VoiceServiceError(str(exc)) from exc

    live_vec = extract_voice_embedding(audio_bytes, filename=filename)

    try:
        score = cosine_similarity(live_vec, stored_vec)
    except InvalidEmbeddingError as exc:
        raise VoiceServiceError(str(exc)) from exc

    is_match = score >= VOICE_MATCH_THRESHOLD
    return is_match, round(score, 4), VOICE_MATCH_THRESHOLD
