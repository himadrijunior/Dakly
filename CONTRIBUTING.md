# Contributing to Dakly

Thanks for your interest in Dakly, the open-source Android client for
self-hosted Mailflare email servers, by Invokeil Tech.

## Ground rules

- Dakly talks to the user's own Mailflare server. Never hardcode a server
  URL, account, or credential — the server address is always user-typed.
- No fake, mock, demo, or sample data in the app. Real server data plus an
  offline cache, with honest empty states.
- Features the server does not support yet ship as real UI disabled with an
  "Upcoming" label — never fake functionality.
- The Dakly logo and loader are final artwork. Do not redraw, regenerate,
  or restyle them.
- No Firebase or Google Play Services dependency in the core app; the
  F-Droid build must stay fully free-software.

## Reporting bugs

Open an issue with the bug template. Include your Android version, Dakly
version, and whether your Mailflare server is behind Cloudflare. Never
paste passwords, device keys, or full email contents into an issue.

## Pull requests

Keep changes focused, describe what you tested, and make sure the debug
build compiles. By contributing you agree your work is licensed under
GPL-3.0, the same license as the project.
