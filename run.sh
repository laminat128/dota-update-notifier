#!/usr/bin/env bash
# Запуск ассистента из виртуального окружения.
set -euo pipefail
ROOT="$(cd "$(dirname "${BASH_SOURCE[0]}")" && pwd)"
cd "$ROOT"

# .venv/models могут быть ссылками на второй диск. Если он не смонтирован,
# пробуем подключить его автоматически (udisksctl не требует sudo).
ensure_data_disk() {
  local link target uuid
  for link in "$ROOT/.venv" "$ROOT/models" "$HOME/.ollama/models"; do
    [ -L "$link" ] || continue
    if [ -e "$link" ]; then
      continue
    fi
    target="$(readlink "$link")"
    # путь вида /media/user/<UUID>/… — достаём UUID
    uuid="$(printf '%s\n' "$target" \
      | sed -n 's#^/media/[^/]*/\([0-9a-fA-F-]\{36\}\)/.*#\1#p')"
    [ -n "$uuid" ] || continue
    echo "[run] диск с данными не смонтирован, подключаю $uuid…" >&2
    if command -v udisksctl >/dev/null 2>&1; then
      udisksctl mount -b "/dev/disk/by-uuid/$uuid" >&2 || true
    fi
    for _ in $(seq 1 20); do
      if [ -e "$link" ]; then
        break
      fi
      sleep 0.5
    done
  done
}

ensure_data_disk

if [ ! -x "$ROOT/.venv/bin/python" ]; then
  echo "[run] Не найден $ROOT/.venv/bin/python" >&2
  if [ -L "$ROOT/.venv" ]; then
    echo "[run] .venv указывает на $(readlink "$ROOT/.venv")" >&2
    echo "[run] Похоже, диск с данными не смонтирован. Подключите его и повторите запуск." >&2
  else
    echo "[run] Установите зависимости: ./install.sh" >&2
  fi
  exit 1
fi

OLLAMA_URL="${OLLAMA_URL:-http://localhost:11434}"

# Если Ollama не отвечает — поднимаем локальный сервер, если он установлен.
if ! curl -sf --max-time 1 "$OLLAMA_URL/api/tags" >/dev/null 2>&1; then
  OLLAMA_BIN=""
  if command -v ollama >/dev/null 2>&1; then
    OLLAMA_BIN="$(command -v ollama)"
  elif [ -x "$HOME/.local/bin/ollama" ]; then
    OLLAMA_BIN="$HOME/.local/bin/ollama"
  elif [ -x "$HOME/.local/ollama/bin/ollama" ]; then
    OLLAMA_BIN="$HOME/.local/ollama/bin/ollama"
  fi

  if [ -n "$OLLAMA_BIN" ]; then
    echo "[run] запускаю Ollama…" >&2
    nohup "$OLLAMA_BIN" serve >"${TMPDIR:-/tmp}/jarvis-ollama.log" 2>&1 &
    for _ in $(seq 1 30); do
      if curl -sf --max-time 1 "$OLLAMA_URL/api/tags" >/dev/null 2>&1; then
        break
      fi
      sleep 0.5
    done
  fi
fi

exec "$ROOT/.venv/bin/python" -m jarvis "$@"
