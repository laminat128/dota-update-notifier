"""Самопроверка без микрофона: синтез → файл → распознавание.

Синтезирует фразу голосом ассистента, затем распознаёт её тем же
Whisper, который слушает микрофон. Показывает, сколько времени
занимает каждый этап.

    .venv/bin/python scripts/selftest.py
    .venv/bin/python scripts/selftest.py "Джарвис, который час?"
"""

from __future__ import annotations

import sys
import time
import wave
from pathlib import Path

ROOT = Path(__file__).resolve().parent.parent
sys.path.insert(0, str(ROOT))

from jarvis.config import load_config  # noqa: E402
from jarvis.stt import SpeechToText  # noqa: E402
from jarvis.tts import Speaker  # noqa: E402

PHRASE = "Джарвис, который час и какая сегодня погода?"


def read_wav(path: Path) -> tuple[object, int]:
    import numpy as np

    with wave.open(str(path), "rb") as wav:
        rate = wav.getframerate()
        channels = wav.getnchannels()
        width = wav.getsampwidth()
        raw = wav.readframes(wav.getnframes())

    data = np.frombuffer(raw, dtype=np.int16)
    if channels > 1:
        data = data.reshape(-1, channels).mean(axis=1).astype(np.int16)
    if width != 2:
        raise SystemExit(f"Неожиданная разрядность WAV: {width * 8} бит")

    if rate != 16000:
        import numpy as np

        n = int(len(data) * 16000 / rate)
        data = np.interp(
            np.linspace(0, len(data) - 1, n),
            np.arange(len(data)),
            data.astype(np.float32),
        ).astype(np.int16)
    return data, rate


def main() -> int:
    phrase = sys.argv[1] if len(sys.argv) > 1 else PHRASE
    cfg = load_config()

    print(f"Фраза: {phrase}\n")

    print("== Синтез ==")
    speaker = Speaker(cfg.tts, cfg.audio.output_device)
    t0 = time.time()
    speaker.load()
    print(f"движок: {speaker.engine_name} (загрузка {time.time() - t0:.1f} с)")

    wav_path = ROOT / "models" / "selftest.wav"
    t0 = time.time()
    speaker.synthesize_to_file(phrase, wav_path)
    synth_time = time.time() - t0
    audio, _rate = read_wav(wav_path)
    duration = len(audio) / 16000
    print(
        f"синтез: {synth_time:.2f} с на {duration:.2f} с речи "
        f"(RTF {synth_time / max(duration, 0.01):.2f})"
    )

    print("\n== Распознавание ==")
    stt = SpeechToText(cfg.stt)
    print(f"движок: {stt.description}")
    stt.transcribe(audio[:16000])  # прогрев
    t0 = time.time()
    text = stt.transcribe(audio)
    print(f"распознано за {time.time() - t0:.2f} с: «{text}»")

    print("\n== Итог ==")
    if text.strip():
        print("OK: речь распознана")
        return 0
    print("FAIL: распознавание вернуло пустую строку")
    return 1


if __name__ == "__main__":
    raise SystemExit(main())
