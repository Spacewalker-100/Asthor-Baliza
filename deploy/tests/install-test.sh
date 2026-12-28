#!/usr/bin/env bash
# End to end test of install.sh and compose.yml against the current Docker engine (DOCKER_HOST is honoured).
# The two images must already exist locally, tagged ghcr.io/spacewalker-100/asthor-baliza-*:$ASTHOR_TEST_VERSION.
# It creates a uniquely named project and a throwaway registry on 127.0.0.1, to install the release format
# (images pinned by digest), and removes only those and the extra tags it added. The PostgreSQL and
# registry images are downloaded if missing, and kept.
#
#   ASTHOR_TEST_VERSION=0.1.0-rc.1 bash deploy/tests/install-test.sh
#
# With Podman the registry needs a fixed port (ASTHOR_TEST_REGISTRY_PORT) that the registries.conf of the
# service marks as insecure: [[registry]] location = "127.0.0.1:PORT", insecure = true
set -uo pipefail

deploy=$(cd "$(dirname "${BASH_SOURCE[0]}")/.." && pwd)
version=${ASTHOR_TEST_VERSION:-0.0.1-rc.1}
next_version=999.0.0
images=ghcr.io/spacewalker-100/asthor-baliza
postgres_image=$(sed -n 's/^ *image: \(postgres:.*\)$/\1/p' "$deploy/compose.yml")
registry_image=registry:3.1.5@sha256:b16f50434f3fc0f545c4b340b166b0d80f229c027859729bff1407396d006586
project=asthor-test-$$-$RANDOM
work=$(mktemp -d)
dir=$work/install
failed=0
added_tags=()
push_pid=
local_pid=
# The installer rejects folders that others can write in.
umask 022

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
  # Destructive on purpose, and only for the throwaway projects and registry of this run.
  for name in $push_pid $local_pid; do wait "$name"; done
  docker rm -f -v "$project-registry" >/dev/null 2>&1
  # The references by digest that the installer downloaded; the images keep their other names.
  if [[ -n ${registry:-} ]]; then
    for name in core-service api-gateway; do
      for ids in $(docker images --digests --format '{{.Repository}}@{{.Digest}}' "$registry/asthor-$name"); do
        docker rmi "$ids" >/dev/null 2>&1
      done
    done
  fi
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

# The installer runs without downloading images in most cases; a fresh runner does not have these yet.
for image in "$postgres_image" "$registry_image"; do
  docker image inspect "$image" >/dev/null 2>&1 || docker pull -q "$image" || exit 1
done

port=$((18000 + RANDOM % 2000))
while (exec 3<>"/dev/tcp/127.0.0.1/$port") 2>/dev/null; do port=$((port + 1)); done
base=http://127.0.0.1:$port

# Installers stamped exactly as the release workflow does it.
for v in "$version" "$next_version"; do
  sed "s/^VERSION=\"@VERSION@\"\$/VERSION=\"$v\"/" "$deploy/install.sh" >"$work/install-$v.sh"
done

# A curl that serves fake Releases from a folder per tag, to exercise the download and checksum path.
mkdir -p "$work/bin" "$work/release/v$version"
cat >"$work/bin/curl" <<FAKE
#!/usr/bin/env bash
while ((\$# > 2)); do [[ \$1 == -o ]] && break; shift; done
url=\$3
tag=\${url%/*}
exec cp "$work/release/\${tag##*/}/\${url##*/}" "\$2"
FAKE
chmod +x "$work/bin/curl"

# Publishes both images to a throwaway registry and builds the release files with the digests it
# returns, as publish-release.sh does. Runs in the background while the quick cases run.
registry_port=${ASTHOR_TEST_REGISTRY_PORT:-$((21000 + RANDOM % 2000))}
registry=127.0.0.1:$registry_port
docker run -d --name "$project-registry" -p "$registry:5000" "$registry_image" >/dev/null ||
  { echo "No se pudo iniciar el registro de prueba en $registry"; exit 1; }
# shellcheck disable=SC2329 # invoked in a subshell
publish_locally() (
  set -e
  # shellcheck source=../../.github/scripts/release-lib.sh
  . "$deploy/../.github/scripts/release-lib.sh"
  mkdir "$work/source"
  cp "$deploy/install.sh" "$work/source/"
  sed "s|$images-|$registry/asthor-|" "$deploy/compose.yml" >"$work/source/compose.yml"
  for _ in {1..30}; do curl -fs -m 2 "http://$registry/v2/" >/dev/null && break; sleep 1; done
  for v in "$version" "$next_version"; do
    digests=()
    for service in core-service api-gateway; do
      ref=$registry/asthor-$service:$v
      docker tag "$images-$service:$v" "$ref"
      # Podman's Docker API does not report the digest after a push: ask the registry there.
      if ! digest=$(push_image "$ref" 2>"$work/push.log"); then
        [[ $(docker version --format '{{range .Server.Components}}{{.Name}};{{end}}') == *Podman* ]]
        digest=$(curl -fsSI -m 10 -H 'Accept: application/vnd.oci.image.manifest.v1+json' \
          -H 'Accept: application/vnd.docker.distribution.manifest.v2+json' \
          "http://$registry/v2/asthor-$service/manifests/$v" |
          sed -n 's/^docker-content-digest: *\(sha256:[0-9a-f]*\).*/\1/Ip')
      fi
      digests+=("$digest")
      # So that the installer really has to download it by digest.
      docker rmi "$ref" >/dev/null
    done
    bash "$deploy/../.github/scripts/release-assets.sh" "$v" "$work/source" "$work/release/v$v" "${digests[@]}"
  done
)
publish_locally >"$work/publish.log" 2>&1 &
push_pid=$!

# At the same time, a second installation that uses the local images as they are, without digests.
local_port=$((port + 1))
while (exec 3<>"/dev/tcp/127.0.0.1/$local_port") 2>/dev/null; do local_port=$((local_port + 1)); done
env ASTHOR_DIR="$work/local" ASTHOR_PROJECT="$project-b" GATEWAY_PORT="$local_port" ASTHOR_SKIP_PULL=1 \
  ASTHOR_COMPOSE_FILE="$deploy/compose.yml" bash "$work/install-$version.sh" >"$work/local.out" 2>&1 &
local_pid=$!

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
# Installs from the fake Release, downloading the images by digest.
run_release() {
  local v=$1
  shift
  run "$v" ASTHOR_COMPOSE_FILE= ASTHOR_SKIP_PULL= PATH="$work/bin:$PATH" "$@"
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

mkdir -p "$work/altered/v$version"
cp "$deploy/compose.yml" "$work/altered/v$version/"
(cd "$work/altered/v$version" && sha256sum compose.yml >SHA256SUMS && echo "# altered" >>compose.yml)
sed "s|$work/release/|$work/altered/|" "$work/bin/curl" >"$work/altered/curl"
chmod +x "$work/altered/curl"
if rejected "$version" ASTHOR_COMPOSE_FILE= PATH="$work/altered:$PATH" && says "no coincide" && [[ ! -e $dir ]]; then
  ok "suma alterada: se detiene sin crear nada"; else fail "suma alterada"; fi

# A server of another architecture: a docker that only lies about that.
mkdir "$work/arm"
cat >"$work/arm/docker" <<FAKE
#!/usr/bin/env bash
[[ \$* == *Server.Arch* ]] && { echo arm64; exit 0; }
exec "$(command -v docker)" "\$@"
FAKE
chmod +x "$work/arm/docker"
if rejected "$version" PATH="$work/arm:$PATH" && says "'arm64'" && [[ ! -e $dir ]]; then
  ok "servidor arm64: se detiene sin crear nada"; else fail "arquitectura"; fi

# A Docker Engine of a given version: a docker that only lies about that.
mkdir "$work/engine"
cat >"$work/engine/docker" <<FAKE
#!/usr/bin/env bash
case \$* in
  *Server.Components*) echo 'Engine;containerd;' ;;
  *Server.Version*) echo "\$FAKE_ENGINE" ;;
  *Server.Arch*) echo amd64 ;;
  *) exec "$(command -v docker)" "\$@" ;;
esac
FAKE
chmod +x "$work/engine/docker"
if rejected "$version" PATH="$work/engine:$PATH" FAKE_ENGINE=27.5.1 && says "versión 28" && [[ ! -e $dir ]]; then
  ok "Docker Engine 27: se detiene sin crear nada"; else fail "Docker Engine 27"; fi
# 28 gets past the check and reaches the next one that stops: a folder with other files.
mkdir "$work/busy"
touch "$work/busy/file"
if rejected "$version" PATH="$work/engine:$PATH" FAKE_ENGINE=28.0.0 ASTHOR_DIR="$work/busy" &&
  says "ya tiene archivos"; then ok "Docker Engine 28: aceptado"; else fail "Docker Engine 28"; fi

# Folders that others could tamper with.
mkdir -m 775 "$work/shared"
chmod 775 "$work/shared"
if rejected "$version" ASTHOR_DIR="$work/shared" && says "pueden escribir" && [[ -z $(ls -A "$work/shared") ]]; then
  ok "carpeta escribible por el grupo: se detiene sin escribir"; else fail "carpeta escribible"; fi
if ((EUID != 0)); then
  if rejected "$version" ASTHOR_DIR=/usr && says "no pertenece"; then
    ok "carpeta de otro usuario: se detiene"; else fail "carpeta ajena"; fi
fi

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

if wait "$push_pid"; then ok "formato de Release con imágenes fijadas por digest"; else
  cp "$work/publish.log" "$work/out"
  cat "$work/push.log" >>"$work/out" 2>/dev/null
  fail "formato de Release"
  exit 1
fi
push_pid=
pinned() {
  local service
  for service in core-service api-gateway; do
    [[ $(docker inspect -f '{{.Config.Image}}' "$(container "$service")") == *"$registry/asthor-$service"*@sha256:* ]] ||
      return 1
  done
}

# Clean installation of the release format, into a folder that exists and is empty.
mkdir "$dir"
if run_release "$version" && health && pinned; then ok "instalación limpia por digest: health UP en 127.0.0.1"; else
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
# CHOWN, DAC_OVERRIDE, FOWNER, SETGID and SETUID, and nothing else.
check "db: solo las capacidades necesarias" \
  grep -qE '^CapBnd:\s+0+cb$' <<<"$(docker exec "$(container db)" grep CapBnd /proc/1/status)"
for service in core-service api-gateway; do
  check "$service: sistema de archivos de solo lectura" \
    test "$(docker inspect -f '{{.HostConfig.ReadonlyRootfs}}' "$(container "$service")")" = true
done

# Running again keeps data and password, and accepts the port held by the installation itself. Names
# that a previous installer used for its temporary files must not be followed.
echo "ALLOWED_HOSTS=extra.test" >>"$dir/.env"
echo keep >"$work/victim"
ln -s "$work/victim" "$dir/.env.new"
ln -s "$work/victim" "$dir/compose.yml.new"
if run_release "$version" GATEWAY_PORT= POSTGRES_PASSWORD=from-the-shell && health && has_asset && pinned &&
  [[ $(key_hash) == "$first_key" ]] && grep -qx 'ALLOWED_HOSTS=extra.test' "$dir/.env"; then
  ok "reinstalación por digest: conserva datos, clave, puerto y ajustes"; else fail "reinstalación"; fi
check "los temporales no siguen enlaces ni quedan en la carpeta" \
  test "$(<"$work/victim") $(find "$dir" -type f -name '*.??????' | wc -l)" = "keep 0"

if rejected "$version" ASTHOR_DIR="$work/other" ASTHOR_PROJECT="$project-c" && says "está ocupado" && [[ ! -e $work/other ]]; then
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
if run_release "$next_version" && health && has_asset && pinned && [[ $(key_hash) == "$first_key" ]] &&
  grep -qx "ASTHOR_VERSION=$next_version" "$dir/.env"; then
  ok "actualización por digest con .env restaurado: conserva datos y clave"; else fail "actualización"; fi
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

# The data survived a restart above: here it is enough that the printed commands work.
if printed Detener && ! health 2>/dev/null && printed "Volver a usar" &&
  [[ -n $(docker ps -q --filter "label=com.docker.compose.project=$project" --filter "label=com.docker.compose.service=api-gateway") ]]; then
  ok "los comandos que imprime el instalador funcionan desde otra carpeta"; else fail "comandos impresos"; fi

if wait "$local_pid" && grep -qF "está funcionando" "$work/local.out" &&
  [[ $(curl -fsS -m 10 "http://127.0.0.1:$local_port/actuator/health") == *'"status":"UP"'* ]]; then
  ok "instalación limpia con imágenes locales, sin digest"
else
  cp "$work/local.out" "$work/out"
  fail "instalación con imágenes locales"
fi
local_pid=
cat "$work/local.out" >>"$work/all-output"

password=$(sed -n 's/^POSTGRES_PASSWORD=//p' "$dir/.env")
docker compose -p "$project" logs >>"$work/all-output" 2>&1
# Read from stdin so the password does not appear in any process list.
if [[ -n $password ]] && ! grep -qF -f - "$work/all-output" <<<"$password"; then
  ok "la clave no aparece en la salida ni en los logs"; else fail "la clave aparece en la salida"; fi

docker stats --no-stream --format '{{.Name}}  {{.MemUsage}}' \
  "$(container db)" "$(container core-service)" "$(container api-gateway)" 2>/dev/null

echo "Duración: ${SECONDS}s"
exit "$failed"
