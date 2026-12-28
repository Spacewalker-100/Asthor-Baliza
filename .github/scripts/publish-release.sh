#!/usr/bin/env bash
# Pushes the loaded images, writes their digests into the release files and then
# creates the release. Safe to run again after a partial failure: the release is
# last, and a published one is never replaced.
#
#   publish-release.sh VERSION PRERELEASE NOTES_FILE SOURCE_DIR ASSETS_DIR
#
# Env: IMAGE_PREFIX, GITHUB_REPOSITORY, GITHUB_SHA, GH_TOKEN. The images must be
# loaded and the registry logged in.
set -euo pipefail
. "$(dirname "$0")/release-lib.sh"

usage='usage: publish-release.sh VERSION PRERELEASE NOTES_FILE SOURCE_DIR ASSETS_DIR'
version=${1:?$usage}
prerelease=${2:?$usage}
notes=${3:?$usage}
source_dir=${4:?$usage}
assets=${5:?$usage}
tag="v$version"

# Checked again here: re-running a failed job reuses the old plan.
if release_exists "$tag"; then
  echo "Release $tag already exists: nothing is replaced."
  exit 0
fi

if gh_find "git/ref/tags/$tag" > /dev/null; then
  tagged=$(gh api "repos/${GITHUB_REPOSITORY}/commits/$tag" --jq .sha)
  [ "$tagged" = "$GITHUB_SHA" ] ||
    fail "Tag $tag already points to another commit ($tagged). Delete that tag or use a new version"
fi

# 'latest' only moves forward: re-running an old run must not take it back.
latest=false
if [ "$prerelease" = false ]; then
  published=$(gh api --paginate "repos/${GITHUB_REPOSITORY}/releases" \
    --jq '.[] | select((.draft or .prerelease) | not) | .tag_name')
  newest=$(printf '%s\n%s\n' "$published" "$tag" |
    grep -E '^v[0-9]+\.[0-9]+\.[0-9]+$' | sort -V | tail -n 1)
  [ "$newest" != "$tag" ] || latest=true
fi

digests=()
for module in core-service api-gateway; do
  digest=$(push_image "${IMAGE_PREFIX}-${module}:${version}")
  digests+=("$digest")
done
# compose.yml and SHA256SUMS can only be written now that the digests are known.
bash "$(dirname "$0")/release-assets.sh" "$version" "$source_dir" "$assets" "${digests[@]}"
if [ "$latest" = true ]; then
  for module in core-service api-gateway; do
    docker tag "${IMAGE_PREFIX}-${module}:${version}" "${IMAGE_PREFIX}-${module}:latest"
    docker push "${IMAGE_PREFIX}-${module}:latest"
  done
fi

options=(--latest="$latest")
[ "$prerelease" = false ] || options+=(--prerelease)
gh release create "$tag" --repo "$GITHUB_REPOSITORY" --target "$GITHUB_SHA" \
  --title "$tag" --notes-file "$notes" "${options[@]}" \
  "$assets/install.sh" "$assets/compose.yml" "$assets/SHA256SUMS"
echo "Published $tag (latest: $latest)."
