FROM python:3.11-slim
WORKDIR /app

# HF_HOME 固定到挂载卷，避免每次重建镜像都重新下载 840MB 模型
ENV PYTHONUNBUFFERED=1 \
    PIP_NO_CACHE_DIR=1 \
    HF_HOME=/app/.cache/huggingface

RUN apt-get update && apt-get install -y --no-install-recommends \
        build-essential \
    && rm -rf /var/lib/apt/lists/*

COPY requirements.txt .
RUN pip install --upgrade pip && pip install -r requirements.txt

COPY . .
EXPOSE 8000
CMD ["python", "api.py"]
