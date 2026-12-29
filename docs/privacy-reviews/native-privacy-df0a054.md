# Native privacy notice review — df0a054

This non-public review records the exact privacy notice designated as the
authority for the public privacy page for app version 1.0.4 (24). It does not
alter station policy.

## Exact source

- **Commit:** `df0a0540577209972eeae1933d31de36077a2414` on `codex/site-privacy-1.0.4`.
- **File:** `PRIVACY.md`.
- **SHA-256 of exact Git file bytes:** `b92f6165e4608696430179df43ddfba2dce76e87312122ea53bc1b15fc8006bd`.
- **Verification command:** `git show df0a0540577209972eeae1933d31de36077a2414:PRIVACY.md | sha256sum`.
- **App text it carries:** `PRIVACY.md` at app commit `50c40bd` (pull request
  James-Jennison/24Seven.FM-Player#166, "Last updated: December 29, 2026"),
  plus the site-only "Closed-test tester-interest form" section and the
  site-only contact wording.

## Reviewed boundaries

1. Changes against the October 13, 2026 publication (`native-privacy-24bf777.md`):
   the app reads the public station feed list from the 24seven.fm network site,
   with no station session or account data sent; it can read a recipient's public
   profile card to start a private message; and the text for the optional
   Chat-mention monitor, the wake lock and the new run-at-startup permission
   describes 1.0.4. The "Last updated" date moves to December 29, 2026.
2. Authority: the owner's approval on December 29, 2026 to publish this text.
3. Station-side statements, retention periods, PayPal as the only other provider
   and the morg@24seven.fm request path are unchanged, so the owner attestation
   of September 27, 2026 continues to cover the retention claims.
4. The public-contact rules are unchanged: no mailto links and no Player mailbox.
5. The notice is published before 1.0.4 is available on Google Play, so the
   behavior new in 1.0.4 does not yet apply to installed 1.0.3 copies.

The digest is validated against the exact pinned Git object by
`scripts/validate-website-facts-contract.py`.
