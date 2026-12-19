FROM python:3.12-slim

ENV PYTHONUNBUFFERED=1 \
    WARP_PROXY=1 \
    YTDLP_PROXY=socks5h://127.0.0.1:1080 \
    DENO_INSTALL=/usr/local

# ffmpeg for merging, Deno as yt-dlp's JS runtime, usque for a free
# Cloudflare WARP SOCKS5 proxy (YouTube blocks plain datacenter IPs).
RUN apt-get update \
    && apt-get install -y --no-install-recommends ffmpeg ca-certificates curl unzip \
    && curl -fsSL https://deno.land/install.sh | sh \
    && curl -fsSL -o /tmp/usque.zip https://github.com/Diniboy1123/usque/releases/download/v5.0.0/usque_5.0.0_linux_amd64.zip \
    && unzip -j -o /tmp/usque.zip usque -d /usr/local/bin \
    && chmod +x /usr/local/bin/usque \
    && rm -f /tmp/usque.zip \
    && rm -rf /var/lib/apt/lists/*

WORKDIR /app

COPY backend/requirements.txt backend/requirements.txt
RUN pip install --no-cache-dir -r backend/requirements.txt

COPY backend backend
COPY frontend frontend
COPY docker-entrypoint.sh /app/docker-entrypoint.sh
RUN chmod +x /app/docker-entrypoint.sh

WORKDIR /app/backend
EXPOSE 8000

CMD ["/app/docker-entrypoint.sh"]
