#!/usr/bin/env bash
# Creates the key that signs Oyster's GitHub releases and prints the four repository
# secrets the release workflow needs (GitHub > Settings > Secrets and variables > Actions).
#
# Run it once. Keep the folder it creates somewhere safe and backed up: Android only
# installs an update signed with the same key, so losing it means users must uninstall
# (and lose their Linux systems) to move to a new one. Never commit it.
#
# usage: tools/make-release-key.sh [folder]   (default: ~/oyster-release-key)
set -euo pipefail

dir="${1:-$HOME/oyster-release-key}"
keystore="$dir/oyster-release.jks"
alias=oyster

command -v keytool >/dev/null || { echo "keytool not found: install a JDK" >&2; exit 1; }
[ ! -e "$keystore" ] || { echo "$keystore already exists; not overwriting it" >&2; exit 1; }

mkdir -p "$dir"
chmod 700 "$dir"
password="$(od -An -N24 -tx1 /dev/urandom | tr -d ' \n')" # 48 hex digits

# PKCS12 keystores use one password for the store and the key.
keytool -genkeypair -v \
    -keystore "$keystore" -storetype PKCS12 \
    -storepass "$password" -keypass "$password" \
    -alias "$alias" -keyalg RSA -keysize 4096 -validity 10000 \
    -dname "CN=Oyster" >/dev/null 2>&1
chmod 600 "$keystore"

secrets="$dir/github-secrets.txt"
{
    echo "Add these four repository secrets on GitHub (name = value):"
    echo
    echo "OYSTER_KEYSTORE_BASE64 = $(base64 < "$keystore" | tr -d '\n')"
    echo
    echo "OYSTER_KEYSTORE_PASSWORD = $password"
    echo "OYSTER_KEY_ALIAS = $alias"
    echo "OYSTER_KEY_PASSWORD = $password"
} > "$secrets"
chmod 600 "$secrets"

echo "Created $keystore"
echo "The secrets to add on GitHub are in $secrets"
echo "Back up $dir somewhere safe, then you can delete github-secrets.txt."
