#!/usr/bin/env python3
"""Однократная генерация локальной озвучки иврита из data.js.

Запуск: python3 generate_audio.py
Результат: папка audio/*.mp3 и файл audio.js (карта текст -> файл).
Приложение использует эти файлы, даже если в браузере нет голосов.
"""
import hashlib
import json
import os
import re
import time
from concurrent.futures import ThreadPoolExecutor, as_completed

import requests

HERE = os.path.dirname(os.path.abspath(__file__))
AUDIO_DIR = os.path.join(HERE, "audio")
URL = "https://translate.google.com/translate_tts"
HEADERS = {"User-Agent": "Mozilla/5.0"}


def load_data():
    with open(os.path.join(HERE, "data.js"), encoding="utf-8") as f:
        src = f.read()
    start = src.index("{", src.index("const DATA"))
    end = src.rindex("}") + 1
    obj = src[start:end]
    obj = re.sub(r"([{,])(\s*)([A-Za-z_][A-Za-z0-9_]*)\s*:", r'\1\2"\3":', obj)
    obj = obj.replace("'", '"')
    obj = re.sub(r",(\s*[}\]])", r"\1", obj)
    return json.loads(obj)


def collect_texts(data):
    texts = []
    texts.extend(letter["name"] for letter in data["letters"])
    for final in data["finals"]:
        source = next(l for l in data["letters"] if l["ch"] == final["from"])
        texts.append(source["name"])
    texts.extend(n["example"].split(" / ")[0] for n in data["nikud"])
    texts.extend(w["he"] for w in data["words"])
    texts.extend(s["he"] for s in data["syllables"])
    texts.extend(d["he"] for d in data["dialogue"])
    return list(dict.fromkeys(texts))


def is_mp3(content):
    return len(content) > 500 and content[0] == 0xFF and (content[1] & 0xE0) == 0xE0


def fetch(text):
    name = hashlib.sha1(text.encode("utf-8")).hexdigest()[:12] + ".mp3"
    path = os.path.join(AUDIO_DIR, name)
    if os.path.exists(path) and os.path.getsize(path) > 500:
        return text, name, None
    error = None
    for attempt in range(4):
        try:
            r = requests.get(
                URL,
                params={"ie": "UTF-8", "q": text, "tl": "he", "client": "tw-ob"},
                headers=HEADERS,
                timeout=25,
            )
            if r.status_code == 200 and is_mp3(r.content):
                with open(path, "wb") as f:
                    f.write(r.content)
                return text, name, None
            error = f"HTTP {r.status_code}, {len(r.content)} bytes"
        except Exception as exc:  # noqa: BLE001
            error = str(exc)
        time.sleep(0.5 * (attempt + 1))
    return text, None, error


def main():
    os.makedirs(AUDIO_DIR, exist_ok=True)
    texts = collect_texts(load_data())
    print(f"Файлов озвучки: {len(texts)}")

    result = {}
    failures = []
    with ThreadPoolExecutor(max_workers=6) as pool:
        futures = {pool.submit(fetch, text): text for text in texts}
        for future in as_completed(futures):
            text, name, error = future.result()
            if name:
                result[text] = name
            else:
                failures.append((text, error))

    lines = [
        "/* Сгенерировано generate_audio.py. Не редактировать вручную. */",
        "const AUDIO_MAP = {",
    ]
    for text in texts:
        if text in result:
            lines.append("  " + json.dumps(text, ensure_ascii=False) + ': "audio/' + result[text] + '",')
    lines.append("};")
    with open(os.path.join(HERE, "audio.js"), "w", encoding="utf-8") as f:
        f.write("\n".join(lines) + "\n")

    print(f"Готово: {len(result)} файлов, ошибок: {len(failures)}")
    for text, error in failures:
        print("  НЕ ПОЛУЧИЛОСЬ:", repr(text), error)


if __name__ == "__main__":
    main()
