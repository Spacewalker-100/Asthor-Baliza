#!/usr/bin/env bash
# End to end test of install.sh and compose.yml against the current Docker engine (DOCKER_HOST is honoured).
# The two images must already exist locally, tagged ghcr.io/spacewalker-100/asthor-baliza-*:$ASTHOR_TEST_VERSION.
# It creates a uniquely named project and removes only that project and the extra tags it added.
# postgres:17 is downloaded if missing, and kept.
#
#   ASTHOR_TEST_VERSION=0.1.0-rc.1 bash deploy/tests/install-test.sh
set -uo pipefail

deploy=$(cd "$(dirname "${BASH_SOURCE[0]}")/.." && pwd)
version=${ASTHOR_TEST_VERSION:-0.0.1-rc.1}
next_version=999.0.0
images=ghcr.io/spacewalker-100/asthor-baliza
project=asthor-test-$$-$RANDOM
work=$(mktemp -d)
dir=$work/install
failed=0
added_tags=()

# Settings of the caller must not leak into the installer.
unset ASTHOR_DIR ASTHOR_PROJECT ASTHOR_COMPOSE_FILE ASTHOR_SKIP_PULL GATEWAY_PORT

ok() { echo "OK     $1"; }
fail() {
  echo "FALLA  $1"
  failed=1
  if [[ -f $work/out ]]; then sed 's/^/       | /' "$work/out"; fi
}
check() {
  local name=$1
  shift
  if "$@"; then ok "$name"; else fail "$name"; fi
}

# shellcheck disable=SC2329 # invoked by the trap
cleanup() {
  local name ids
  # Destructive on purpose, and only for the throwaway projects of this run.
  for name in "$project" "$project-b"; do
    ids=$(docker ps -aq --filter "label=com.docker.compose.project=$name")
    # shellcheck disable=SC2086 # one id per word
    if [[ -n $ids ]]; then docker rm -f $ids >/dev/null; fi
    docker volume rm "${name}_db-data" >/dev/null 2>&1
    docker network rm "${name}_app" "${name}_data" >/dev/null 2>&1
  done
  if ((${#added_tags[@]})); then docker rmi "${added_tags[@]}" >/dev/null 2>&1; fi
  rm -rf -- "$work"
}
trap cleanup EXIT

for service in core-service api-gateway; do
  docker image inspect "$images-$service:$version" >/dev/null 2>&1 ||
    { echo "Falta la imagen $images-$service:$version"; exit 1; }
  docker image inspect "$images-$service:$next_version" >/dev/null 2>&1 &&
    { echo "Ya existe la etiqueta $next_version; no se toca"; exit 1; }
  docker tag "$images-$service:$version" "$images-$service:$next_version"
  added_tags+=("$images-$service:$next_version")
done

# The installer runs without downloading images here; a fresh runner does not have PostgreSQL yet.
docker image inspect postgres:17 >/dev/null 2>&1 || docker pull -q postgres:17 || exit 1

port=$((18000 + RANDOM % 2000))
while (exec 3<>"/dev/tcp/127.0.0.1/$port") 2>/dev/null; do port=$((port + 1)); done
base=http://127.0.0.1:$port

# Installers stamped exactly as the release workflow does it.
for v in "$version" "$next_version"; do
  sed "s/^VERSION=\"@VERSION@\"\$/VERSION=\"$v\"/" "$deploy/install.sh" >"$work/install-$v.sh"
done

# A curl that serves a fake Release from a folder, to exercise the download and checksum path.
mkdir "$work/bin" "$work/release"
cp "$deploy/compose.yml" "$work/release/"
(cd "$work/release" && sha256sum compose.yml >SHA256SUMS)
cat >"$work/bin/curl" <<FAKE
#!/usr/bin/env bash
while ((\$# > 2)); do [[ \$1 == -o ]] && break; shift; done
exec cp "$work/release/\${3##*/}" "\$2"
FAKE
chmod +x "$work/bin/curl"

# run <version> [VAR=value ...]: stamped installer on this run's project; output in $work/out.
run() {
  local v=$1
  shift
  env ASTHOR_DIR="$dir" ASTHOR_PROJECT="$project" GATEWAY_PORT="$port" ASTHOR_SKIP_PULL=1 \
    ASTHOR_COMPOSE_FILE="$deploy/compose.yml" "$@" bash "$work/install-$v.sh" >"$work/out" 2>&1
  local status=$?
  cat "$work/out" >>"$work/all-output"
  return $status
}
says() { grep -qF -- "$1" "$work/out"; }
rejected() { ! run "$@"; }
key_hash() { grep '^POSTGRES_PASSWORD=' "$dir/.env" | sha256sum; }
health() { [[ $(curl -fsS -m 10 "$base/actuator/health") == *'"status":"UP"'* ]]; }
has_asset() { [[ $(curl -fsS -m 10 "$base/api/v1/assets") == *'"install-test"'* ]]; }
container() { docker ps -aq --filter "label=com.docker.compose.project=$project" --filter "label=com.docker.compose.service=$1"; }

# The command blocks of README.md that contain $1, run against the test folder.
readme_block() {
  awk -v want="$1" '
    /^```bash$/ { block = ""; inside = 1; next }
    inside && /^```$/ { if (index(block, want)) printf "%s", block; inside = 0; next }
    inside { block = block $0 "\n" }
  ' "$deploy/../README.md" | sed "s|~/asthor-baliza|$dir|g"
}
documented() {
  local commands
  commands=$(readme_block "$1")
  [[ -n $commands ]] && (cd "$work" && bash -euo pipefail -c "$commands") >"$work/out" 2>&1
}
# Runs a command the installer printed after the label $1.
printed() {
  local command
  command=$(sed -n "s/^  $1: *//p" "$work/install.out")
  [[ -n $command ]] && (cd / && bash -c "$command") >"$work/out" 2>&1
}
# Retries "$@" while the services start.
wait_for() {
  local _
  for _ in {1..90}; do
    "$@" 2>/dev/null && return 0
    sleep 1
  done
  return 1
}

# Errors that must stop before creating anything.
mkdir "$work/empty"
if ! env PATH="$work/empty" ASTHOR_DIR="$dir" "$BASH" "$work/install-$version.sh" >"$work/out" 2>&1 &&
  says "no se encontró Docker"; then ok "falta Docker"; else fail "falta Docker"; fi
if rejected "$version" DOCKER_HOST="unix://$work/none.sock" && says "Docker no responde"; then
  ok "Docker detenido"; else fail "Docker detenido"; fi
check "instalador sin versión publicada" bash -c "! ASTHOR_DIR='$dir' bash '$deploy/install.sh' >/dev/null 2>&1"

echo "# altered" >>"$work/release/compose.yml"
if rejected "$version" ASTHOR_COMPOSE_FILE= PATH="$work/bin:$PATH" && says "no coincide" && [[ ! -e $dir ]]; then
  ok "suma alterada: se detiene sin crear nada"; else fail "suma alterada"; fi
cp "$deploy/compose.yml" "$work/release/"

# A server of another architecture: a docker that only lies about that.
mkdir "$work/arm"
cat >"$work/arm/docker" <<FAKE
#!/usr/bin/env bash
[[ \$1 == version ]] && { echo arm64; exit 0; }
exec "$(command -v docker)" "\$@"
FAKE
chmod +x "$work/arm/docker"
if rejected "$version" PATH="$work/arm:$PATH" && says "'arm64'" && [[ ! -e $dir ]]; then
  ok "servidor arm64: se detiene sin crear nada"; else fail "arquitectura"; fi

# Folders that hold something else, like a clone with its development .env.
mkdir -p "$work/clone/.git"
echo "name: dev" >"$work/clone/docker-compose.yml"
listing() { find "$work/clone" -type f -exec sha256sum {} + | sort; }
for case in "sin .env" "con un .env ajeno"; do
  if [[ $case == con* ]]; then echo "GATEWAY_BIND=127.0.0.1" >"$work/clone/.env"; fi
  before=$(listing)
  if rejected "$version" ASTHOR_DIR="$work/clone" && says "ASTHOR_DIR=" && [[ $(listing) == "$before" ]]; then
    ok "carpeta ocupada $case: se detiene sin escribir"; else fail "carpeta ocupada $case"; fi
done

# Clean installation, into a folder that exists and is empty.
mkdir "$dir"
if run "$version" && health; then ok "instalación limpia: health UP en 127.0.0.1"; else
  fail "instalación limpia"
  docker compose -p "$project" logs --tail 40
  exit 1
fi
code=$(curl -s -m 10 -o /dev/null -w '%{http_code}' -H 'Content-Type: application/json' \
  -d '{"name":"install-test","type":"SERVER","status":"ACTIVE"}' "$base/api/v1/assets")
check "crear un activo (201)" test "$code" = 201
check ".env con permisos 600" test "$(stat -c %a "$dir/.env")" = 600
first_key=$(key_hash)
check "clave aleatoria de 64 caracteres" grep -qE '^POSTGRES_PASSWORD=[0-9a-f]{64}$' "$dir/.env"
if [[ -z $(docker port "$(container db)") ]]; then ok "la base no publica puertos"; else fail "la base publica puertos"; fi
published=$(docker port "$(container api-gateway)")
check "gateway solo en 127.0.0.1" test "$published" = "8080/tcp -> 127.0.0.1:$port"
for service in db core-service api-gateway; do
  hardening=$(docker inspect -f '{{.HostConfig.SecurityOpt}} {{.HostConfig.Memory}}' "$(container "$service")")
  [[ $hardening == *no-new-privileges* && $hardening != *" 0" ]] || { fail "endurecimiento de $service: $hardening"; continue; }
  ok "no-new-privileges y límite de memoria en $service"
done

# Running again keeps data and password, and accepts the port held by the installation itself.
echo "ALLOWED_HOSTS=extra.test" >>"$dir/.env"
if run "$version" GATEWAY_PORT= POSTGRES_PASSWORD=from-the-shell && health && has_asset && [[ $(key_hash) == "$first_key" ]] &&
  grep -qx 'ALLOWED_HOSTS=extra.test' "$dir/.env"; then
  ok "reinstalación: conserva datos, clave, puerto y ajustes"; else fail "reinstalación"; fi

if run "$version" ASTHOR_COMPOSE_FILE= PATH="$work/bin:$PATH" && has_asset; then
  ok "descarga con suma correcta"; else fail "descarga con suma correcta"; fi

if rejected "$version" ASTHOR_DIR="$work/other" ASTHOR_PROJECT="$project-b" && says "está ocupado" && [[ ! -e $work/other ]]; then
  ok "puerto ocupado"; else fail "puerto ocupado"; fi

# Data present but .env missing.
mv "$dir/.env" "$work/saved.env"
before=$(docker ps -q --no-trunc --filter "label=com.docker.compose.project=$project" | sort)
if rejected "$version" && says "falta $dir/.env" && [[ ! -e $dir/.env ]] &&
  [[ $(docker ps -q --no-trunc --filter "label=com.docker.compose.project=$project" | sort) == "$before" ]]; then
  ok "volumen sin .env: se detiene sin tocar nada"; else fail "volumen sin .env"; fi
# Restoring the backup of .env into an empty folder is enough for the next run.
rm -rf -- "$dir"
mkdir "$dir"
mv "$work/saved.env" "$dir/.env"

# A newer version keeps the data; going back is refused.
if run "$next_version" && health && has_asset && [[ $(key_hash) == "$first_key" ]] &&
  grep -qx "ASTHOR_VERSION=$next_version" "$dir/.env"; then
  ok "actualización con .env restaurado: conserva datos y clave"; else fail "actualización"; fi
cp "$work/out" "$work/install.out"
if rejected "$version" && says "más nueva" && grep -qx "ASTHOR_VERSION=$next_version" "$dir/.env"; then
  ok "no permite volver a una versión anterior"; else fail "vuelta atrás"; fi

# The documented backup, restored into a temporary database of the same server.
# shellcheck disable=SC2329 # invoked through check
db() { docker exec -i "$(container db)" "$@"; }
# shellcheck disable=SC2329 # invoked through check
backup_restores() {
  local dumps
  documented pg_dump || return 1
  dumps=("$dir"/asthor-*.dump)
  [[ -f ${dumps[0]} && $(stat -c %a "${dumps[0]}") == 600 ]] &&
    db createdb -U postgres restored >"$work/out" 2>&1 &&
    db pg_restore -U postgres -d restored --exit-on-error <"${dumps[0]}" >"$work/out" 2>&1 &&
    [[ $(db psql -U postgres -d restored -Atc 'select name from asthor.assets') == install-test ]] &&
    db dropdb -U postgres restored >"$work/out" 2>&1
}
check "README: el respaldo se restaura con el activo" backup_restores

# 'start' does not wait, and the gateway reports UP before the core service is ready: wait for the data.
if documented "docker compose stop" && ! health 2>/dev/null &&
  documented "docker compose start" && wait_for has_asset; then
  ok "README: detener e iniciar conserva los datos"; else fail "README: detener e iniciar"; fi

if printed Detener && ! health 2>/dev/null && printed "Volver a usar" && wait_for has_asset; then
  ok "los comandos que imprime el instalador funcionan desde otra carpeta"; else fail "comandos impresos"; fi

password=$(sed -n 's/^POSTGRES_PASSWORD=//p' "$dir/.env")
docker compose -p "$project" logs >>"$work/all-output" 2>&1
# Read from stdin so the password does not appear in any process list.
if [[ -n $password ]] && ! grep -qF -f - "$work/all-output" <<<"$password"; then
  ok "la clave no aparece en la salida ni en los logs"; else fail "la clave aparece en la salida"; fi

docker stats --no-stream --format '{{.Name}}  {{.MemUsage}}' \
  "$(container db)" "$(container core-service)" "$(container api-gateway)" 2>/dev/null

echo "Duración: ${SECONDS}s"
exit "$failed"
