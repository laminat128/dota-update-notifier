#!/usr/bin/env python3
"""Проверка обновлений Dota 2 и публикация событий для Android-приложения.

Источники (бесплатные, без ключей):
  * RSS Steam store — патчноуты и объявления;
  * Steam Web API ISteamNews — тот же поток в виде JSON (резервный канал);
  * api.steamcmd.net — build ID публичной ветки клиента Dota 2 (app 570).

Скрипт ничего не отправляет сам: он пишет dota-events.json, который читает
APK. Приложение само решает, показывать уведомление или нет.
"""

from __future__ import annotations

import argparse
import html
import json
import re
import sys
import urllib.request
import xml.etree.ElementTree as ET
from datetime import datetime, timezone
from email.utils import parsedate_to_datetime
from pathlib import Path

APPID = 570
STEAM_API_URL = (
    "https://api.steampowered.com/ISteamNews/GetNewsForApp/v2/"
    "?appid=570&count=25&maxlength=800&format=json"
)
STEAM_RSS_URL = "https://store.steampowered.com/feeds/news/app/570/?l=english&cc=us"
BUILD_URL = "https://api.steamcmd.net/v1/info/570"
PATCH_RE = re.compile(r"\b(patch|update|hotfix)\b|\b7\.\d+[a-z]?\b", re.IGNORECASE)
MAX_EVENTS = 20


def http_get(url: str, timeout: int = 25) -> bytes:
    request = urllib.request.Request(
        url,
        headers={
            "User-Agent": "dota-update-checker/1.0 (+github-actions)",
            "Accept": "application/json, application/xml, text/xml, */*",
            "Cache-Control": "no-cache",
        },
    )
    with urllib.request.urlopen(request, timeout=timeout) as response:
        return response.read(4_000_000)


def clean_html(value: str) -> str:
    value = re.sub(r"<[^>]+>", " ", value or "")
    value = html.unescape(value)
    return re.sub(r"\s+", " ", value).strip()[:240]


def iso(epoch: int) -> str:
    if not epoch:
        return datetime.now(timezone.utc).isoformat(timespec="seconds").replace("+00:00", "Z")
    return datetime.fromtimestamp(epoch, timezone.utc).isoformat(timespec="seconds").replace("+00:00", "Z")


def read_rss(data: bytes) -> list[dict]:
    root = ET.fromstring(data)
    items = []
    for node in root.findall("./channel/item"):
        title = (node.findtext("title") or "").strip()
        if not PATCH_RE.search(title):
            continue
        url = (node.findtext("link") or "").strip()
        try:
            when = parsedate_to_datetime(node.findtext("pubDate") or "")
            date = int(when.timestamp()) if when else 0
        except (TypeError, ValueError):
            date = 0
        items.append(
            {
                "id": (node.findtext("guid") or url).strip(),
                "title": title,
                "url": url,
                "date": date,
                "text": clean_html(node.findtext("description") or ""),
            }
        )
    return items


def read_steam_api(data: bytes) -> list[dict]:
    payload = json.loads(data)
    items = []
    for node in payload.get("appnews", {}).get("newsitems", []):
        title = (node.get("title") or "").strip()
        if not PATCH_RE.search(title):
            continue
        items.append(
            {
                "id": str(node.get("gid", "")),
                "title": title,
                "url": node.get("url") or "",
                "date": int(node.get("date") or 0),
                "text": clean_html(node.get("contents") or ""),
            }
        )
    return items


def news_key(item: dict) -> str:
    """Один и тот же пост в RSS и Steam API имеет разные id — сравним числовой gid."""
    for candidate in (item["url"], item["id"]):
        match = re.search(r"/view/(\d+)", candidate) or re.search(r"\b(\d{10,})\b", candidate)
        if match:
            return match.group(1)
    return item["id"]


def fetch_news() -> tuple[list[dict], list[str]]:
    all_items: dict[str, dict] = {}
    errors: list[str] = []
    for name, url, parser in (
        ("RSS", STEAM_RSS_URL, read_rss),
        ("Steam API", STEAM_API_URL, read_steam_api),
    ):
        try:
            for item in parser(http_get(url)):
                all_items.setdefault(news_key(item), item)
        except Exception as exc:  # один канал может быть недоступен — используем другой
            errors.append(f"{name}: {type(exc).__name__}: {exc}")
    news = sorted(all_items.values(), key=lambda item: item["date"], reverse=True)
    return news, errors


def fetch_build() -> tuple[str, int]:
    payload = json.loads(http_get(BUILD_URL))
    branch = payload["data"][str(APPID)]["depots"]["branches"]["public"]
    return str(branch["buildid"]), int(branch.get("timebuildupdated") or 0)


def load_json(path: Path, fallback):
    if not path.exists():
        return fallback
    try:
        return json.loads(path.read_text(encoding="utf-8"))
    except (json.JSONDecodeError, OSError):
        return fallback


def save_json(path: Path, value) -> None:
    path.parent.mkdir(parents=True, exist_ok=True)
    path.write_text(json.dumps(value, ensure_ascii=False, indent=2) + "\n", encoding="utf-8")


def make_event(event_id: str, kind: str, title: str, text: str, url: str,
               date: int, build_id: str | None) -> dict:
    return {
        "id": event_id,
        "type": kind,
        "title": title,
        "text": text,
        "url": url,
        "time": iso(date),
        "build_id": build_id,
    }


def main() -> int:
    parser = argparse.ArgumentParser(description=__doc__)
    parser.add_argument("--state", type=Path, default=Path("dota-state.json"))
    parser.add_argument("--events", type=Path, default=Path("dota-events.json"))
    args = parser.parse_args()

    state = load_json(args.state, {})
    stored_events = load_json(args.events, {"events": []})
    events = stored_events.get("events", []) if isinstance(stored_events, dict) else stored_events

    errors: list[str] = []
    build_id, build_time = None, 0
    try:
        build_id, build_time = fetch_build()
    except Exception as exc:
        errors.append(f"build ID: {type(exc).__name__}: {exc}")

    news, news_errors = fetch_news()
    errors.extend(news_errors)

    if not build_id and not news:
        print("Ошибка: ни один источник не ответил. " + "; ".join(errors), file=sys.stderr)
        return 1

    previous_build = state.get("build_id")
    build_changed = bool(previous_build and build_id and build_id != previous_build)
    last_news_date = int(state.get("news_date") or 0)
    last_news_id = state.get("news_id") or ""
    fresh_news = [
        item for item in news
        if item["date"] > last_news_date
        or (item["date"] == last_news_date and news_key(item) != last_news_id)
    ]

    new_events: list[dict] = []
    if state.get("initialized"):
        existing_ids = {event.get("id") for event in events}
        for item in fresh_news[:3]:
            event = make_event(
                "news-" + news_key(item),
                "patch",
                item["title"],
                item["text"],
                item["url"],
                item["date"],
                build_id if build_changed else None,
            )
            if event["id"] not in existing_ids:
                new_events.append(event)
        if build_changed and not fresh_news:
            new_events.append(make_event(
                f"build-{build_id}-{build_time}",
                "build",
                "Обновлён клиент Dota 2",
                f"Новая сборка {build_id}. Патчноуты пока не опубликованы.",
                "https://www.dota2.com/patches",
                build_time or int(datetime.now(timezone.utc).timestamp()),
                build_id,
            ))

    if new_events:
        merged = new_events + [e for e in events if e.get("id") not in {n["id"] for n in new_events}]
        events = merged[:MAX_EVENTS]
        save_json(args.events, {"generated_at": iso(0), "events": events})
        print(f"Новых событий: {len(new_events)}")
        for event in new_events:
            print(f"  [{event['type']}] {event['title']}")

    new_state = {
        "initialized": True,
        "build_id": build_id or previous_build,
        "build_time": build_time or state.get("build_time", 0),
        "news_id": news_key(news[0]) if news else last_news_id,
        "news_date": news[0]["date"] if news else last_news_date,
        "news_title": news[0]["title"] if news else state.get("news_title", ""),
    }
    if new_state != state:
        save_json(args.state, new_state)
        if not state.get("initialized"):
            print("Первый запуск: запомнили текущее состояние, уведомлений нет.")
        else:
            print("Состояние обновлено.")

    if errors:
        print("Предупреждения: " + "; ".join(errors))
    return 0


if __name__ == "__main__":
    raise SystemExit(main())
