# ADR-0015 — "I know this app" is allowed for mild findings only

**Status:** Accepted · **Date:** 2026-12-22

## Context
A family member with a sideloaded but harmless app saw the same "Worth checking" warning on every
scan. Warnings that never go away teach people to ignore warnings. But a scammer on the phone could
tell a victim to press any "ignore" button we add.

## Decision
The user can mark an app as known, under tight limits (`domain/trust/TrustPolicy.kt`):
- only at the "Worth checking" (SUSPICIOUS) level, never for HIGH or CRITICAL;
- trust ends by itself if the app gains a new warning sign, becomes dangerous, or its signing key changes;
- known apps stay visible in a closed section on Home, and the choice can be undone;
- the list is stored only on the phone.

## Consequences
- ✅ A false alarm can be settled once, so the warnings that remain mean something.
- ✅ Nothing a scammer says can silence a dangerous app through this button.
- ⚠️ A mild app that stays mild can be hidden by mistake. It would alert again as soon as it gained power.
