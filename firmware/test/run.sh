#!/usr/bin/env bash
# Tests the sync logic on the PC. cJSON comes with a firmware build (managed_components).
set -euo pipefail
cd "$(dirname "$0")/.."
cjson=$(dirname "$(find managed_components/espressif__cjson -name cJSON.c -not -path '*/tests/*' | head -1)")
out=$(mktemp)
trap 'rm -f "$out"' EXIT
${CC:-cc} -std=gnu11 -Wall -Wextra -g -fsanitize=address,undefined -I main -I "$cjson" test/store_test.c main/store.c "$cjson/cJSON.c" -lm -o "$out"
"$out"
