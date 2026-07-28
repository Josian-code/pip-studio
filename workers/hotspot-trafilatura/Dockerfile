FROM python:3.12-slim-bookworm

ENV PYTHONDONTWRITEBYTECODE=1 \
    PYTHONUNBUFFERED=1

WORKDIR /opt/pip-trafilatura

COPY requirements.lock .
RUN apt-get update \
    && apt-get upgrade -y \
    && apt-get install -y --no-install-recommends curl \
    && pip install --no-cache-dir --require-hashes -r requirements.lock \
    && rm -rf /var/lib/apt/lists/*

COPY app.py .

RUN useradd --create-home --uid 10001 pipworker \
    && chown -R pipworker:pipworker /opt/pip-trafilatura

USER pipworker

EXPOSE 8090

CMD ["uvicorn", "app:app", "--host", "0.0.0.0", "--port", "8090", "--workers", "1", "--no-access-log"]
