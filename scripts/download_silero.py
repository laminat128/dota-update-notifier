"""Скачивание модели Silero TTS (русский голос, ~40 МБ)."""

from __future__ import annotations

import argparse
import sys
from pathlib import Path

import requests

ROOT = Path(__file__).resolve().parent.parent
URL = "https://models.silero.ai/models/tts/ru/v4_ru.pt"


def main() -> int:
    parser = argparse.ArgumentParser()
    parser.add_argument("--dest", default=str(ROOT / "models" / "silero"))
    parser.add_argument("--url", default=URL)
    args = parser.parse_args()

    dest = Path(args.dest).expanduser()
    dest.mkdir(parents=True, exist_ok=True)
    target = dest / Path(args.url).name

    if target.is_file() and target.stat().st_size > 1_000_000:
        print(f"Уже есть: {target}")
        return 0

    print(f"Скачиваю {args.url} …", flush=True)
    try:
        with requests.get(args.url, stream=True, timeout=60) as resp:
            resp.raise_for_status()
            total = int(resp.headers.get("content-length", 0))
            done = 0
            with target.open("wb") as fh:
                for chunk in resp.iter_content(chunk_size=1024 * 256):
                    if not chunk:
                        continue
                    fh.write(chunk)
                    done += len(chunk)
                    if total:
                        percent = done * 100 // total
                        print(f"\r  {percent:3d}%  {done / 1e6:.1f}/{total / 1e6:.1f} МБ", end="")
        print()
    except Exception as exc:
        target.unlink(missing_ok=True)
        print(f"Не удалось скачать модель: {exc}", file=sys.stderr)
        return 1

    print(f"Модель готова: {target}")
    return 0


if __name__ == "__main__":
    raise SystemExit(main())
