#!/usr/bin/env bash
# Read-only verification of Asthor. Exit code: 0 ok, 1 something failed.
set -uo pipefail
cd "$(dirname "${BASH_SOURCE[0]}")/../../../.." || exit 1

base=http://127.0.0.1:8080
logs=$(mktemp -d "${TMPDIR:-/tmp}/asthor-verify.XXXXXX")
failed=0
ok()   { echo "OK          $1"; }
fail() { echo "FALLA       $1"; failed=1; }

# Integration tests (*IT) need containers: use a temporary rootless Podman service.
core_goal=test
if command -v podman >/dev/null; then
  podman_socket="$logs/podman.sock"
  podman system service --time=0 "unix://$podman_socket" >"$logs/podman.log" 2>&1 &
  podman_pid=$!
  trap 'kill "$podman_pid" 2>/dev/null; wait "$podman_pid" 2>/dev/null; rm -f "$podman_socket"' EXIT
  for _ in $(seq 20); do [ -S "$podman_socket" ] && break; sleep 0.5; done
  if [ -S "$podman_socket" ]; then
    core_goal=verify
  else
    fail "podman no inicio ($logs/podman.log)"
  fi
fi

# `clean` avoids stale classes and resources of deleted files.
declare -A pids
(cd api-gateway && exec sh ./mvnw -B clean test) >"$logs/api-gateway.log" 2>&1 &
pids[api-gateway]=$!
(
  cd core-service || exit 1
  if [ "$core_goal" = verify ]; then
    # Ryuk is off because it needs the Docker socket; JUnit stops the containers.
    export DOCKER_HOST="unix://$podman_socket" TESTCONTAINERS_RYUK_DISABLED=true
  fi
  exec sh ./mvnw -B clean "$core_goal"
) >"$logs/core-service.log" 2>&1 &
pids[core-service]=$!

if docker compose config -q 2>"$logs/compose.log"; then ok "compose"; else fail "compose ($logs/compose.log)"; fi
for script in scripts/*.sh; do
  if bash -n "$script"; then ok "sintaxis $script"; else fail "sintaxis $script"; fi
done

for service in api-gateway core-service; do
  if wait "${pids[$service]}"; then
    ok "pruebas $service: $(grep -E 'Tests run:' "$logs/$service.log" | tail -1 | sed 's/^\[[A-Z]*\] *//')"
  else
    fail "pruebas $service ($logs/$service.log)"
  fi
done
if [ "$core_goal" = verify ]; then
  if grep -qE 'Tests run: [1-9].*IT$' "$logs/core-service.log"; then
    ok "integracion con PostgreSQL ejecutada"
  else
    fail "integracion con PostgreSQL no ejecutada ($logs/core-service.log)"
  fi
else
  echo "NO PROBADO  integracion con PostgreSQL (requiere Podman)"
fi

if [ "${1:-}" = --sin-entorno ]; then
  echo "NO PROBADO  recorrido (omitido)"
elif ! curl -s -m 5 -o /dev/null "$base/actuator/health"; then
  echo "NO PROBADO  recorrido (entorno abajo: sudo ./scripts/dev-up.sh)"
else
  status() { curl -s -m 10 -o /dev/null -w '%{http_code}' "$@"; }
  code=$(status "$base/actuator/health")
  if [ "$code" = 200 ]; then ok "gateway health"; else fail "gateway health: $code"; fi
  code=$(status "$base/api/v1/assets")
  if [ "$code" = 200 ]; then ok "gateway -> core -> base de datos"; else fail "GET /api/v1/assets: $code"; fi
  if curl -s -m 10 -D - -o /dev/null -H 'Origin: https://example.invalid' "$base/api/v1/assets" \
      | grep -qi '^access-control-allow-origin:'; then
    fail "CORS acepta un origen externo"
  else
    ok "CORS rechaza origen externo"
  fi
  exposed=$(ss -ltnH | awk '{print $4}' | grep -E ':(8080|8081|5432[0-9])$' | grep -v '^127\.0\.0\.1:' || true)
  if [ -z "$exposed" ]; then ok "puertos solo en 127.0.0.1"; else fail "puertos expuestos: $exposed"; fi
fi

echo "Logs: $logs"
exit "$failed"
