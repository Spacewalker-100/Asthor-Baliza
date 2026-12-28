#!/usr/bin/env bash
# Scans the images of the last published release, as its compose.yml names them:
# the highest stable version, or the highest prerelease if there is no other.
# Our images fail on fixable CRITICAL and HIGH vulnerabilities; third-party ones
# are only reported. Without a release or access to a package it warns instead.
#
#   scan-release.sh TRIVY
#
# Env: GITHUB_REPOSITORY, GITHUB_ACTOR, GH_TOKEN.
set -euo pipefail
. "$(dirname "$0")/release-lib.sh"

trivy=${1:?usage: scan-release.sh TRIVY}
summary=${GITHUB_STEP_SUMMARY:-/dev/stdout}
work=$(mktemp -d)
trap 'rm -rf "$work"' EXIT

warn() {
  echo "::warning title=Released images::$1"
  echo "> $1" >> "$summary"
}

tags=$(gh api --paginate "repos/${GITHUB_REPOSITORY}/releases" --jq '.[] | select(.draft | not) | .tag_name')
tag=$(grep -E '^v[0-9]+\.[0-9]+\.[0-9]+$' <<< "$tags" | sort -V | tail -n 1 || true)
if [ -z "$tag" ]; then
  # '~' makes sort compare X.Y.Z-rc.N by version first and then by N.
  tag=$(grep -E '^v[0-9]+\.[0-9]+\.[0-9]+-rc\.[0-9]+$' <<< "$tags" |
    sed 's/-/~/' | sort -V | tail -n 1 | sed 's/~/-/' || true)
fi
if [ -z "$tag" ]; then
  warn 'There is no published release yet: no released image was scanned.'
  exit 0
fi

echo "Scanning the images of release $tag" >> "$summary"
gh release download "$tag" --repo "$GITHUB_REPOSITORY" --pattern compose.yml --dir "$work"

docker login ghcr.io -u "$GITHUB_ACTOR" --password-stdin <<< "$GH_TOKEN" ||
  warn 'Could not log in to ghcr.io.'

images=$(sed -n 's/^ *image: *//p' "$work/compose.yml" | grep '/asthor-baliza-' || true)
[ -n "$images" ] || fail "compose.yml of $tag names no image of this project"
failed=0
while IFS= read -r image; do
  # A compose.yml without digests names the version through a variable.
  # shellcheck disable=SC2001 # a pattern with a variable part, clearer with sed
  image=$(sed "s/\${ASTHOR_VERSION[^}]*}/${tag#v}/" <<< "$image")
  if ! error=$(docker pull -q "$image" 2>&1); then
    if grep -qiE 'denied|unauthorized|forbidden|manifest unknown|not found' <<< "$error"; then
      warn "No access to $image: it was NOT scanned."
      continue
    fi
    fail "Could not download $image: ${error//$'\n'/ }"
  fi
  "$trivy" image --scanners vuln --severity CRITICAL,HIGH --ignore-unfixed --exit-code 1 \
    --no-progress --timeout 10m "$image" || failed=1
done <<< "$images"

bash "$(dirname "$0")/scan-third-party.sh" "$trivy" "$work/compose.yml"
exit "$failed"
