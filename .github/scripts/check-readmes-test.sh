#!/usr/bin/env bash
# Tests of check-readmes.sh: each defect is introduced in a copy of a translation.
set -euo pipefail

check=$(cd "$(dirname "$0")" && pwd)/check-readmes.sh
work=$(mktemp -d)
trap 'rm -rf "$work"' EXIT
cd "$work"
failures=0

printf '%s\n' '# Title' '## Install' '```bash' '# a comment, not a heading' 'run --now' '```' \
  '### Detail' 'text' '## Usage' '```' 'stop' '```' > en.md
sed 's/Title/Título/; s/Install/Instalación/; s/text/texto/' en.md > es.md

# check NAME EXPECTED_STATUS SED_SCRIPT: applies the script to the translation.
check() {
  local status=0 out
  sed "$3" es.md > changed.md
  out=$(bash "$check" en.md changed.md 2>&1) || status=$?
  if [ "$status" = "$2" ]; then
    echo "ok   $1"
  else
    echo "FAIL $1 (status $status, expected $2)"
    echo "$out"
    failures=$((failures + 1))
  fi
}

check 'translated text is accepted'   0 ''
check 'different command'             1 's/run --now/run --later/'
check 'different comment in a block'  1 's/# a comment/# un comentario/'
check 'missing code block'            1 '/^## Usage/,$ { /^## Usage/!d }'
check 'missing section'               1 '/^### Detail/d'
check 'changed heading level'         1 's/^### Detail/## Detalle/'
check 'block moved to another section' 1 '/^## Usage/ { h; d }; $ { p; x }'
check 'extra section at the end'      1 '$ a ## Extra'
check 'unclosed code block'           1 '$ d'

[ "$failures" = 0 ] || { echo "$failures failed" >&2; exit 1; }
