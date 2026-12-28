#!/usr/bin/env bash
# Reports the fixable CRITICAL and HIGH vulnerabilities of the images of a
# compose file that are not ours. Findings do not fail: we cannot fix those
# images. A scan that cannot run does fail.
#
#   scan-third-party.sh TRIVY COMPOSE_FILE
set -euo pipefail
. "$(dirname "$0")/release-lib.sh"

usage='usage: scan-third-party.sh TRIVY COMPOSE_FILE'
trivy=${1:?$usage}
compose=${2:?$usage}
summary=${GITHUB_STEP_SUMMARY:-/dev/stdout}
report=$(mktemp)
trap 'rm -f "$report"' EXIT

images=$(sed -n 's/^ *image: *//p' "$compose" | grep -v '/asthor-baliza-' || true)
[ -n "$images" ] || fail "No third-party image found in $compose"
for image in $images; do
  "$trivy" image --scanners vuln --severity CRITICAL,HIGH --ignore-unfixed --no-progress \
    --timeout 10m --format json --output "$report" "$image"
  count=$(jq '[.Results[]?.Vulnerabilities[]?] | length' "$report")
  if [ "$count" = 0 ]; then
    echo "No fixable CRITICAL or HIGH vulnerabilities in $image" >> "$summary"
    continue
  fi
  echo "::warning title=Third-party image::$image has $count fixable CRITICAL or HIGH findings (not blocking)"
  {
    echo "### $image: $count fixable CRITICAL or HIGH findings (not blocking)"
    echo '| Severity | Vulnerability | Package | Installed | Fixed |'
    echo '|---|---|---|---|---|'
    jq -r '.Results[]?.Vulnerabilities[]? |
      "| \(.Severity) | \(.VulnerabilityID) | \(.PkgName) | \(.InstalledVersion) | \(.FixedVersion) |"' "$report"
  } >> "$summary"
done
