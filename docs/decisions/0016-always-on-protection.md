# ADR-0016 — Always-on protection with a permanent notification

**Status:** Accepted · **Date:** 2026-12-22 · Chosen by Kalpit. Replaces "no foreground service" in
[ADR-0007](0007-scan-model.md).

## Context
Android only tells a *running* app that something was installed. The 15-minute check could leave a
scam app unnoticed for the very minutes in which the scammer is on the phone with the victim.
Android lets an app keep running only if it shows a permanent notification.

## Decision
- `GuardService`, a foreground service of type `specialUse`, keeps our process alive. It does no
  scanning itself. The install receiver in `SaavdhanApplication` starts a check at once.
- It starts when the user finishes the welcome page, which explains the notification. It comes back
  after a reboot or an update (`GuardRestartReceiver`), and on every app open.
- Its notification is silent and has its own category. Hiding it does not hide threat alerts.
- The 15-minute check and `SettingsTriggerJob` stay, for phones that stop the service anyway.

## Consequences
- ✅ New installs are checked right away, in the middle of the scam call.
- ⚠️ A permanent notification. The user can hide it in Android's settings.
- ⚠️ Three new install-time permissions: `FOREGROUND_SERVICE`, `FOREGROUND_SERVICE_SPECIAL_USE`,
  `RECEIVE_BOOT_COMPLETED`. None shows a prompt, and none touches the network.
- ⚠️ Google Play asks for a declaration and a short video for this service type, and could refuse it
  ([Play Store prep](../11-play-store-prep.md)).
- ⚠️ Some phone makers still end such services. Only real phones can show how often.
