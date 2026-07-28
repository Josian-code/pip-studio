FROM python:3.12-alpine3.22

ENV PYTHONDONTWRITEBYTECODE=1 \
    PYTHONUNBUFFERED=1

WORKDIR /opt/pip-feedparser

COPY requirements.lock .
RUN apk upgrade --no-cache \
    && pip install --no-cache-dir --require-hashes -r requirements.lock

COPY app.py .

RUN adduser -D -u 10001 pipworker \
    && chown -R pipworker:pipworker /opt/pip-feedparser

USER pipworker

EXPOSE 8090

CMD ["uvicorn", "app:app", "--host", "0.0.0.0", "--port", "8090", "--workers", "1", "--no-access-log"]
