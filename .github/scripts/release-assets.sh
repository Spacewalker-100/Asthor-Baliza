#!/usr/bin/env bash
# Prepares the release files: install.sh with its version, compose.yml and their
# checksums.
#
#   release-assets.sh VERSION SOURCE_DIR OUTPUT_DIR
set -euo pipefail
. "$(dirname "$0")/release-lib.sh"

usage='usage: release-assets.sh VERSION SOURCE_DIR OUTPUT_DIR'
version=${1:?$usage}
source_dir=${2:?$usage}
output=${3:?$usage}
placeholder='VERSION="@VERSION@"'

for file in install.sh compose.yml; do
  [ -f "$source_dir/$file" ] || fail "$source_dir/$file not found"
done
[ "$(grep -cFx "$placeholder" "$source_dir/install.sh")" = 1 ] ||
  fail "$source_dir/install.sh must have exactly one line $placeholder"

mkdir -p "$output"
cp "$source_dir/compose.yml" "$output/compose.yml"
# The version was validated by release-version.sh: no sed metacharacters.
sed "s/^VERSION=\"@VERSION@\"\$/VERSION=\"${version}\"/" "$source_dir/install.sh" > "$output/install.sh"
grep -qFx "VERSION=\"${version}\"" "$output/install.sh" || fail 'The version was not written to install.sh'
(cd "$output" && sha256sum install.sh compose.yml > SHA256SUMS)
