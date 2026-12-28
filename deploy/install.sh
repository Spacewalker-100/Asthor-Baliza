#!/usr/bin/env bash
# Installs or updates Asthor Baliza with Docker Compose. It never deletes data, never prints the
# database password and never calls sudo.
#
# Trust: compose.yml is downloaded over HTTPS from the GitHub Release of this same version and checked
# against the SHA256SUMS of that Release. The check catches truncated or mismatched files; it does not
# protect against someone able to replace the files of the Release, because the sums come from the same
# place. The trust anchor is HTTPS plus control of the repository. Verify this script against
# SHA256SUMS before running it.
#
# Environment:
#   ASTHOR_DIR           installation folder (default: ~/asthor-baliza, or /opt/asthor-baliza as root)
#   ASTHOR_PROJECT       Compose project name (default: asthor-baliza)
#   GATEWAY_PORT         port on 127.0.0.1 (default: 8080)
# Testing only, to try an unpublished build:
#   ASTHOR_COMPOSE_FILE  use this local compose.yml instead of downloading it (no checksum)
#   ASTHOR_SKIP_PULL=1   use the images already present instead of downloading them
set -euo pipefail

# The release workflow replaces this line with the published version.
VERSION="@VERSION@"

RELEASES=https://github.com/Spacewalker-100/Asthor-Baliza/releases/download
staging=

say() { printf '%s\n' "$*"; }
die() {
  printf 'Error: %s\n' "$1" >&2
  shift
  if (($#)); then printf '  %s\n' "$@" >&2; fi
  exit 1
}

cleanup() {
  if [[ -n $staging ]]; then rm -rf -- "$staging"; fi
}

check_requirements() {
  command -v docker >/dev/null 2>&1 ||
    die "no se encontró Docker." "Instala Docker Engine con el plugin Docker Compose y vuelve a ejecutar."

  local version major minor error
  version=$(docker compose version --short 2>/dev/null) ||
    die "falta Docker Compose." "Instala el plugin 'docker compose' (paquete docker-compose-plugin o docker-compose)."
  version=${version#v}
  IFS=. read -r major minor _ <<<"$version"
  if ! ((major > 2 || (major == 2 && ${minor%%[!0-9]*} >= 20))); then
    die "Docker Compose $version es muy antiguo." "Actualízalo a la versión 2.20 o posterior."
  fi

  if ! error=$(docker info 2>&1 >/dev/null); then
    if [[ $error == *"permission denied"* ]]; then
      die "tu usuario no tiene permiso para usar Docker." \
        "Ejecuta el instalador con sudo, o agrega tu usuario al grupo docker (equivale a darle acceso de administrador)."
    fi
    die "Docker no responde." "Inicia el servicio, por ejemplo: sudo systemctl start docker"
  fi

  local tool
  for tool in sha256sum od awk sed sort mktemp; do
    command -v "$tool" >/dev/null 2>&1 || die "falta el comando '$tool'." "Instálalo y vuelve a ejecutar."
  done
}

# Images are only published for amd64. The server is what matters: it may not be this machine.
# The second form is for Podman used directly as 'docker', which reports no server in 'version'.
check_architecture() {
  local arch
  arch=$(docker version --format '{{.Server.Arch}}' 2>/dev/null) ||
    arch=$(docker info --format '{{.Host.Arch}}' 2>/dev/null) || arch=
  [[ $arch == amd64 ]] ||
    die "la arquitectura del servidor de Docker es '${arch:-desconocida}', y solo se publican imágenes amd64." \
      "Instala en un equipo Linux amd64 (x86_64). No se instaló nada."
}

# Never write among other files, such as a clone of the repository, where compose.yml would take
# precedence over docker-compose.yml. A .env with ASTHOR_PROJECT marks a folder as an installation.
check_folder() {
  [[ -e $1 ]] || return 0
  if [[ -f $1/.env ]] && grep -q '^ASTHOR_PROJECT=.' "$1/.env" 2>/dev/null; then return 0; fi
  local contents
  contents=$(ls -A -- "$1" 2>/dev/null) ||
    die "no se puede leer la carpeta $1." "Usa otra carpeta con ASTHOR_DIR. No se modificó nada."
  [[ -z $contents ]] ||
    die "$1 ya tiene archivos y no es una instalación de Asthor Baliza." \
      "No se modificó nada. Instala en una carpeta vacía o nueva, por ejemplo: ASTHOR_DIR=/ruta/nueva bash install.sh"
}

# Last value of a key in an env file.
env_value() {
  sed -n "s/^$2=//p" "$1" | tail -n 1
}

# Replaces a key in an env file, or appends it, keeping every other line.
set_env_value() {
  awk -v key="$2" -v value="$3" '
    index($0, key "=") == 1 { if (!done) print key "=" value; done = 1; next }
    { print }
    END { if (!done) print key "=" value }
  ' "$1" >"$1.tmp"
  mv -- "$1.tmp" "$1"
}

fetch() {
  curl -fsSL --proto '=https' --tlsv1.2 -o "$2" "$1" ||
    die "no se pudo descargar $1" "Revisa la conexión a Internet y que la versión $VERSION esté publicada."
}

fetch_compose() {
  if [[ -n ${ASTHOR_COMPOSE_FILE:-} ]]; then
    say "AVISO (modo de prueba): se usa $ASTHOR_COMPOSE_FILE sin verificar su suma."
    cp -- "$ASTHOR_COMPOSE_FILE" "$staging/compose.yml" || die "no se pudo leer $ASTHOR_COMPOSE_FILE"
    return
  fi
  command -v curl >/dev/null 2>&1 || die "falta el comando 'curl'." "Instálalo y vuelve a ejecutar."
  fetch "$RELEASES/v$VERSION/compose.yml" "$staging/compose.yml"
  fetch "$RELEASES/v$VERSION/SHA256SUMS" "$staging/SHA256SUMS"

  local expected actual
  expected=$(awk '$2 == "compose.yml" || $2 == "*compose.yml" { print $1 }' "$staging/SHA256SUMS")
  actual=$(sha256sum "$staging/compose.yml")
  [[ $expected =~ ^[0-9a-f]{64}$ && ${actual%% *} == "$expected" ]] ||
    die "la suma SHA-256 de compose.yml no coincide con la publicada." \
      "No se instaló nada. Vuelve a intentarlo; si se repite, repórtalo en el repositorio del proyecto."
}

# 0 if version $1 is older than $2. '~' makes sort place X.Y.Z-rc.N before X.Y.Z.
older_than() {
  [[ $1 != "$2" && $(printf '%s\n' "${1/-/\~}" "${2/-/\~}" | sort -V | head -n 1) == "${1/-/\~}" ]]
}

main() {
  [[ $VERSION =~ ^[0-9]+\.[0-9]+\.[0-9]+(-rc\.[0-9]+)?$ ]] ||
    die "este instalador no pertenece a una versión publicada." "Descarga install.sh desde una Release del proyecto."

  check_requirements
  check_architecture

  local dir default_dir
  if ((EUID == 0)); then default_dir=/opt/asthor-baliza; else default_dir=${HOME:?}/asthor-baliza; fi
  dir=${ASTHOR_DIR:-$default_dir}
  [[ $dir == /* ]] || dir=$PWD/$dir
  local env_file=$dir/.env

  local project=${ASTHOR_PROJECT:-} port=${GATEWAY_PORT:-}
  local stored_project='' installed_version=''
  if [[ -e $env_file ]]; then
    [[ -r $env_file && -w $env_file ]] ||
      die "no puedes leer o modificar $env_file." "Ejecuta el instalador con el mismo usuario que instaló."
    check_folder "$dir"
    [[ -n $(env_value "$env_file" POSTGRES_PASSWORD) ]] ||
      die "$env_file no tiene POSTGRES_PASSWORD." "Restaura el archivo original. No se modificó nada."
    stored_project=$(env_value "$env_file" ASTHOR_PROJECT)
    installed_version=$(env_value "$env_file" ASTHOR_VERSION)
    [[ -n $port ]] || port=$(env_value "$env_file" GATEWAY_PORT)
    [[ -z $project || -z $stored_project || $project == "$stored_project" ]] ||
      die "la carpeta $dir pertenece a la instalación '$stored_project', no a '$project'." "Usa otra carpeta con ASTHOR_DIR."
  fi
  project=${project:-${stored_project:-asthor-baliza}}
  port=${port:-8080}

  [[ $project =~ ^[a-z0-9][a-z0-9_-]*$ ]] ||
    die "ASTHOR_PROJECT inválido: '$project'." "Usa minúsculas, números, guiones y guiones bajos."
  [[ $port =~ ^[1-9][0-9]{0,4}$ && $port -le 65535 ]] ||
    die "GATEWAY_PORT inválido: '$port'." "Usa un número entre 1 y 65535."
  if [[ -n $installed_version ]] && older_than "$VERSION" "$installed_version"; then
    die "ya está instalada la versión $installed_version, más nueva que $VERSION." \
      "Volver atrás no está soportado porque la base ya fue migrada. No se modificó nada."
  fi

  # A new password cannot open an existing database: stop before writing anything.
  local volume=${project}_db-data volumes
  volumes=$(docker volume ls -q) || die "no se pudieron consultar los volúmenes de Docker."
  if [[ ! -e $env_file ]] && grep -qxF -- "$volume" <<<"$volumes"; then
    die "existen datos de una instalación anterior (volumen $volume) pero falta $env_file." \
      "No se modificó nada. Para seguir, elige una opción:" \
      "1. Si instalaste en otra carpeta o con otro usuario: repite con ASTHOR_DIR=/ruta/de/esa/carpeta." \
      "2. Si tienes un respaldo del archivo .env: cópialo a $env_file y vuelve a ejecutar." \
      "3. Para una instalación vacía que no toque esos datos: usa otro ASTHOR_PROJECT y otro ASTHOR_DIR." \
      "No borres el volumen: contiene tu información."
  fi
  # After the volume check, whose message matters more when the data exists.
  check_folder "$dir"

  umask 077
  staging=$(mktemp -d)
  trap cleanup EXIT
  fetch_compose

  if [[ -e $env_file ]]; then
    cp -- "$env_file" "$staging/.env"
  else
    local password
    password=$(od -An -N32 -tx1 /dev/urandom | tr -d ' \n')
    [[ ${#password} -eq 64 ]] || die "no se pudo generar la clave de la base."
    cat >"$staging/.env" <<ENV
# Asthor Baliza. Contains the database password: keep a private backup and never share it.
POSTGRES_PASSWORD=$password
# Extra Host names and browser origins accepted by the gateway, comma separated.
ALLOWED_HOSTS=
ALLOWED_ORIGINS=
ENV
  fi
  set_env_value "$staging/.env" ASTHOR_PROJECT "$project"
  set_env_value "$staging/.env" ASTHOR_VERSION "$VERSION"
  set_env_value "$staging/.env" GATEWAY_PORT "$port"

  # Variables of the calling shell would take precedence over .env.
  unset POSTGRES_PASSWORD ASTHOR_PROJECT ASTHOR_VERSION GATEWAY_PORT ALLOWED_HOSTS ALLOWED_ORIGINS \
    COMPOSE_FILE COMPOSE_PROJECT_NAME COMPOSE_PROFILES COMPOSE_ENV_FILES

  local staged=(docker compose --project-directory "$staging" -p "$project" -f "$staging/compose.yml" --env-file "$staging/.env")

  # The port may be taken by this same installation, which is fine.
  if [[ $("${staged[@]}" port api-gateway 8080 2>/dev/null || true) != "127.0.0.1:$port" ]] &&
    (exec 3<>"/dev/tcp/127.0.0.1/$port") 2>/dev/null; then
    die "el puerto $port de 127.0.0.1 está ocupado." \
      "Libéralo o elige otro, por ejemplo: GATEWAY_PORT=8090 bash install.sh"
  fi

  # Download before touching the installation: a failure here leaves it as it was.
  if [[ ${ASTHOR_SKIP_PULL:-} != 1 ]]; then
    say "Descargando las imágenes de la versión $VERSION..."
    "${staged[@]}" pull ||
      die "no se pudieron descargar las imágenes." \
        "Revisa la conexión. Si el registro responde 'denied' o 'unauthorized', inicia sesión con: docker login ghcr.io"
  fi

  mkdir -p -- "$dir"
  # Through temporary files in the same folder, so an interruption never leaves a partial file.
  cp -- "$staging/.env" "$env_file.new"
  chmod 600 "$env_file.new"
  mv -- "$env_file.new" "$env_file"
  cp -- "$staging/compose.yml" "$dir/compose.yml.new"
  mv -- "$dir/compose.yml.new" "$dir/compose.yml"

  local hint='docker compose -f'
  if ((EUID == 0)) && command -v sudo >/dev/null 2>&1; then hint="sudo $hint"; fi
  hint+=" $(printf '%q' "$dir/compose.yml")"

  local compose=(docker compose --project-directory "$dir" -p "$project" -f "$dir/compose.yml" --env-file "$env_file")
  local up=(up -d --wait --wait-timeout 300 --no-build --remove-orphans)
  if [[ ${ASTHOR_SKIP_PULL:-} == 1 ]]; then up+=(--pull never); fi

  say "Iniciando Asthor Baliza $VERSION (puede tardar un par de minutos)..."
  "${compose[@]}" "${up[@]}" ||
    die "los servicios no quedaron listos. Tus datos y tu clave se conservan." \
      "Revisa los registros con: $hint logs --tail 50" \
      "Corrige el problema y vuelve a ejecutar el instalador."

  say ""
  say "Asthor Baliza $VERSION está funcionando."
  say "  API:           http://127.0.0.1:$port/actuator/health"
  say "  Instalación:   $dir (respalda su archivo .env)"
  say "  Detener:       $hint stop"
  say "  Volver a usar: $hint start"
  say "Aún no hay inicio de sesión: no expongas este puerto a otros equipos."
}

main "$@"
