#!/usr/bin/env python3
import json
import re
import sys
from http.server import BaseHTTPRequestHandler, ThreadingHTTPServer
from pathlib import Path
from urllib.error import HTTPError, URLError
from urllib.parse import parse_qs, quote, urlparse
from urllib.request import Request, urlopen

ROOT = Path(__file__).resolve().parent
INDEX = ROOT / "index.html"
UA = "steam-mmr-checker/1.0"


def fetch_json(url: str):
    req = Request(url, headers={"User-Agent": UA, "Accept": "application/json"})
    with urlopen(req, timeout=20) as r:
        return json.loads(r.read().decode("utf-8", "replace"))


def fetch_text(url: str):
    req = Request(url, headers={"User-Agent": UA})
    with urlopen(req, timeout=20) as r:
        return r.read().decode("utf-8", "replace")


def steamid64_to_account_id(steamid64: int):
    # SteamID64 for individual accounts: 76561197960265728 + account_id
    base = 76561197960265728
    if steamid64 < base:
        return None
    return steamid64 - base


def parse_input(raw: str):
    s = raw.strip()
    if not s:
        raise ValueError("Введите Steam логин, ID или ссылку на профиль.")

    # URL forms
    m = re.search(r"steamcommunity\.com/(?:profiles|id)/([^/?#]+)", s, re.I)
    if m:
        token = m.group(1).strip("/")
        if token.isdigit():
            aid = steamid64_to_account_id(int(token))
            if aid is None:
                raise ValueError("Некорректный SteamID64 в ссылке.")
            return {"account_id": aid, "steamid64": int(token), "source": "url"}
        return {"vanity": token, "source": "url"}

    # SteamID64
    if s.isdigit() and len(s) >= 17:
        aid = steamid64_to_account_id(int(s))
        if aid is None:
            raise ValueError("Некорректный SteamID64.")
        return {"account_id": aid, "steamid64": int(s), "source": "steamid64"}

    # Steam32 / account id
    if s.isdigit():
        aid = int(s)
        if aid <= 0:
            raise ValueError("Некорректный account ID.")
        return {"account_id": aid, "steamid64": 76561197960265728 + aid, "source": "account_id"}

    # [U:1:XXXX]
    m = re.match(r"^\[U:1:(\d+)\]$", s, re.I)
    if m:
        aid = int(m.group(1))
        return {"account_id": aid, "steamid64": 76561197960265728 + aid, "source": "steamid3"}

    # vanity / login
    if re.match(r"^[A-Za-z0-9_\-\.]+$", s):
        return {"vanity": s, "source": "vanity"}

    raise ValueError("Не удалось распознать ввод. Укажите ссылку, SteamID64, [U:1:ID] или логин.")


def resolve_vanity(vanity: str):
    # Public XML profile endpoint does not require Steam Web API key.
    url = f"https://steamcommunity.com/id/{quote(vanity)}?xml=1"
    text = fetch_text(url)
    m = re.search(r"<steamID64>(\d+)</steamID64>", text)
    if not m:
        # Could be custom name not found or profile unavailable
        raise ValueError(f"Не удалось найти Steam-профиль по логину '{vanity}'.")
    steamid64 = int(m.group(1))
    aid = steamid64_to_account_id(steamid64)
    if aid is None:
        raise ValueError("Найденный SteamID64 некорректен.")
    name_m = re.search(r"<steamID><!\[CDATA\[(.*?)\]\]></steamID>", text, re.S)
    persona = name_m.group(1).strip() if name_m else vanity
    return {"account_id": aid, "steamid64": steamid64, "persona": persona}


RANKS = {
    0: "Uncalibrated / Hidden",
    1: "Herald",
    2: "Guardian",
    3: "Crusader",
    4: "Archon",
    5: "Legend",
    6: "Ancient",
    7: "Divine",
    8: "Immortal",
}


def rank_label(rank_tier):
    if not isinstance(rank_tier, int) or rank_tier <= 0:
        return RANKS[0]
    tier = rank_tier // 10
    star = rank_tier % 10
    name = RANKS.get(tier)
    if not name:
        return str(rank_tier)
    if tier == 8:
        return "Immortal"
    if 1 <= star <= 5:
        return f"{name} {star}"
    return name


def get_player(account_id: int):
    data = fetch_json(f"https://api.opendota.com/api/players/{account_id}")
    profile = data.get("profile") or {}
    wl = {}
    try:
        wl = fetch_json(f"https://api.opendota.com/api/players/{account_id}/wl") or {}
    except Exception:
        wl = {}

    rank_tier = data.get("rank_tier")
    leaderboard = data.get("leaderboard_rank")
    computed = data.get("computed_mmr")
    computed_turbo = data.get("computed_mmr_turbo")
    result = {
        "account_id": account_id,
        "steamid64": str(76561197960265728 + account_id),
        "personaname": profile.get("personaname"),
        "avatarfull": profile.get("avatarfull"),
        "profileurl": profile.get("profileurl"),
        "loccountrycode": profile.get("loccountrycode"),
        "rank_tier": rank_tier,
        "rank_label": rank_label(rank_tier),
        "leaderboard_rank": leaderboard,
        "computed_mmr": computed,
        "computed_mmr_turbo": computed_turbo,
        "wins": wl.get("win"),
        "losses": wl.get("lose"),
        "profile_plus": profile.get("plus"),
    }
    # Best-effort mmr estimate field used by older clients; not always present.
    mmr_est = data.get("mmr_estimate")
    if isinstance(mmr_est, dict):
        result["mmr_estimate"] = mmr_est.get("estimate")
    elif isinstance(mmr_est, (int, float)):
        result["mmr_estimate"] = mmr_est
    else:
        result["mmr_estimate"] = None
    return result


class Handler(BaseHTTPRequestHandler):
    def _send(self, code, body, content_type="application/json; charset=utf-8"):
        data = body if isinstance(body, (bytes, bytearray)) else body.encode("utf-8")
        self.send_response(code)
        self.send_header("Content-Type", content_type)
        self.send_header("Content-Length", str(len(data)))
        self.send_header("Cache-Control", "no-store")
        self.end_headers()
        self.wfile.write(data)

    def do_GET(self):
        parsed = urlparse(self.path)
        if parsed.path in ("/", "/index.html"):
            html = INDEX.read_bytes()
            return self._send(200, html, "text/html; charset=utf-8")
        if parsed.path == "/api/lookup":
            qs = parse_qs(parsed.query)
            raw = (qs.get("q") or [""])[0]
            try:
                ident = parse_input(raw)
                if "vanity" in ident:
                    resolved = resolve_vanity(ident["vanity"])
                    ident.update(resolved)
                player = get_player(int(ident["account_id"]))
                player["input"] = raw
                player["resolved_from"] = ident.get("source")
                if ident.get("persona") and not player.get("personaname"):
                    player["personaname"] = ident["persona"]
                return self._send(200, json.dumps({"ok": True, "player": player}, ensure_ascii=False))
            except ValueError as e:
                return self._send(400, json.dumps({"ok": False, "error": str(e)}, ensure_ascii=False))
            except HTTPError as e:
                msg = f"Внешний API вернул ошибку {e.code}."
                return self._send(502, json.dumps({"ok": False, "error": msg}, ensure_ascii=False))
            except URLError as e:
                return self._send(502, json.dumps({"ok": False, "error": f"Ошибка сети: {e.reason}"}, ensure_ascii=False))
            except Exception as e:
                return self._send(500, json.dumps({"ok": False, "error": f"Внутренняя ошибка: {e}"}, ensure_ascii=False))
        return self._send(404, json.dumps({"ok": False, "error": "Not found"}, ensure_ascii=False))

    def log_message(self, fmt, *args):
        sys.stderr.write(f"[steam-mmr] {self.address_string()} - {fmt % args}\n")


def main():
    port = int(sys.argv[1]) if len(sys.argv) > 1 else 8765
    server = ThreadingHTTPServer(("127.0.0.1", port), Handler)
    print(f"Steam MMR app: http://127.0.0.1:{port}")
    try:
        server.serve_forever()
    except KeyboardInterrupt:
        pass
    finally:
        server.server_close()


if __name__ == "__main__":
    main()
