#!/bin/sh
set -u

# Registers a free Cloudflare WARP device and exposes it as a local SOCKS5
# proxy. yt-dlp uses it via YTDLP_PROXY when the port is listening.
start_warp() {
  mkdir -p /tmp/warp
  cd /tmp/warp || return 0
  attempt=1
  while [ "$attempt" -le 5 ]; do
    rm -f config.json
    if printf 'y\n' | timeout 45 usque register > /tmp/warp-register.log 2>&1 && [ -s config.json ]; then
      usque socks -b 127.0.0.1 -p 1080 > /tmp/warp-socks.log 2>&1 &
      socks_pid=$!
      n=1
      while [ "$n" -le 15 ]; do
        n=$((n + 1))
        sleep 1
        if curl -s -m 3 -x socks5h://127.0.0.1:1080 https://www.cloudflare.com/cdn-cgi/trace 2>/dev/null | grep -q 'warp=on'; then
          echo "warp: ready"
          return 0
        fi
      done
      kill "$socks_pid" 2>/dev/null || true
    fi
    sleep 3
    attempt=$((attempt + 1))
  done
  echo "warp: unavailable, continuing direct"
  return 0
}

if [ "${WARP_PROXY:-1}" = "1" ]; then
  start_warp &
fi

cd /app/backend || exit 1
exec uvicorn main:app --host 0.0.0.0 --port "${PORT:-8000}"
