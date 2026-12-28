#!/usr/bin/env bash
# Tests of the release scripts, with fake gh and docker. No network or Docker.
set -euo pipefail

scripts=$(cd "$(dirname "$0")" && pwd)
work=$(mktemp -d)
trap 'rm -rf "$work"' EXIT
failures=0

export GITHUB_REPOSITORY=owner/repo GITHUB_SHA=abc123 IMAGE_PREFIX=ghcr.io/owner/app
export FAKE="$work/fake"
mkdir -p "$work/bin" "$FAKE"

cat > "$work/bin/gh" <<'GH'
#!/usr/bin/env bash
echo "gh $*" >> "$FAKE/calls"
case "$*" in
  'release create '*) [ ! -e "$FAKE/create-fails" ] ;;
  *releases/tags/*)
    [ -e "$FAKE/api-down" ] && { echo 'gh: Server Error (HTTP 502)' >&2; exit 1; }
    tag=${2##*/}
    grep -qx "$tag" "$FAKE/releases" 2>/dev/null && echo '{}' && exit 0
    echo 'gh: Not Found (HTTP 404)' >&2; exit 1 ;;
  *git/ref/tags/*)
    [ -e "$FAKE/tag-sha" ] && echo '{}' && exit 0
    echo 'gh: Not Found (HTTP 404)' >&2; exit 1 ;;
  *commits/*) cat "$FAKE/tag-sha" ;;
  *'/releases --jq'*) cat "$FAKE/releases" 2>/dev/null || true ;;
  *) echo "unexpected: $*" >&2; exit 9 ;;
esac
GH
cat > "$work/bin/docker" <<'DOCKER'
#!/usr/bin/env bash
echo "docker $*" >> "$FAKE/calls"
case "$1" in
  push) [ ! -e "$FAKE/push-fails" ] || [[ $2 != *api-gateway* ]] ;;
  image) echo '["sha256:aaa"]' ;;
esac
DOCKER
chmod +x "$work/bin/gh" "$work/bin/docker"
export PATH="$work/bin:$PATH"

reset() { rm -rf "$FAKE"; mkdir -p "$FAKE"; : > "$FAKE/calls"; }

# check NAME EXPECTED_STATUS EXPECTED_TEXT COMMAND...
check() {
  local name=$1 expected=$2 text=$3 status=0 out
  shift 3
  out=$("$@" 2>&1) || status=$?
  if [ "$status" = "$expected" ] && [[ $out == *"$text"* ]]; then
    echo "ok   $name"
  else
    echo "FAIL $name (status $status, expected $expected with '$text')"
    echo "$out"
    failures=$((failures + 1))
  fi
}
# called / not_called NAME PATTERN
called() { check "$1" 0 '' grep -qE -- "$2" "$FAKE/calls"; }
not_called() { check "$1" 1 '' grep -qE -- "$2" "$FAKE/calls"; }

changelog() { printf '%b' "$1" > "$work/CHANGELOG.md"; }
version() { bash "$scripts/release-version.sh" "$work/CHANGELOG.md" "$work/notes"; }
plan() {
  rm -f "$work/output"
  GITHUB_OUTPUT="$work/output" PUBLISH_ALLOWED=${1:-true} \
    bash "$scripts/release-plan.sh" "$work/CHANGELOG.md" && cat "$work/output"
}
head_='# Changelog\n\n## [Unreleased]\n\n'
valid="${head_}## [1.2.0] - 2026-12-28\n\n### Added\n\n- A \$(touch $work/injected) \`x\` thing.\n\n\`\`\`\n## not a heading\n\`\`\`\n\n## [1.1.0] - 2026-12-01\n\n- Old.\n\n[1.2.0]: https://example.com\n"

echo '# Changelog parsing'
reset
changelog "$valid"
check 'valid version' 0 'version=1.2.0' version
check 'stable is not a prerelease' 0 'prerelease=false' version
check 'notes keep fenced headings' 0 '## not a heading' cat "$work/notes"
check 'notes stop at the older section' 1 '' grep -q 'Old' "$work/notes"
check 'notes are never executed' 1 '' test -e "$work/injected"
changelog "${head_}## [0.1.0-rc.1] - 2026-12-28\n\n- First.\n"
check 'prerelease' 0 $'version=0.1.0-rc.1\nprerelease=true' version
changelog '## [0.1.0] - 2026-12-28\r\n\r\n- Windows line endings.\r\n'
check 'CRLF' 0 'version=0.1.0' version
changelog "${head_}- Pending.\n"
check 'only Unreleased' 0 $'version=\n' version
for heading in '## [1.2] - 2026-12-28' '## [v1.2.0] - 2026-12-28' '## 1.2.0 - 2026-12-28' \
  '## [1.2.0]' '## [1.2.0] - 28-12-2026' '## [01.2.0] - 2026-12-28' '## [1.2.0+build] - 2026-12-28' \
  '## [1.2.0-beta.1] - 2026-12-28' '##[1.2.0] - 2026-12-28' '### [1.2.0] - 2026-12-28' '## Unreleased'; do
  changelog "${head_}${heading}\n\n- Text.\n"
  check "malformed: $heading" 1 'Malformed heading' version
done
changelog "${head_}## [1.2.0] - 2026-12-28\n\n### Added\n\n<!-- todo -->\n\n## [1.1.0] - 2026-12-01\n\n- Old.\n"
check 'no notes' 1 'has no notes' version
changelog "${head_}## [1.2.0] - 2026-12-28\n\n- A.\n\n## [1.2.0] - 2026-12-01\n\n- B.\n"
check 'repeated version' 1 'twice' version
check 'missing file' 1 'not found' bash "$scripts/release-version.sh" "$work/none.md"

echo '# Plan'
changelog "$valid"
reset
check 'new version on Master publishes' 0 'publish=true' plan
check 'pull request never publishes' 0 'publish=false' plan false
echo v1.2.0 > "$FAKE/releases"
check 'released version does not publish' 0 'publish=false' plan
reset; : > "$FAKE/api-down"
check 'API error is not "no release"' 1 'HTTP 502' plan
reset
changelog "${head_}- Pending.\n"
check 'only Unreleased does not publish' 0 'publish=false' plan

echo '# Publication'
changelog "$valid"
mkdir -p "$work/assets"
publish() { bash "$scripts/publish-release.sh" "$1" "$2" "$work/notes" "$work/assets"; }
reset
check 'stable' 0 'latest: true' publish 1.2.0 false
called 'pushes latest' 'docker push .*api-gateway:latest'
check 'release is the last step' 0 'gh release create v1.2.0' tail -n 1 "$FAKE/calls"
reset
check 'prerelease' 0 'latest: false' publish 1.3.0-rc.1 true
not_called 'prerelease leaves latest' 'docker (push|tag).*:latest'
called 'marked as prerelease' 'release create .*--prerelease'
reset; printf 'v1.10.0\n' > "$FAKE/releases"
check 'older version' 0 'latest: false' publish 1.2.0 false
not_called 'older version leaves latest' ':latest'
reset; echo v1.2.0 > "$FAKE/releases"
check 'already released' 0 'nothing is replaced' publish 1.2.0 false
not_called 'nothing pushed or created' 'docker|release create'
reset; : > "$FAKE/push-fails"
check 'interrupted push fails' 1 '' publish 1.2.0 false
not_called 'no release without both images' 'release create'
rm "$FAKE/push-fails"; : > "$FAKE/create-fails"
check 'failed release fails' 1 '' publish 1.2.0 false
rm "$FAKE/create-fails"
check 'retry completes' 0 'Published v1.2.0' publish 1.2.0 false
reset; echo other > "$FAKE/tag-sha"
check 'tag on another commit' 1 'another commit' publish 1.2.0 false
not_called 'nothing pushed' 'docker'
reset; echo "$GITHUB_SHA" > "$FAKE/tag-sha"
check 'tag on this commit is reused' 0 'Published' publish 1.2.0 false
reset; : > "$FAKE/api-down"
check 'API error publishes nothing' 1 'HTTP 502' publish 1.2.0 false
not_called 'nothing pushed' 'docker|release create'

echo '# Images and release files'
mkdir -p "$work/images"
for module in core-service api-gateway; do echo '["sha256:aaa"]' > "$work/images/$module.layers"; done
reset
check 'loads the scanned images' 0 '' bash "$scripts/load-images.sh" "$work/images" 1.2.0
called 'tags the published name' 'docker tag asthor/core-service:ci ghcr.io/owner/app-core-service:1.2.0'
echo '["sha256:bbb"]' > "$work/images/api-gateway.layers"
check 'rejects a different image' 1 'not the one that was scanned' \
  bash "$scripts/load-images.sh" "$work/images" 1.2.0

mkdir -p "$work/deploy"
# shellcheck disable=SC2016
printf '#!/bin/sh\nVERSION="@VERSION@"\necho "$VERSION"\n' > "$work/deploy/install.sh"
echo 'services: {}' > "$work/deploy/compose.yml"
assets() { bash "$scripts/release-assets.sh" 1.2.0 "$work/deploy" "$work/out"; }
check 'release files' 0 '' assets
check 'version written' 0 '' grep -qx 'VERSION="1.2.0"' "$work/out/install.sh"
check 'checksums match' 0 'install.sh: OK' env -C "$work/out" sha256sum -c SHA256SUMS
echo 'VERSION="@VERSION@"' >> "$work/deploy/install.sh"
check 'two placeholders' 1 'exactly one line' assets
rm "$work/deploy/compose.yml"
check 'missing compose.yml' 1 'not found' assets

echo
[ "$failures" = 0 ] || { echo "$failures test(s) failed"; exit 1; }
echo 'All release tests passed'
