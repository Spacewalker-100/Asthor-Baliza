#!/usr/bin/env bash
# Fails if two translations of the README differ in structure: heading levels and
# order, or code blocks, which must be identical and in the same section.
# Heading text is translated, so it is not compared.
# Usage: check-readmes.sh README.md README.es.md
set -euo pipefail
[ $# = 2 ] && [ -r "$1" ] && [ -r "$2" ] || { echo "usage: $0 README TRANSLATION" >&2; exit 2; }

awk '
  function add(item, line) { n[f]++; items[f, n[f]] = item; at[f, n[f]] = line }
  function unclosed() {
    if (fence == "") return
    printf "::error::%s:%d: code block is never closed\n", name[f], start
    bad = 1; fence = ""
  }
  FNR == 1 { unclosed(); name[++f] = FILENAME }
  fence != "" {
    block = block "\n" $0
    line = $0; gsub(/^[ \t]+|[ \t]+$/, "", line)
    # Closed by the same character, at least as many times, and nothing else.
    if (index(line, fence) == 1 && line ~ ("^" substr(fence, 1, 1) "+$")) { add(block, start); fence = "" }
    next
  }
  match($0, /^[ \t]*(```+|~~~+)/) {
    fence = substr($0, RSTART, RLENGTH); sub(/^[ \t]+/, "", fence)
    block = $0; start = FNR; next
  }
  match($0, /^ ? ? ?#+([ \t]|$)/) {
    level = substr($0, RSTART, RLENGTH); gsub(/[^#]/, "", level)
    if (length(level) <= 6) add("heading " level, FNR)
  }
  END {
    unclosed()
    for (i = 1; i <= n[1] || i <= n[2]; i++) {
      if (items[1, i] == items[2, i]) continue
      print "::error::" name[1] " and " name[2] " differ. First difference:"
      for (k = 1; k <= 2; k++) {
        if (i <= n[k]) printf "--- %s:%d\n%s\n", name[k], at[k, i], items[k, i]
        else printf "--- %s: nothing left to match\n", name[k]
      }
      exit 1
    }
    if (bad) exit 1
    print "ok: " name[1] " and " name[2] " have the same headings and code blocks"
  }
' "$1" "$2"
