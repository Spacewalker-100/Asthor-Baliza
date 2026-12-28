#!/usr/bin/env bash
# Prepares the release files: install.sh with its version, compose.yml with the
# published images pinned by digest, and their checksums.
#
#   release-assets.sh VERSION SOURCE_DIR OUTPUT_DIR CORE_DIGEST GATEWAY_DIGEST
set -euo pipefail
. "$(dirname "$0")/release-lib.sh"

usage='usage: release-assets.sh VERSION SOURCE_DIR OUTPUT_DIR CORE_DIGEST GATEWAY_DIGEST'
version=${1:?$usage}
source_dir=${2:?$usage}
output=${3:?$usage}
core_digest=${4:?$usage}
gateway_digest=${5:?$usage}
placeholder='VERSION="@VERSION@"'

for file in install.sh compose.yml; do
  [ -f "$source_dir/$file" ] || fail "$source_dir/$file not found"
done
[ "$(grep -cFx "$placeholder" "$source_dir/install.sh")" = 1 ] ||
  fail "$source_dir/install.sh must have exactly one line $placeholder"

for digest in "$core_digest" "$gateway_digest"; do
  [[ $digest =~ ^sha256:[0-9a-f]{64}$ ]] || fail "Not an image digest: '$digest'"
done

mkdir -p "$output"
# Replaces ':${ASTHOR_VERSION...}' of each published image with ':VERSION@DIGEST'.
# shellcheck disable=SC2016 # '${ASTHOR_VERSION' is text to find, not to expand
pin() { printf 's|^\\( *image: [^ ]*-%s\\):${ASTHOR_VERSION[^}]*}$|\\1:%s@%s|' "$1" "$version" "$2"; }
sed -e "$(pin core-service "$core_digest")" -e "$(pin api-gateway "$gateway_digest")" \
  "$source_dir/compose.yml" > "$output/compose.yml"
for module in core-service api-gateway; do
  [ "$(grep -cE "^ +image: [^ ]+-${module}:${version//./\\.}@sha256:[0-9a-f]{64}$" "$output/compose.yml")" = 1 ] ||
    fail "The $module image was not pinned in compose.yml"
done
# The version was validated by release-version.sh: no sed metacharacters.
sed "s/^VERSION=\"@VERSION@\"\$/VERSION=\"${version}\"/" "$source_dir/install.sh" > "$output/install.sh"
grep -qFx "VERSION=\"${version}\"" "$output/install.sh" || fail 'The version was not written to install.sh'
(cd "$output" && sha256sum install.sh compose.yml > SHA256SUMS)
