#!/usr/bin/env bash
# Loads the images that image-scan.yml scanned and tags them with their
# published names. Nothing is built here.
#
#   load-images.sh DIR VERSION
set -euo pipefail
. "$(dirname "$0")/release-lib.sh"

directory=${1:?usage: load-images.sh DIR VERSION}
version=${2:?usage: load-images.sh DIR VERSION}

for module in core-service api-gateway; do
  scanned="asthor/${module}:ci"
  docker load --input "$directory/$module.tar.gz"
  # Layer digests do not depend on the runner's image store, unlike the image ID.
  layers=$(docker image inspect --format '{{json .RootFS.Layers}}' "$scanned")
  [ "$layers" = "$(cat "$directory/$module.layers")" ] ||
    fail "The loaded $module image is not the one that was scanned"
  docker tag "$scanned" "${IMAGE_PREFIX}-${module}:${version}"
done
