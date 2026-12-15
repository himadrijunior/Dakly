# Security Policy

Dakly handles email credentials and private mail, so security reports are
taken seriously.

## Reporting a vulnerability

Please do **not** open a public issue for security problems. Instead,
contact the maintainer privately through GitHub
([@himadrijunior](https://github.com/himadrijunior)) with:

- A description of the issue and its impact
- Steps to reproduce
- The Dakly and Android versions affected

You will get an acknowledgement as soon as possible, and a fix or
mitigation will be prioritized over feature work.

## Scope

In scope: credential storage, device-key handling, TLS validation, HTML
mail rendering, attachment handling, and anything that could leak mail
content or account data.

Out of scope: vulnerabilities in a user's own Mailflare server deployment
or Cloudflare configuration — report those to the respective projects.
