#!/usr/bin/env bash
# Downloads the pinned Trivy into DIR and verifies its checksum.
#
#   install-trivy.sh DIR
set -euo pipefail

# Not tracked by Dependabot: update version and checksum together.
version=0.77.0
sha256=c9504e6ff8184b91e8e7266c84ad8538f76347f1e5488e07cb083855883cd9a6

archive="trivy_${version}_Linux-64bit.tar.gz"
cd "${1:?usage: install-trivy.sh DIR}"
curl -sSfLO "https://github.com/aquasecurity/trivy/releases/download/v${version}/${archive}"
echo "${sha256}  ${archive}" | sha256sum -c -
tar xzf "$archive" trivy
