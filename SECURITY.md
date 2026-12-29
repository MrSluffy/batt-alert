# Security policy

BattAlert pairs phones with a QR code and talks to them directly over your local network with mutually authenticated TLS. Problems in that path matter, so please report them privately.

## Reporting a vulnerability

Use GitHub's **private vulnerability reporting**: on this repository, open **Security → Report a vulnerability**. Please don't open a public issue.

Include what you found, how to reproduce it, and the BattAlert version and Android versions involved. You'll get a reply within 7 days, and a fix or plan once the issue is confirmed.

## In scope

- Pairing: QR codes, invitation tokens, key pinning
- The LAN protocol and TLS between paired phones
- Anything that lets an unpaired device read battery data, send alerts, or change settings
- Data stored on the phone

## Supported versions

Only the latest release receives security fixes.
