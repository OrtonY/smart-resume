# MinerU 3.4.5 API sidecar for Smart Resume PDF ingestion.
# This image is self-contained and exposes MinerU's FastAPI service on port 8000 (internal only).
# CPU pipeline mode is the default; GPU is enabled through compose override + MINERU_DEVICE_MODE.
FROM python:3.12-slim-bookworm

ARG MINERU_VERSION=3.4.5

ENV PYTHONDONTWRITEBYTECODE=1 \
    PYTHONUNBUFFERED=1 \
    PIP_NO_CACHE_DIR=1 \
    MINERU_DEVICE_MODE=cpu \
    MINERU_MODEL_SOURCE=modelscope \
    MINERU_API_OUTPUT_ROOT=/tmp/mineru-output \
    MINERU_API_MAX_CONCURRENT_REQUESTS=1 \
    MINERU_PROCESSING_WINDOW_SIZE=16

# libgl/libgomp etc. are required by the PDF rendering / OCR pipeline.
RUN apt-get update \
    && apt-get install -y --no-install-recommends \
        curl \
        fonts-noto-cjk \
        libgl1 \
        libglib2.0-0 \
        libgomp1 \
        libsm6 \
        libxext6 \
        libxrender1 \
        poppler-utils \
    && rm -rf /var/lib/apt/lists/*

# 3.4.x keeps the /file_parse JSON contract (md_content) used by DocumentParsingService.
# The default PyPI torch wheel includes CUDA support, so the same image works in CPU mode and
# (with the GPU compose override) on an NVIDIA GPU.
RUN pip install --upgrade pip \
    && pip install "mineru[core]==${MINERU_VERSION}" six

RUN mkdir -p /tmp/mineru-output

EXPOSE 8000

HEALTHCHECK --interval=30s --timeout=10s --start-period=120s --retries=5 \
    CMD curl --fail --silent --show-error --max-time 5 http://127.0.0.1:8000/health || exit 1

CMD ["mineru-api", "--host", "0.0.0.0", "--port", "8000"]
