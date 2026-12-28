#!/usr/bin/env bash
# Starts the whole local environment: Supabase, core-service and api-gateway.
set -euo pipefail
cd "$(dirname "$0")/.."

network=asthor-local

# Publish Supabase ports on 127.0.0.1 only; its local credentials are public defaults.
if ! docker network inspect "$network" >/dev/null 2>&1; then
  docker network create \
    -o com.docker.network.bridge.host_binding_ipv4=127.0.0.1 "$network" >/dev/null
elif [[ $(docker network inspect -f '{{index .Options "com.docker.network.bridge.host_binding_ipv4"}}' "$network") != 127.0.0.1 ]]; then
  echo "Error: network '$network' does not restrict published ports to 127.0.0.1." >&2
  echo "Run 'sudo ./scripts/dev-down.sh', then 'sudo docker network rm $network', and retry." >&2
  exit 1
fi

# Only the database, Auth, its gateway, Studio and the test mailbox are needed.
supabase start --network-id "$network" \
  --exclude realtime,storage-api,imgproxy,postgrest,edge-runtime,logflare,vector,supavisor

docker compose up -d --build --wait --remove-orphans

echo "API:    http://127.0.0.1:8080/actuator/health"
echo "Studio: http://127.0.0.1:54323"
echo "Mail:   http://127.0.0.1:54324"
