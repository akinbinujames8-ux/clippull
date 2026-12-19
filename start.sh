#!/usr/bin/env bash
set -euo pipefail
cd "$(dirname "$0")"

PORT="${PORT:-8000}"
HEALTH="http://127.0.0.1:${PORT}/api/health"
BIN="${CLOUDFLARED_BIN:-$HOME/.local/bin/cloudflared}"
WARP_DIR="${CLIPPULL_WARP_DIR:-$HOME/.cache/clippull-warp}"
WARP_VERSION="5.0.0"
WARP_SOCKS="socks5h://127.0.0.1:1080"

warp_ok() {
  curl -s -m 6 -x "$WARP_SOCKS" https://www.cloudflare.com/cdn-cgi/trace 2>/dev/null | grep -q 'warp=on'
}

start_warp() {
  mkdir -p "$WARP_DIR"
  if [ ! -x "$WARP_DIR/usque" ]; then
    case "$(uname -m)" in
      aarch64|arm64) asset="usque_${WARP_VERSION}_linux_arm64.zip" ;;
      x86_64|amd64) asset="usque_${WARP_VERSION}_linux_amd64.zip" ;;
      *) echo "warp: no usque build for $(uname -m)"; return 0 ;;
    esac
    curl -fsSL -o "$WARP_DIR/usque.zip" \
      "https://github.com/Diniboy1123/usque/releases/download/v${WARP_VERSION}/${asset}"
    unzip -j -o "$WARP_DIR/usque.zip" usque -d "$WARP_DIR" >/dev/null
    chmod +x "$WARP_DIR/usque"
  fi
  if [ ! -s "$WARP_DIR/config.json" ]; then
    for _ in 1 2 3 4 5; do
      rm -f "$WARP_DIR/config.json"
      (cd "$WARP_DIR" && printf 'y\n' | timeout 45 ./usque register > register.log 2>&1) || true
      [ -s "$WARP_DIR/config.json" ] && break
      sleep 3
    done
  fi
  [ -s "$WARP_DIR/config.json" ] || return 0
  (
    cd "$WARP_DIR"
    nohup ./usque socks -b 127.0.0.1 -p 1080 > socks.log 2>&1 &
    echo $! > socks.pid
  )
}

if [ "${WARP_PROXY:-1}" = "1" ] && ! warp_ok; then
  if [ -f "$WARP_DIR/socks.pid" ]; then
    kill "$(cat "$WARP_DIR/socks.pid" 2>/dev/null || true)" 2>/dev/null || true
  fi
  if [ -f /tmp/opencode/warp/socks.pid ]; then
    kill "$(cat /tmp/opencode/warp/socks.pid 2>/dev/null || true)" 2>/dev/null || true
  fi
  pkill -f '[u]sque socks -b 127.0.0.1 -p 1080' 2>/dev/null || true
  start_warp
  for _ in $(seq 1 20); do
    warp_ok && break
    sleep 1
  done
fi

if warp_ok; then
  export YTDLP_PROXY="$WARP_SOCKS"
  echo "warp: ready"
else
  echo "warp: unavailable — YouTube may be blocked (set WARP_PROXY=0 to skip)"
fi

if curl -sf -m 2 "$HEALTH" >/dev/null; then
  echo "server: already running on :${PORT}"
else
  nohup ./run.sh > .server.log 2>&1 &
  for _ in $(seq 1 60); do
    curl -sf -m 2 "$HEALTH" >/dev/null && break
    sleep 1
  done
  if ! curl -sf -m 2 "$HEALTH" >/dev/null; then
    echo "server: failed to start — see .server.log"
    exit 1
  fi
  echo "server: started on :${PORT}"
fi

if [ ! -x "$BIN" ]; then
  echo "tunnel: cloudflared not found at $BIN (set CLOUDFLARED_BIN)"
  echo "local:  http://127.0.0.1:${PORT}"
  exit 0
fi

tunnel_url() {
  grep -o 'https://[a-z0-9-]*\.trycloudflare\.com' .tunnel.log 2>/dev/null | head -1 || true
}

url="$(tunnel_url)"
if pgrep -f "[c]loudflared tunnel --url" >/dev/null \
  && [ -n "$url" ] \
  && curl -sf -m 10 "$url/api/health" >/dev/null 2>&1; then
  echo "tunnel: already running — $url"
else
  pkill -f "[c]loudflared tunnel --url" 2>/dev/null || true
  sleep 1
  : > .tunnel.log
  nohup "$BIN" tunnel --url "http://127.0.0.1:${PORT}" --no-autoupdate > .tunnel.log 2>&1 &
  url=""
  for _ in $(seq 1 45); do
    url="$(tunnel_url)"
    [ -n "$url" ] && break
    sleep 1
  done
  if [ -n "$url" ]; then
    for _ in $(seq 1 20); do
      curl -sf -m 5 "$url/api/health" >/dev/null 2>&1 && break
      sleep 1
    done
  fi
  echo "tunnel: ${url:-failed — see .tunnel.log}"
fi

echo "local:  http://127.0.0.1:${PORT}"
