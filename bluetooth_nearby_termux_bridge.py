#!/usr/bin/env python3
"""
Bluetooth Nearby Bridge V1 — Termux / desktop client
Talks to Android Companion at http://127.0.0.1:8765
"""
from __future__ import annotations

import argparse
import json
import time
import urllib.error
import urllib.request

BASE = "http://127.0.0.1:8765"


def api(path: str) -> dict:
    url = BASE + path
    try:
        req = urllib.request.Request(url, headers={"User-Agent": "NearbyBridge-Termux/1.0"})
        with urllib.request.urlopen(req, timeout=60) as r:
            return json.loads(r.read().decode("utf-8"))
    except urllib.error.HTTPError as e:
        body = e.read().decode("utf-8", errors="replace")
        try:
            return json.loads(body)
        except Exception:
            return {"status": "error", "http": e.code, "message": body}
    except Exception as e:
        return {"status": "error", "message": str(e)}


def pp(data: dict) -> None:
    print(json.dumps(data, indent=2, ensure_ascii=False))


def main() -> None:
    p = argparse.ArgumentParser(description="Bluetooth Nearby Bridge client")
    p.add_argument("command", nargs="?", default="dashboard",
                   choices=["status", "scan", "devices", "paired", "settings", "dashboard"])
    p.add_argument("--seconds", type=int, default=10, help="scan duration")
    args = p.parse_args()

    if args.command == "status":
        pp(api("/status"))
    elif args.command == "scan":
        pp(api(f"/scan?seconds={args.seconds}"))
        print(f"Waiting {args.seconds}s…")
        time.sleep(args.seconds)
        pp(api("/devices"))
    elif args.command == "devices":
        pp(api("/devices"))
    elif args.command == "paired":
        pp(api("/paired"))
    elif args.command == "settings":
        pp(api("/open-settings"))
    else:
        print("=== status ===")
        pp(api("/status"))
        print("=== scan ===")
        pp(api(f"/scan?seconds={args.seconds}"))
        time.sleep(args.seconds + 1)
        print("=== devices ===")
        pp(api("/devices"))
        print("=== paired ===")
        pp(api("/paired"))


if __name__ == "__main__":
    main()
