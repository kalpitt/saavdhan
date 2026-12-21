#!/usr/bin/env bash
set -euo pipefail

# Drift detection: fail the build on doc inconsistencies that a script can verify mechanically.
# Runs in CI (see .github/workflows/ci.yml) and is safe to run locally from the repo root.
#
# Lives in scripts/ (NOT context/) on purpose: context/ is stripped from the public mirror, so a
# CI step that references it would break on the public repo. This script ships publicly and runs
# there too. It only inspects published files, never private context/ paths.

REPO_ROOT="$(git rev-parse --show-toplevel)"
cd "$REPO_ROOT"
FAILED=0

echo "Drift check: verifying doc consistency..."

# --- Gate 1: no machine-local absolute paths in PUBLISHED files -----------------------------
# Published = every tracked file except context/ (which is private and removed from the mirror,
# and is allowed to hold machine-specific paths such as the publish script's source dir).
# A /Users/... path in a published file is both an information leak and a dead link.
echo "  [1/5] Machine-local paths in published files..."
# Build the needles dynamically and exclude this script, so the checker never matches its own
# pattern/messages or scans itself. Two needles: macOS home dirs AND Linux home dirs — a
# 2026-07-12 audit found a Linux home-dir path (from a cloud container) that the /Users/-only
# needle missed.
NEEDLE_MAC="$(printf '/%s/' Users)"
NEEDLE_LINUX="$(printf '/%s/' home)"
PUBLISHED_HITS="$(git ls-files | grep -v '^context/' | grep -v '^scripts/drift_check.sh$' \
  | xargs grep -lE "${NEEDLE_MAC}|${NEEDLE_LINUX}" 2>/dev/null || true)"
if [ -n "$PUBLISHED_HITS" ]; then
  echo "  FAIL: machine-local path (/Users/... or /home/...) found in published file(s):"
  echo "$PUBLISHED_HITS" | sed 's/^/        /'
  echo "        Move machine-specific references into context/ (private) or remove them."
  FAILED=1
else
  echo "  OK: no machine-local paths in published files."
fi

# --- Gate 2: English and Hindi string keys must match ---------------------------------------
echo "  [2/5] String-key mirroring (English vs Hindi)..."
EN="app/src/main/res/values/strings.xml"
HI="app/src/main/res/values-hi/strings.xml"
KEYS_EN="$(grep -o 'name="[^"]*"' "$EN" | sort)"
KEYS_HI="$(grep -o 'name="[^"]*"' "$HI" | sort)"
if [ "$KEYS_EN" != "$KEYS_HI" ]; then
  echo "  FAIL: string keys differ between $EN and $HI:"
  diff <(echo "$KEYS_EN") <(echo "$KEYS_HI") | sed 's/^/        /' || true
  FAILED=1
else
  echo "  OK: English and Hindi string keys match."
fi

# --- Gate 3: offline guarantee in the merged manifest (soft, only if a build exists) --------
# The authoritative hard check is the dedicated CI step that runs after assembleRelease. Here we
# only run it opportunistically when build output is already present, so local runs stay useful.
echo "  [3/5] Offline guarantee (merged manifest, if built)..."
shopt -s nullglob
MANIFEST_DIRS=(app/build/intermediates/merged_manifest*/)
if [ ${#MANIFEST_DIRS[@]} -eq 0 ]; then
  echo "  SKIP: no merged manifest yet (run a build); the dedicated CI step enforces this."
elif grep -rq "android.permission.INTERNET" "${MANIFEST_DIRS[@]}"; then
  echo "  FAIL: INTERNET permission present in the merged manifest — the offline rule is broken."
  FAILED=1
else
  echo "  OK: no INTERNET permission in the merged manifest."
fi

# --- Gate 4: no secrets in tracked files ------------------------------------------------------
# Moved here from the Claude-only guard hook, so it covers every tool and CI. Prints file names
# only, never the match. This script is skipped because it holds the patterns themselves.
echo "  [4/5] Secrets in tracked files..."
SECRET_RE='AIza[0-9A-Za-z_-]{35}|(^|[^A-Za-z0-9_-])sk-[A-Za-z0-9_-]{32,}|gh[pousr]_[A-Za-z0-9]{36}|github_pat_[A-Za-z0-9_]{22,}|AKIA[0-9A-Z]{16}|-----BEGIN (RSA |EC |OPENSSH )?PRIVATE KEY-----'
# A signing password with a real value. The example file's CHANGE_ME and the build file's
# lookups (keystoreProps..., betaPassword) are not values.
SIGNING_RE='(store|key)Password[[:space:]]*=[[:space:]]*"?[^[:space:]"]'
SECRET_HITS="$(git grep -lIE -e "$SECRET_RE" -- ':!scripts/drift_check.sh' || true)"
SIGNING_HITS="$(git grep -nIiE -e "$SIGNING_RE" -- ':!scripts/drift_check.sh' ':!*guard.py' \
  | grep -vE '=[[:space:]]*(CHANGE_ME|keystoreProps\.getProperty\(|betaPassword)' | cut -d: -f1 | sort -u || true)"
if [ -n "$SECRET_HITS$SIGNING_HITS" ]; then
  echo "  FAIL: something shaped like a secret is in:"
  printf '%s\n' "$SECRET_HITS" "$SIGNING_HITS" | sed '/^$/d; s/^/        /'
  echo "        Keep signing details in keystore.properties, which git ignores."
  FAILED=1
else
  echo "  OK: no secrets in tracked files."
fi

# --- Gate 5: no source file asks for INTERNET -------------------------------------------------
# Works without a build. The manifest's tools:node="remove" line is the protection itself.
echo "  [5/5] Offline guarantee (source files)..."
NET_HITS="$(git grep -nE 'android\.permission\.INTERNET' -- '*.kt' '*.kts' '*.xml' '*.java' \
  | grep -v 'tools:node="remove"' || true)"
if [ -n "$NET_HITS" ]; then
  echo "  FAIL: INTERNET permission requested in source:"
  echo "$NET_HITS" | sed 's/^/        /'
  FAILED=1
else
  echo "  OK: no source file asks for INTERNET."
fi

if [ $FAILED -eq 0 ]; then
  echo "Drift check passed."
  exit 0
else
  echo "Drift check failed — fix the issues above."
  exit 1
fi
