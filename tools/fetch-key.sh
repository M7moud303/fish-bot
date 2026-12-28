#!/usr/bin/env bash
# Point a build at the signing key without putting the key in this repository.
#
# The key lives in a private repository, M7moud303/fish-bot-keys, because the app repository was public on
# 28 December 2026 and a key that has been readable is not a key. It was committed here for a few hours that
# day; it is not here now and never will be again.
#
# Usage:
#   tools/fetch-key.sh                 # fetch/update the key and print the exports
#   eval "$(tools/fetch-key.sh)"       # ... or set them in this shell
#   tools/fetch-key.sh -- ./gradlew assembleDebug   # or run a command with them set
#
# The token: $FISHBOT_KEYS_TOKEN, else the file ~/.vault/github-token-fish-bot-push-*/password, which is where
# this machine keeps the one it already uses to push. Nothing here writes the key into the tree: it is cloned
# to ~/.fishbot-keys, outside the repository, and the build is pointed at it.
set -euo pipefail

REPO="https://github.com/M7moud303/fish-bot-keys.git"
DIR="${FISHBOT_KEYS_DIR:-$HOME/.fishbot-keys}"

token="${FISHBOT_KEYS_TOKEN:-}"
if [ -z "$token" ]; then
  for f in "$HOME"/.vault/github-token-fish-bot-push-*/password; do
    [ -f "$f" ] && token=$(cat "$f") && break
  done
fi
if [ -z "$token" ]; then
  echo "fetch-key: no token. Set FISHBOT_KEYS_TOKEN to a token that can read $REPO." >&2
  exit 1
fi

if [ -d "$DIR/.git" ]; then
  git -C "$DIR" -c http.extraheader="AUTHORIZATION: basic $(printf 'x-access-token:%s' "$token" | base64 -w0)" \
    pull -q --ff-only "$REPO" main
else
  git -c http.extraheader="AUTHORIZATION: basic $(printf 'x-access-token:%s' "$token" | base64 -w0)" \
    clone -q --depth 1 "$REPO" "$DIR"
fi

props="$DIR/keystore.properties"
[ -f "$props" ] || { echo "fetch-key: $props is missing" >&2; exit 1; }

export FISHBOT_KEYSTORE="$DIR/$(sed -n 's/^storeFile=//p' "$props")"
export FISHBOT_STORE_PASSWORD="$(sed -n 's/^storePassword=//p' "$props")"
export FISHBOT_KEY_ALIAS="$(sed -n 's/^keyAlias=//p' "$props")"
export FISHBOT_KEY_PASSWORD="$(sed -n 's/^keyPassword=//p' "$props")"

if [ "${1:-}" = "--" ]; then
  shift
  exec "$@"
fi

printf 'export FISHBOT_KEYSTORE=%q\n' "$FISHBOT_KEYSTORE"
printf 'export FISHBOT_STORE_PASSWORD=%q\n' "$FISHBOT_STORE_PASSWORD"
printf 'export FISHBOT_KEY_ALIAS=%q\n' "$FISHBOT_KEY_ALIAS"
printf 'export FISHBOT_KEY_PASSWORD=%q\n' "$FISHBOT_KEY_PASSWORD"
