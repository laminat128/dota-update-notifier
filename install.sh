#!/usr/bin/env bash
# Установка Джарвиса: окружение, зависимости, модели распознавания и голоса.
set -euo pipefail

ROOT="$(cd "$(dirname "${BASH_SOURCE[0]}")" && pwd)"
cd "$ROOT"

VOICE_ONLY=0
WITH_PIPER=0
WITH_OLLAMA=0
for arg in "$@"; do
  case "$arg" in
    --voice-only) VOICE_ONLY=1 ;;
    --with-piper) WITH_PIPER=1 ;;
    --with-ollama) WITH_OLLAMA=1 ;;
    -h|--help)
      cat <<'EOF'
Использование: ./install.sh [--voice-only] [--with-piper] [--with-ollama]

  --voice-only   только скачать голос
  --with-piper   попробовать скачать голос Piper (может быть недоступен)
  --with-ollama  установить Ollama в ~/.local без sudo
EOF
      exit 0
      ;;
    *) echo "Неизвестный аргумент: $arg" >&2; exit 2 ;;
  esac
done

VENV="$ROOT/.venv"
PY="$VENV/bin/python"

ensure_venv() {
  PYTHON="${PYTHON:-python3}"
  if [ -x "$PY" ]; then
    return
  fi
  echo "== Виртуальное окружение =="
  if ! "$PYTHON" -m venv "$VENV" 2>/dev/null; then
    echo "Модуль venv неполный — ставлю pip вручную…"
    rm -rf "$VENV"
    "$PYTHON" -m venv --without-pip "$VENV"
    curl -fsSL https://bootstrap.pypa.io/get-pip.py -o "$VENV/get-pip.py"
    "$VENV/bin/python" "$VENV/get-pip.py"
    rm -f "$VENV/get-pip.py"
  fi
  "$PY" -m pip install --upgrade pip wheel >/dev/null
}

download_models() {
  echo
  echo "== Модель распознавания речи (Whisper medium, ~1.5 ГБ) =="
  "$PY" "$ROOT/scripts/download_whisper.py" medium || {
    echo "ВНИМАНИЕ: не удалось скачать Whisper. Ассистент не сможет слушать." >&2
  }

  if [ "$WITH_PIPER" = "1" ]; then
    echo
    echo "== Голос Piper =="
    if ! "$ROOT/scripts/download_voice.sh"; then
      echo "Piper недоступен — остаётся Silero." >&2
    fi
  fi

  echo
  echo "== Голос Silero (запасной, ~40 МБ) =="
  "$PY" "$ROOT/scripts/download_silero.py" || true
}

if [ "$VOICE_ONLY" = "1" ]; then
  ensure_venv
  if [ "$WITH_PIPER" = "1" ]; then
    "$ROOT/scripts/download_voice.sh" || true
  fi
  "$PY" "$ROOT/scripts/download_silero.py" || true
  exit 0
fi

echo "== Проверка системных библиотек =="
if ! ldconfig -p 2>/dev/null | grep -q libportaudio; then
  echo "ВНИМАНИЕ: не найдена libportaudio2 (нужна для микрофона)."
  echo "Установите: sudo apt install libportaudio2"
fi
if ! command -v pactl >/dev/null 2>&1; then
  echo "ВНИМАНИЕ: нет pactl (управление громкостью)."
  echo "Установите: sudo apt install pulseaudio-utils"
fi
if ! command -v notify-send >/dev/null 2>&1; then
  echo "ВНИМАНИЕ: нет notify-send (уведомления таймеров)."
  echo "Установите: sudo apt install libnotify-bin"
fi

ensure_venv

echo
echo "== Python-зависимости =="
"$PY" -m pip install -r "$ROOT/requirements.txt"

echo
echo "== PyTorch для голоса и Whisper =="
if command -v nvidia-smi >/dev/null 2>&1; then
  "$PY" -m pip install --index-url https://download.pytorch.org/whl/cu124 \
    --extra-index-url https://pypi.org/simple "torch==2.6.0+cu124" || {
      echo "CUDA-сборка не встала — ставлю CPU-версию." >&2
      "$PY" -m pip install --index-url https://download.pytorch.org/whl/cpu \
        --extra-index-url https://pypi.org/simple "torch==2.6.0+cpu"
    }
  echo
  echo "== CUDA-библиотеки для распознавания =="
  "$PY" -m pip install -r "$ROOT/requirements-cuda.txt" || true
else
  "$PY" -m pip install --index-url https://download.pytorch.org/whl/cpu \
    --extra-index-url https://pypi.org/simple "torch==2.6.0+cpu"
fi

download_models

if [ ! -f "$ROOT/config.toml" ]; then
  cp "$ROOT/config.example.toml" "$ROOT/config.toml"
  echo
  echo "Создан config.toml — можно править под себя."
fi

echo
echo "== Языковая модель =="
if [ "$WITH_OLLAMA" = "1" ]; then
  "$ROOT/scripts/install_ollama.sh"
fi

if ! command -v ollama >/dev/null 2>&1 && [ ! -x "$HOME/.local/bin/ollama" ]; then
  cat <<'EOF'
Ollama не установлена. Это «мозг» ассистента. Два варианта:

  # без sudo, в домашнюю папку:
  ./install.sh --with-ollama

  # системная установка:
  curl -fsSL https://ollama.com/install.sh | sh

Затем скачайте модель (около 4.7 ГБ):

  ollama pull qwen2.5:7b
EOF
else
  echo "Ollama найдена. Запуск: ollama serve"
  echo "Модель: ollama pull qwen2.5:7b"
fi

echo
echo "Готово. Проверка:  ./run.sh --check"
echo "Запуск:           ./run.sh"
echo "Текстовый режим:  ./run.sh --text"
