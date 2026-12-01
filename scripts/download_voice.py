"""Скачивание голоса Piper через huggingface_hub.

Прямые ссылки на CDN HuggingFace в некоторых сетях блокируются,
а официальный клиент использует рабочий мост (xet).
"""

from __future__ import annotations

import argparse
import shutil
import sys
import tempfile
from pathlib import Path

ROOT = Path(__file__).resolve().parent.parent
REPO = "rhasspy/piper-voices"


def parse_voice(voice: str) -> tuple[str, str, str, str]:
    """ru_RU-dmitri-medium -> (ru, ru_RU, dmitri, medium)."""
    parts = voice.split("-")
    if len(parts) != 3:
        raise SystemExit(f"Ожидается имя вида ru_RU-dmitri-medium, получено: {voice}")
    lang_region, name, quality = parts
    return lang_region.split("_")[0], lang_region, name, quality


def main() -> int:
    parser = argparse.ArgumentParser()
    parser.add_argument("voice", nargs="?", default="ru_RU-dmitri-medium")
    parser.add_argument("--dest", default=str(ROOT / "models" / "piper"))
    args = parser.parse_args()

    try:
        from huggingface_hub import hf_hub_download
    except ImportError:
        print(
            "huggingface_hub не установлен. Запустите ./install.sh",
            file=sys.stderr,
        )
        return 1

    lang, lang_region, name, quality = parse_voice(args.voice)
    dest = Path(args.dest).expanduser()
    dest.mkdir(parents=True, exist_ok=True)

    with tempfile.TemporaryDirectory() as tmp:
        for ext in ("onnx", "onnx.json"):
            target = dest / f"{args.voice}.{ext}"
            if target.is_file() and target.stat().st_size > 0:
                print(f"Уже есть: {target}")
                continue
            remote = f"{lang}/{lang_region}/{name}/{quality}/{args.voice}.{ext}"
            print(f"Скачиваю {remote} …", flush=True)
            path = hf_hub_download(
                repo_id=REPO, filename=remote, local_dir=tmp
            )
            shutil.copy2(path, target)

    print(f"Голос готов: {dest / (args.voice + '.onnx')}")
    return 0


if __name__ == "__main__":
    raise SystemExit(main())
