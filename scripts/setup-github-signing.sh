#!/usr/bin/env bash
# One-time local setup script for ZENQ STORE persistent GitHub Release signing.
#
# - NEVER commits a keystore or password to Git.
# - NEVER prints passwords to the terminal.
# - If you already have a production keystore, pass its path as $1.
# - Otherwise (Case C migration only), generates a new PKCS12 keystore OUTSIDE this repo
#   with alias 'upload' and uploads the encrypted secrets via GitHub CLI (`gh`).
# - Also pins the public certificate fingerprint in repo variable EXPECTED_SIGNING_CERT_SHA256
#   so GitHub Actions blocks any future release signed with a different key.

set -euo pipefail
umask 077

REPO="${ZENQ_GITHUB_REPO:-anishdasgaria2711-ui/ZENQ-STORE-}"
ALIAS="upload"
KEYSTORE_PATH="${1:-$HOME/.zenq-store-signing/zenq-upload-key.jks}"

command -v keytool >/dev/null 2>&1 || { echo "Error: keytool (JDK) is required."; exit 1; }
command -v base64 >/dev/null 2>&1 || { echo "Error: base64 is required."; exit 1; }

case "$KEYSTORE_PATH" in
  "$(pwd)"*)
    echo "Refusing to store private keystore inside the Git repository directory."
    echo "Choose a path outside the repo (default: $HOME/.zenq-store-signing/zenq-upload-key.jks)."
    exit 1
    ;;
esac

mkdir -p "$(dirname "$KEYSTORE_PATH")"

if [ ! -f "$KEYSTORE_PATH" ]; then
  echo "No existing keystore found at: $KEYSTORE_PATH"
  echo "This will perform a ONE-TIME migration to a NEW production signing identity."
  echo "Existing installs signed with a different key must be uninstalled once before installing."
  read -r -p "Generate a new production keystore at $KEYSTORE_PATH? [y/N]: " CONFIRM
  if [[ ! "$CONFIRM" =~ ^[Yy]$ ]]; then
    echo "Aborted. No keystore created."
    exit 0
  fi

  read -r -s -p "Enter new STORE_PASSWORD (min 8 chars): " STORE_PASSWORD
  echo
  read -r -s -p "Confirm STORE_PASSWORD: " STORE_PASSWORD_CONFIRM
  echo
  if [ "$STORE_PASSWORD" != "$STORE_PASSWORD_CONFIRM" ] || [ "${#STORE_PASSWORD}" -lt 8 ]; then
    echo "Error: Passwords did not match or were shorter than 8 characters."
    exit 1
  fi

  read -r -s -p "Enter new KEY_PASSWORD (press Enter to match STORE_PASSWORD): " KEY_PASSWORD
  echo
  if [ -z "$KEY_PASSWORD" ]; then
    KEY_PASSWORD="$STORE_PASSWORD"
  fi

  keytool -genkeypair \
    -v \
    -keystore "$KEYSTORE_PATH" \
    -storetype PKCS12 \
    -alias "$ALIAS" \
    -keyalg RSA \
    -keysize 4096 \
    -validity 10000 \
    -storepass "$STORE_PASSWORD" \
    -keypass "$KEY_PASSWORD" \
    -dname "CN=ZENQ STORE, O=ZENQ, C=IN" >/dev/null 2>&1

  echo "Created new persistent production keystore at: $KEYSTORE_PATH"
  echo "Back up this file and its passwords in a password manager (e.g. Bitwarden/1Password)."
else
  echo "Using existing keystore: $KEYSTORE_PATH"
  read -r -s -p "Enter STORE_PASSWORD: " STORE_PASSWORD
  echo
  read -r -s -p "Enter KEY_PASSWORD (press Enter if same as STORE_PASSWORD): " KEY_PASSWORD
  echo
  if [ -z "$KEY_PASSWORD" ]; then
    KEY_PASSWORD="$STORE_PASSWORD"
  fi
fi

# Validate keystore integrity, 'upload' alias, and private key unlock without printing secrets.
keytool -list -keystore "$KEYSTORE_PATH" -storepass "$STORE_PASSWORD" -alias "$ALIAS" >/dev/null 2>&1 || {
  echo "Error: Could not open keystore or find alias '$ALIAS' with provided STORE_PASSWORD."
  exit 1
}

CSR_TMP="$(mktemp)"
trap 'rm -f "$CSR_TMP"' EXIT
keytool -certreq -keystore "$KEYSTORE_PATH" -storepass "$STORE_PASSWORD" -alias "$ALIAS" -keypass "$KEY_PASSWORD" -file "$CSR_TMP" >/dev/null 2>&1 || {
  echo "Error: KEY_PASSWORD could not unlock private key alias '$ALIAS'."
  exit 1
}

KEYTOOL_OUT=$(keytool -list -v -keystore "$KEYSTORE_PATH" -storepass "$STORE_PASSWORD" -alias "$ALIAS")
CERT_SHA256=$(grep -m1 'SHA256:' <<< "$KEYTOOL_OUT" | awk '{print tolower($2)}' | tr -d ':')

echo "Verified keystore integrity and alias '$ALIAS'."
echo "Public certificate SHA-256 fingerprint: $CERT_SHA256"

B64_CONTENT=$(base64 "$KEYSTORE_PATH" | tr -d '\n\r')

if command -v gh >/dev/null 2>&1 && gh auth status >/dev/null 2>&1; then
  printf '%s' "$B64_CONTENT" | gh secret set RELEASE_KEYSTORE_BASE64 --repo "$REPO"
  printf '%s' "$STORE_PASSWORD" | gh secret set STORE_PASSWORD --repo "$REPO"
  printf '%s' "$KEY_PASSWORD" | gh secret set KEY_PASSWORD --repo "$REPO"
  gh variable set EXPECTED_SIGNING_CERT_SHA256 --body "$CERT_SHA256" --repo "$REPO"
  echo "Successfully configured GitHub Actions secrets and EXPECTED_SIGNING_CERT_SHA256 on $REPO."
  echo "You can now push to main (or trigger Actions -> Android CI & Release Build -> Run workflow)."
else
  echo
  echo "GitHub CLI (gh) is not installed or not authenticated."
  echo "Add these 3 secrets manually under https://github.com/$REPO/settings/secrets/actions:"
  echo "  - RELEASE_KEYSTORE_BASE64  (single-line Base64 output of $KEYSTORE_PATH)"
  echo "  - STORE_PASSWORD"
  echo "  - KEY_PASSWORD"
  echo "And optionally add this repository variable under Settings -> Secrets and variables -> Actions -> Variables:"
  echo "  - EXPECTED_SIGNING_CERT_SHA256 = $CERT_SHA256"
fi
