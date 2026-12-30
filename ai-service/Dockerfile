FROM python:3.10-slim

RUN apt-get update && apt-get install -y --no-install-recommends \
    ffmpeg \
    libgl1 \
    libglib2.0-0 \
    build-essential \
    && rm -rf /var/lib/apt/lists/*

WORKDIR /app

RUN pip install --no-cache-dir \
    fastapi \
    uvicorn \
    python-multipart \
    numpy \
    opencv-python-headless \
    insightface \
    onnxruntime \
    torch \
    librosa \
    soundfile \
    webrtcvad-wheels

RUN pip install --no-cache-dir --no-deps resemblyzer

COPY main.py face_service.py voice_service.py ./

EXPOSE 7860
CMD ["uvicorn", "main:app", "--host", "0.0.0.0", "--port", "7860"]
