#!/usr/bin/env bash
# Скачивает голос Piper в models/piper.
# Использование: ./scripts/download_voice.sh [ru_RU-dmitri-medium]
set -euo pipefail

ROOT="$(cd "$(dirname "${BASH_SOURCE[0]}")/.." && pwd)"
VOICE="${1:-${JARVIS_VOICE:-ru_RU-dmitri-medium}}"
DEST="$ROOT/models/piper"

# Основной путь — через huggingface_hub (переживает блокировку CDN).
PYTHON="$ROOT/.venv/bin/python"
if [ -x "$PYTHON" ]; then
  "$PYTHON" "$ROOT/scripts/download_voice.py" "$VOICE" --dest "$DEST"
  exit $?
fi

# Запасной путь — прямой curl.
IFS='-' read -r LANG_REGION NAME QUALITY <<< "$VOICE"
if [ -z "${QUALITY:-}" ]; then
  echo "Ожидается имя вида ru_RU-dmitri-medium" >&2
  exit 2
fi
LANG_CODE="${LANG_REGION%%_*}"
BASE="https://huggingface.co/rhasspy/piper-voices/resolve/main/$LANG_CODE/$LANG_REGION/$NAME/$QUALITY"

mkdir -p "$DEST"
for ext in onnx onnx.json; do
  FILE="$DEST/$VOICE.$ext"
  if [ -s "$FILE" ]; then
    echo "Уже есть: $FILE"
    continue
  fi
  echo "Скачиваю $VOICE.$ext …"
  curl -fL --retry 3 --retry-all-errors -o "$FILE.part" "$BASE/$VOICE.$ext"
  mv "$FILE.part" "$FILE"
done

echo "Голос готов: $DEST/$VOICE.onnx"
