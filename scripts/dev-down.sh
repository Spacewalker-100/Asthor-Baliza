#!/usr/bin/env bash
# Stops the local environment. Database contents are kept.
set -euo pipefail
cd "$(dirname "$0")/.."
docker compose down
supabase stop --network-id asthor-local
