# AI Verification Service (`ai-service/`)

**Tech Stack:** Python · FastAPI · Uvicorn · NumPy · InsightFace (`buffalo_sc` / ArcFace) · ONNX Runtime · Resemblyzer (`VoiceEncoder`) · PyTorch · ffmpeg

## Endpoints

| Method | Path | Input | Output / Purpose |
| --- | --- | --- | --- |
| `GET` | `/health` | — | Health check used by Spring Boot (`AiServiceClient`) |
| `POST` | `/face/enroll` | `file` (image upload) | Detects 1 face and returns `{"embedding": [512 floats]}` |
| `POST` | `/face/verify` | `file` (image) + `stored_embedding` (JSON form field) | Returns `{"match": bool, "score": float, "threshold": float}` |
| `POST` | `/voice/enroll` | `file` (`.wav` / `.webm` audio) | Converts to 16 kHz mono `.wav` via `ffmpeg` and returns `{"embedding": [256 floats]}` |
| `POST` | `/voice/verify` | `file` (audio) + `stored_embedding` (JSON form field) | Returns `{"match": bool, "score": float, "threshold": float}` |
| `GET` | `/docs` | — | Auto-generated interactive Swagger UI |

## Environment Variables

- `FACE_MODEL_NAME` (default: `buffalo_sc`; set `buffalo_l` for higher-capacity model)
- `FACE_MATCH_THRESHOLD` (default: `0.45`)
- `VOICE_MATCH_THRESHOLD` (default: `0.75`)

## Local Setup & Running

Requires `ffmpeg` on `PATH` (e.g., `brew install ffmpeg` on macOS).

```bash
cd ai-service
python3 -m venv .venv
source .venv/bin/activate
pip install fastapi uvicorn python-multipart numpy insightface onnxruntime torch librosa soundfile webrtcvad-wheels
pip install --no-deps resemblyzer
uvicorn main:app --host 0.0.0.0 --port 8000 --reload
```
