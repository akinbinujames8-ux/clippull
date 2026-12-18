#!/usr/bin/env bash
set -euo pipefail
cd "$(dirname "$0")"

if [ ! -d .venv ]; then
  python3 -m venv .venv
fi

.venv/bin/pip install -q -r backend/requirements.txt

exec .venv/bin/uvicorn main:app --app-dir backend \
  --host "${HOST:-0.0.0.0}" \
  --port "${PORT:-8000}"
