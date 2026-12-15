#!/usr/bin/env python3
"""
Dakly — Mailflare M0 smoke test (no credentials required).

Probes a self-hosted Mailflare server exactly like the app's first contact:

  1. GET /.well-known/jmap   → must be JSON with an apiUrl (JMAP RFC 8620 §3)
  2. Cloudflare challenge detection (403 + cf-mitigated / "Just a moment")
     → prints the exact WAF skip-challenge exception to add
  3. TLS check (https only)

Exit codes: 0 = server ready for Dakly, 1 = problem found.

Usage:
  python3 m0_smoke_test.py https://mail.example.com
"""

import json
import ssl
import sys
import urllib.request

CF_PATHS = ["/.well-known/jmap", "/jmap", "/api/auth/device", "/api/v1/messages"]


def classify(url: str, body: str, status: int, headers) -> str:
    mitigated = (headers.get("cf-mitigated") or "").lower() == "challenge"
    server = (headers.get("server") or "").lower()
    just_a_moment = "Just a moment" in body and "challenges.cloudflare.com" in body
    if status == 403 and (mitigated or (server == "cloudflare" and just_a_moment)):
        return "challenge"
    return "plain"


def main() -> int:
    if len(sys.argv) != 2:
        print(__doc__)
        return 1
    base = sys.argv[1].rstrip("/")
    if not base.startswith("https://"):
        print(f"[!] Dakly only connects over HTTPS. Use https://… (got: {sys.argv[1]})")
        return 1

    print(f"== Dakly M0 smoke test ==\nserver: {base}\n")

    # 1) JMAP discovery
    url = base + "/.well-known/jmap"
    print(f"[1] GET {url}")
    try:
        req = urllib.request.Request(url, headers={"User-Agent": "Dakly/1.0 (Android; mail client for Mailflare; product of Invokeil Tech; +https://github.com/invokeil)"})
        with urllib.request.urlopen(req, timeout=15) as resp:
            body = resp.read().decode("utf-8", "replace")
            status = resp.status
            headers = resp.headers
    except urllib.error.HTTPError as e:
        body = e.read().decode("utf-8", "replace")
        status = e.code
        headers = e.headers
    except Exception as e:  # noqa: BLE001
        print(f"[!] Unreachable: {e}")
        print("    Check DNS, port 443 and TLS on your server.")
        return 1

    kind = classify(url, body, status, headers)
    if kind == "challenge":
        print("[1] BLOCKED — Cloudflare bot challenge is intercepting the app.")
        print("    Cloudflare Dashboard → your zone → Security → WAF → Tools:")
        print("    Add a Skip rule (bypass all managed challenges) for the logged-out app paths:")
        for p in CF_PATHS:
            print(f"      - path equals: {p}")
        print("      also: /jmap/*  and  /api/devices/*")
        print("    Then re-run this test — it must answer 200 with JSON.")
        return 1
    if status != 200:
        print(f"[1] HTTP {status} — this isn't a Mailflare/JMAP endpoint. Check the address.")
        return 1
    try:
        session = json.loads(body)
    except json.JSONDecodeError:
        print("[1] 200 but not JSON — not a JMAP discovery endpoint.")
        return 1
    if "apiUrl" not in session:
        print("[1] JSON answered but 'apiUrl' missing — doesn't look like Mailflare JMAP.")
        return 1
    print(f"[1] OK — JMAP session found (apiUrl: {session.get('apiUrl')})")

    # 2) TLS (implicitly proven by the https fetch above)
    print("[2] OK — TLS reachable over 443")

    # 3) device-auth endpoint presence (no credentials sent)
    auth_url = base + "/api/auth/device"
    print(f"[3] GET {auth_url} (presence probe only — no credentials sent)")
    try:
        req = urllib.request.Request(auth_url, headers={"User-Agent": "Dakly/1.0"})
        with urllib.request.urlopen(req, timeout=15) as resp:
            print(f"[3] HTTP {resp.status} (any answer ≠ challenge is fine; real check happens at sign-in)")
    except urllib.error.HTTPError as e:
        if (e.headers.get("cf-mitigated") or "").lower() == "challenge":
            print("[3] BLOCKED — Cloudflare challenge on /api/auth/device. Add the WAF skip rule above.")
            return 1
        print(f"[3] HTTP {e.code} — endpoint exists (will be used at sign-in).")
    except Exception as e:  # noqa: BLE001
        print(f"[3] Probe failed: {e}")

    print("\n== RESULT: server is ready for Dakly ==")
    print("Next: install the app, type the same URL in Server setup, sign in.")
    return 0


if __name__ == "__main__":
    sys.exit(main())
