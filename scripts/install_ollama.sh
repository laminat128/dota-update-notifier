#!/usr/bin/env bash
# Устанавливает Ollama в ~/.local (без sudo) и запускает сервер.
set -euo pipefail

DEST="${OLLAMA_HOME:-$HOME/.local/ollama}"
BIN="$DEST/bin/ollama"

if [ -x "$BIN" ]; then
  echo "Ollama уже установлена: $BIN"
  "$BIN" --version
  exit 0
fi

echo "== Скачиваю Ollama =="
URL="$(python3 - <<'EOF'
import json, urllib.request
rel = json.load(urllib.request.urlopen(
    "https://api.github.com/repos/ollama/ollama/releases/latest", timeout=30))
for a in rel["assets"]:
    if a["name"] == "ollama-linux-amd64.tar.zst":
        print(a["browser_download_url"])
        break
EOF
)"

if [ -z "${URL:-}" ]; then
  echo "Не удалось найти ссылку на сборку Ollama." >&2
  exit 1
fi

mkdir -p "$DEST" "$HOME/.local/bin"
TMP="$(mktemp -d)"
trap 'rm -rf "$TMP"' EXIT

curl -fL --retry 3 -o "$TMP/ollama.tar.zst" "$URL"
tar --zstd -xf "$TMP/ollama.tar.zst" -C "$DEST"
ln -sf "$BIN" "$HOME/.local/bin/ollama"

echo "Ollama установлена: $BIN"
"$BIN" --version
echo
echo "Запуск сервера:  $BIN serve"
echo "Скачать модель:  $BIN pull qwen2.5:7b"
