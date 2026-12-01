"""Скачивание модели Whisper (.pt) с открытого CDN Azure.

HuggingFace в некоторых сетях заблокирован, а официальные веса Whisper
лежат на openaipublic.azureedge.net и доступны.
"""

from __future__ import annotations

import argparse
import sys
from pathlib import Path

import requests

ROOT = Path(__file__).resolve().parent.parent


def model_urls() -> dict[str, str]:
    import whisper

    return dict(whisper._MODELS)  # noqa: SLF001


def main() -> int:
    parser = argparse.ArgumentParser()
    parser.add_argument("size", nargs="?", default="medium")
    parser.add_argument("--dest", default=str(ROOT / "models" / "whisper"))
    args = parser.parse_args()

    try:
        urls = model_urls()
    except ImportError:
        print("openai-whisper не установлен. Запустите ./install.sh", file=sys.stderr)
        return 1

    if args.size not in urls:
        print(f"Неизвестный размер: {args.size}. Доступно: {', '.join(urls)}", file=sys.stderr)
        return 2

    dest = Path(args.dest).expanduser()
    dest.mkdir(parents=True, exist_ok=True)
    target = dest / f"{args.size}.pt"

    if target.is_file() and target.stat().st_size > 1_000_000:
        print(f"Уже есть: {target}")
        return 0

    url = urls[args.size]
    print(f"Скачиваю {args.size}.pt …", flush=True)
    try:
        with requests.get(url, stream=True, timeout=120) as resp:
            resp.raise_for_status()
            total = int(resp.headers.get("content-length", 0))
            done = 0
            with target.open("wb") as fh:
                for chunk in resp.iter_content(chunk_size=1024 * 1024):
                    if not chunk:
                        continue
                    fh.write(chunk)
                    done += len(chunk)
                    if total:
                        print(
                            f"\r  {done * 100 // total:3d}%  "
                            f"{done / 1e6:.0f}/{total / 1e6:.0f} МБ",
                            end="",
                        )
        print()
    except Exception as exc:
        target.unlink(missing_ok=True)
        print(f"Не удалось скачать модель: {exc}", file=sys.stderr)
        return 1

    print(f"Модель готова: {target}")
    return 0


if __name__ == "__main__":
    raise SystemExit(main())
