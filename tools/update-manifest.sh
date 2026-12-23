#!/bin/sh
# Rewrites a resort package's manifest.json after any of its files change.
# Usage: tools/update-manifest.sh verbier 2026-12-23.1
set -eu
cd "$(dirname "$0")/../resorts/$1"
{
  printf '{\n  "version": "%s",\n  "files": {\n' "$2"
  find . -type f ! -name 'manifest.json*' ! -name .DS_Store | sed 's|^\./||' | LC_ALL=C sort | while read -r file; do
    printf '%s    "%s": "%s"' "${separator-}" "$file" "$(shasum -a 256 "$file" | cut -d ' ' -f 1)"
    separator=',
'
  done
  printf '\n  }\n}\n'
} > manifest.json.new
mv manifest.json.new manifest.json
