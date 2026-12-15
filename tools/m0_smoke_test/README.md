# tools/m0_smoke_test — no-credentials server probe

`m0_smoke_test.py` checks that a self-hosted Mailflare server is reachable and
ready for the Dakly app — **without any credentials**. It performs exactly the
app's first contact sequence:

1. `GET /.well-known/jmap` — must answer `200` with JSON containing `apiUrl`
2. Detects **Cloudflare bot-challenge interception** (`403` + `cf-mitigated:
   challenge` / "Just a moment…") and prints the exact WAF skip rule to add
3. Probes `GET /api/auth/device` for presence (no credentials are ever sent)

## Usage

```bash
python3 m0_smoke_test.py https://mail.yourdomain.com
```

Exit code `0` = the server is ready for sign-in in the app.
Exit code `1` = a problem was found; the tool prints the fix.

## The in-app equivalent

Settings → Sync and storage → **Connection test** runs the same checks (plus a
real authenticated delta-sync round) and shows a copyable PASS/FAIL report.
