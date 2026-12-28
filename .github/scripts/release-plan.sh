#!/usr/bin/env bash
# Validates the changelog and decides whether this run publishes.
#
#   release-plan.sh CHANGELOG
#
# Env: PUBLISH_ALLOWED (true only for a push to Master), GITHUB_REPOSITORY,
# GH_TOKEN. Writes version, prerelease and publish to GITHUB_OUTPUT.
set -euo pipefail
. "$(dirname "$0")/release-lib.sh"

result=$(bash "$(dirname "$0")/release-version.sh" "${1:?usage: release-plan.sh CHANGELOG}")
version=$(sed -n 's/^version=//p' <<< "$result")

publish=false
if [ -z "$version" ]; then
  message='No version in the changelog: nothing to publish.'
elif [ "${PUBLISH_ALLOWED:-false}" != true ]; then
  message="Version $version is well formed. Only a push to Master publishes."
elif release_exists "v$version"; then
  message="Version $version already has a release: nothing to publish."
else
  publish=true
  message="Version $version will be published if CI passes."
fi

echo "$message"
printf '%s\npublish=%s\n' "$result" "$publish" >> "${GITHUB_OUTPUT:-/dev/stdout}"
