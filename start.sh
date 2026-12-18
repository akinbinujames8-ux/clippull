#!/usr/bin/env bash
set -euo pipefail
cd "$(dirname "$0")"

PORT="${PORT:-8000}"
HEALTH="http://127.0.0.1:${PORT}/api/health"
BIN="${CLOUDFLARED_BIN:-$HOME/.local/bin/cloudflared}"

if curl -sf -m 2 "$HEALTH" >/dev/null; then
  echo "server: already running on :${PORT}"
else
  nohup ./run.sh > .server.log 2>&1 &
  for _ in $(seq 1 40); do
    curl -sf -m 2 "$HEALTH" >/dev/null && break
    sleep 1
  done
  curl -sf -m 2 "$HEALTH" >/dev/null || {
    echo "server: failed to start — see .server.log"
    exit 1
  }
  echo "server: started on :${PORT}"
fi

if [ ! -x "$BIN" ]; then
  echo "tunnel: cloudflared not found at $BIN (set CLOUDFLARED_BIN)"
  echo "local:  http://127.0.0.1:${PORT}"
  exit 0
fi

if pgrep -f "[c]loudflared tunnel --url" >/dev/null; then
  url=$(grep -o 'https://[a-z0-9-]*\.trycloudflare\.com' .tunnel.log 2>/dev/null | head -1 || true)
  echo "tunnel: already running${url:+ — $url}"
  echo "local:  http://127.0.0.1:${PORT}"
  exit 0
fi

nohup "$BIN" tunnel --url "http://127.0.0.1:${PORT}" --no-autoupdate > .tunnel.log 2>&1 &
url=""
for _ in $(seq 1 40); do
  url=$(grep -o 'https://[a-z0-9-]*\.trycloudflare\.com' .tunnel.log 2>/dev/null | head -1 || true)
  [ -n "$url" ] && break
  sleep 1
done

echo "tunnel: ${url:-failed — see .tunnel.log}"
echo "local:  http://127.0.0.1:${PORT}"
