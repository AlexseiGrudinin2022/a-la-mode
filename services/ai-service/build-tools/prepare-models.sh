#!/bin/sh
set -eu
cd "$(dirname "$0")/../models"

# Резервная загрузка из Git LFS с проверкой SHA-256 по models.lock.
mirror=https://media.githubusercontent.com/media/AlexseiGrudinin2022/a-la-mode/develop/services/ai-service/models

matches() {
    [ -f "$1" ] && printf '%s  %s\n' "$digest" "$1" | sha256sum --check --status
}

fetch() {
    curl --fail --silent --show-error --location --proto '=https' --connect-timeout 30 \
        --max-time 900 --retry 2 -o "$partial" "$1" && matches "$partial"
}

while read -r digest file source; do
    if matches "$file"; then
        printf 'Verified %s\n' "$file"
        continue
    fi
    printf 'Downloading %s\n' "$file"
    partial=$(mktemp "./$file.XXXXXX")
    trap 'rm -f "$partial"' EXIT
    if ! fetch "$source" && ! fetch "$mirror/$file"; then
        printf 'Cannot download or verify %s (SHA-256)\n' "$file" >&2
        exit 1
    fi
    chmod 644 "$partial"
    mv -f "$partial" "$file"
    trap - EXIT
done < models.lock
