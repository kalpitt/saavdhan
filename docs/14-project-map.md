# Project map (where things live)

Reference map of the source tree. The rules that govern it live in [`AGENTS.md`](../AGENTS.md) §4.

```
app/src/main/java/com/saavdhan/app/
├─ domain/          PURE Kotlin, NO Android imports → unit-testable "brain"
│  ├─ model/        ScannedApp, Risk (levels + signals)
│  ├─ risk/         RiskEngine — deterministic, explainable scoring
│  ├─ allowlist/    KnownApps — trusted packages + impersonation denylist
│  ├─ protection/   ProtectionHealth — is anything stopping warnings from arriving?
│  ├─ trust/        TrustPolicy — rules for "I know this app"
│  └─ cleanup/      CleanupEngine + CleanupModels — Phase 2 reactive checklist
├─ data/scanner/    AppScanner — reads live device state via PackageManager etc.
├─ data/trust/      UserTrustStore — remembers "I know this app" on the phone
├─ system/          Android-facing services
│  ├─ deeplink/     SettingsDeepLinks — intent builders for every fix screen
│  ├─ overlay/      OverlayCoachService — floating step-by-step coach
│  └─ watchdog/     GuardService (always on) + jobs that alert on new or changed dangerous apps
├─ i18n/            LocaleManager — per-app Hindi/English
├─ ui/              Jetpack Compose screens (onboarding, scan, detail, cleanup, help, settings)
├─ SaavdhanApplication.kt  checks a new install at once while the app is alive
└─ MainActivity.kt  single Activity + Navigation Compose (routes)

app/src/test/...    unit tests (RiskEngineTest, CleanupEngineTest, KnownAppsTest, …)
app/src/main/res/   values/strings.xml (English) + values-hi/strings.xml (Hindi) — MIRRORED
docs/               stable reference: vision, architecture, ADRs, testing, glossary, roadmap
```
