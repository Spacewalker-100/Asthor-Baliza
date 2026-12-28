# Asthor Baliza - Plataforma de gestión de infraestructura TI e incidentes

[Read in English](README.md)

![Java](https://img.shields.io/badge/Java-21-orange?style=flat-square&logo=openjdk)
![Spring Boot](https://img.shields.io/badge/Spring%20Boot-4.2-green?style=flat-square&logo=springboot)
![Docker](https://img.shields.io/badge/Docker-Containerized-blue?style=flat-square&logo=docker)
![Architecture](https://img.shields.io/badge/Architecture-Microservices-purple?style=flat-square)

**Asthor Baliza** es una plataforma basada en microservicios, en desarrollo activo, para el seguimiento de activos de infraestructura TI, la gestión de incidentes y las alertas operacionales automáticas.

Hoy ofrece una API de activos y una API de incidentes detrás de un gateway. **Todavía no hay inicio de sesión.** En [Planificado](#planificado) está lo que aún no existe.

Para usarla, sigue [Instalación](#instalación). Para cambiar el código, sigue [Desarrollo](#-desarrollo).

---

## 🏛️ Arquitectura

```text
[ Client / curl ]
        │
        ▼
[ api-gateway :8080 ]
        │
        ▼
[ core-service :8081 ]
        │
        ▼
[ Supabase: PostgreSQL ]
```

El diagrama muestra el entorno de desarrollo. Una instalación usa un contenedor de PostgreSQL 17 en vez de Supabase.

### Servicios principales

- `api-gateway`: punto de entrada. Enruta `/api/v1/assets/**` y `/api/v1/incidents/**` al core y registra las solicitudes. No permite ningún origen CORS.
- `core-service`: inventario de activos y gestión de incidentes.

## 🛠️ Tecnologías

- **Backend:** Java 21, Spring Boot 4.2, Spring Cloud Gateway 5, Spring Data JPA, Flyway, Lombok.
- **Base de datos:** Supabase (PostgreSQL 17) en desarrollo, PostgreSQL 17 en una instalación.
- **DevOps:** Docker, Docker Compose, compilaciones multietapa, GitHub Actions.
- **Pruebas:** JUnit 5. Las pruebas de integración del core usan Testcontainers con PostgreSQL 17.

## Instalación

> **Advertencia:** esta es una versión preliminar **sin inicio de sesión**. Cualquiera que llegue a la API puede leer y modificar los datos. Solo escucha en `127.0.0.1`. No la expongas a la red y usa solo datos de prueba.

> **Si una descarga responde `404`:** esa versión todavía no está publicada. Revisa las [versiones publicadas](https://github.com/Spacewalker-100/Asthor-Baliza/releases).

> **Imágenes privadas:** mientras los paquetes de GitHub Container Registry sean privados, ejecuta `docker login ghcr.io` antes de instalar (`sudo docker login ghcr.io` si instalas con `sudo`). Usa tu usuario de GitHub y, como contraseña, un token con el permiso `read:packages`.

### Requisitos

- Linux en `amd64`
- Docker Engine 28 o posterior con Docker Compose 2.20 o posterior
- `bash`, `curl` y `sha256sum`

No se necesita Java, la CLI de Supabase ni el código fuente.

### Descargar, verificar y ejecutar

```bash
mkdir -p asthor-baliza-download
cd asthor-baliza-download
curl -fsSLO https://github.com/Spacewalker-100/Asthor-Baliza/releases/download/v0.1.0-rc.1/install.sh
curl -fsSLO https://github.com/Spacewalker-100/Asthor-Baliza/releases/download/v0.1.0-rc.1/SHA256SUMS
sha256sum --ignore-missing -c SHA256SUMS && bash install.sh
```

Las sumas detectan descargas dañadas o incompletas. No protegen contra una Release reemplazada, porque vienen del mismo lugar.

El instalador descarga las imágenes, inicia la base de datos y los dos servicios, y espera a que estén listos. Después revisa el estado:

```bash
curl http://127.0.0.1:8080/actuator/health
```

### Otro puerto

El puerto por defecto es 8080. Para usar otro, ejecuta el instalador con `GATEWAY_PORT` y usa ese puerto en las URL. El instalador lo recuerda.

```bash
GATEWAY_PORT=8090 bash install.sh
```

### Con sudo

Si en tu equipo Docker exige `sudo`, ejecuta el instalador con él:

```bash
sudo bash install.sh
```

Para cambiar el puerto, usa `sudo GATEWAY_PORT=8090 bash install.sh`.

En ese caso se instala en `/opt/asthor-baliza`, donde solo puede entrar `root`. Para los comandos de más abajo, abre una consola de `root` con `sudo -i`, usa `/opt/asthor-baliza` en vez de `~/asthor-baliza` y sal con `exit`.

### Dónde queda instalado

La carpeta de instalación es `~/asthor-baliza`, o `/opt/asthor-baliza` si se ejecuta como `root`. Contiene `compose.yml` y `.env`. Los datos están en el volumen de Docker `asthor-baliza_db-data`, no en esa carpeta. Para usar otra carpeta, define `ASTHOR_DIR` cada vez que ejecutes el instalador. El instalador se detiene si la carpeta tiene otros archivos, por ejemplo un clon de este repositorio. La carpeta debe pertenecer al usuario que ejecuta el instalador y solo él puede escribir en ella.

**Guarda un respaldo privado de `.env`.** Contiene la clave de la base de datos. Si los datos existen y falta `.env`, el instalador se detiene sin cambiar nada.

### Respaldar la base de datos

Con los servicios en ejecución:

```bash
cd ~/asthor-baliza
(umask 077; docker compose exec -T db pg_dump -U postgres -Fc asthor > "asthor-$(date +%F-%H%M).dump")
```

Comprueba que el comando termine sin errores. Guarda el archivo y una copia de `.env` en otro lugar. El procedimiento de restauración todavía no está documentado.

### Actualizar

1. Respalda la base de datos.
2. Descarga los archivos de la versión nueva y ejecuta su instalador, como en [Descargar, verificar y ejecutar](#descargar-verificar-y-ejecutar), con la versión nueva en las URL.

Se conservan los datos, la clave y el puerto. Las migraciones de la base se aplican al arrancar la versión nueva.

**No se puede volver a una versión anterior.** La base ya quedó migrada y el instalador se niega a instalar una versión más antigua.

### Detener e iniciar

```bash
cd ~/asthor-baliza
docker compose stop
```

```bash
cd ~/asthor-baliza
docker compose start
```

Detener conserva los datos.

## 🚀 Desarrollo

### Requisitos previos

- Docker y Docker Compose
- CLI de Supabase
- JDK de Java 21 (solo para ejecutar pruebas o compilar fuera de Docker)

### Inicio rápido

Clona el repositorio:

```bash
git clone https://github.com/Spacewalker-100/asthor-baliza.git
cd asthor-baliza
```

Levanta todo (Supabase, core-service y api-gateway):

```bash
sudo ./scripts/dev-up.sh
```

Revisa el estado del gateway:

```bash
curl http://127.0.0.1:8080/actuator/health
```

Supabase Studio queda en http://127.0.0.1:54323 y el buzón de prueba en http://127.0.0.1:54324.

Detén todo, conservando los datos:

```bash
sudo ./scripts/dev-down.sh
```

### Configuración

Los valores por defecto apuntan al Supabase local. Para cambiarlos, copia `.env.example` a `.env`, que Git ignora.

> **Advertencia:** la API no tiene autenticación. Cualquiera que llegue a ella puede leer y modificar los datos. Mantenla en `127.0.0.1`, que es el valor por defecto, y usa solo datos de prueba. En Docker Compose solo el gateway publica un puerto.

### Esquema de la base de datos

Las migraciones de Flyway en `core-service/src/main/resources/db/migration` administran el esquema `asthor` y se aplican al arrancar el core. Nunca edites una migración aplicada; agrega una nueva.

`V2` agrega columnas de auditoría, asignación de incidentes e índices, y convierte las fechas existentes a `TIMESTAMPTZ`, interpretándolas como UTC.

## 📡 API

Todas las solicitudes pasan por el gateway en el puerto 8080. Los cuerpos son JSON. Las fechas van en ISO 8601, en UTC.

| Método | Ruta | Respuesta correcta |
|---|---|---|
| `POST` | `/api/v1/assets` | `201` con el activo |
| `GET` | `/api/v1/assets?page&size` | `200` con una página, ordenada por `id` |
| `GET` | `/api/v1/assets/{id}` | `200` con el activo |
| `PUT` | `/api/v1/assets/{id}` | `200` con el activo actualizado |
| `POST` | `/api/v1/assets/{id}/decommission` | `200` con el activo |
| `POST` | `/api/v1/incidents` | `201` con el incidente y un encabezado `Location` relativo |
| `GET` | `/api/v1/incidents?status&severity&assetId&assignee&page&size&sort` | `200` con una página |
| `GET` | `/api/v1/incidents/{id}` | `200` con el incidente |
| `PUT` | `/api/v1/incidents/{id}/assignee` | `200` con el incidente |
| `PUT` | `/api/v1/incidents/{id}/status` | `200` con el incidente |
| `GET` | `/actuator/health` | Estado del gateway |

Nada se borra físicamente.

### Páginas

Los listados devuelven una página. `page` empieza en 0 (por defecto 0, máximo 21474836). `size` va de 1 a 100 (por defecto 20).

```json
{"content": [], "page": 0, "size": 20, "totalElements": 0, "totalPages": 0}
```

### Activos

| Campo | Obligatorio | Valores |
|---|---|---|
| `name` | sí | no vacío, hasta 255 caracteres |
| `type` | sí | `SERVER`, `WORKSTATION`, `DATABASE`, `NETWORK_DEVICE`, `FIREWALL`, `APPLICATION`, `CLOUD_RESOURCE`, `OTHER` |
| `status` | sí | `ACTIVE`, `INACTIVE`, `UNDER_MAINTENANCE`, `COMPROMISED` |
| `ipAddress` | no | texto de hasta 255 caracteres; no se valida el formato |

El servidor define `id`, `createdAt` y `updatedAt`.

```bash
curl -i -X POST http://127.0.0.1:8080/api/v1/assets \
  -H 'Content-Type: application/json' \
  -d '{"name":"demo-server-01","type":"SERVER","status":"ACTIVE","ipAddress":"192.0.2.10"}'
```

```json
{
  "id": 1,
  "name": "demo-server-01",
  "type": "SERVER",
  "ipAddress": "192.0.2.10",
  "status": "ACTIVE",
  "createdAt": "2026-01-15T10:30:00Z",
  "updatedAt": "2026-01-15T10:30:00Z"
}
```

Los ejemplos siguientes suponen `id` 1. Usa los que te devuelva la API.

```bash
curl 'http://127.0.0.1:8080/api/v1/assets?page=0&size=20'
```

`PUT` reemplaza todos los campos: si omites `ipAddress`, queda vacío.

```bash
curl -X PUT http://127.0.0.1:8080/api/v1/assets/1 \
  -H 'Content-Type: application/json' \
  -d '{"name":"demo-server-01","type":"SERVER","status":"UNDER_MAINTENANCE","ipAddress":"192.0.2.10"}'
```

Dar de baja deja `status` en `DECOMMISSIONED`. No se puede deshacer por la API, y el activo ya no se puede editar ni recibir incidentes. Se rechaza mientras el activo tenga incidentes `OPEN` o `IN_PROGRESS`.

```bash
curl -X POST http://127.0.0.1:8080/api/v1/assets/1/decommission
```

### Incidentes

| Campo | Obligatorio | Valores |
|---|---|---|
| `title` | sí | no vacío, hasta 255 caracteres |
| `severity` | sí | `LOW`, `MEDIUM`, `HIGH`, `CRITICAL` |
| `description` | no | hasta 5000 caracteres |
| `assetId` | no | id de un activo que no esté dado de baja |

Un incidente nuevo siempre queda `OPEN`; si envías `status` al crearlo, se ignora.

```bash
curl -i -X POST http://127.0.0.1:8080/api/v1/incidents \
  -H 'Content-Type: application/json' \
  -d '{"title":"Demo high CPU","severity":"HIGH","assetId":1}'
```

La respuesta trae `Location: /api/v1/incidents/1` y este cuerpo:

```json
{
  "id": 1,
  "title": "Demo high CPU",
  "description": null,
  "severity": "HIGH",
  "status": "OPEN",
  "assignee": null,
  "assetId": 1,
  "createdAt": "2026-01-15T11:00:00Z",
  "updatedAt": "2026-01-15T11:00:00Z",
  "slaDueDate": null,
  "resolvedAt": null,
  "closedAt": null
}
```

`slaDueDate` siempre es `null`: el cálculo del SLA todavía no está implementado.

Los filtros del listado son opcionales y se combinan con "y". `assignee` busca coincidencia exacta. `sort` es `createdAt,desc` (por defecto) o `createdAt,asc`.

```bash
curl 'http://127.0.0.1:8080/api/v1/incidents?status=OPEN&severity=HIGH&assetId=1&sort=createdAt,asc'
```

```bash
curl http://127.0.0.1:8080/api/v1/incidents/1
```

Asigna o reasigna, solo mientras esté `OPEN` o `IN_PROGRESS`. `assignee` es texto libre no vacío de hasta 100 caracteres.

```bash
curl -X PUT http://127.0.0.1:8080/api/v1/incidents/1/assignee \
  -H 'Content-Type: application/json' \
  -d '{"assignee":"demo-technician"}'
```

Cambia el estado:

```bash
curl -X PUT http://127.0.0.1:8080/api/v1/incidents/1/status \
  -H 'Content-Type: application/json' \
  -d '{"status":"IN_PROGRESS"}'
```

| Desde | Puede pasar a |
|---|---|
| `OPEN` | `IN_PROGRESS` |
| `IN_PROGRESS` | `RESOLVED` |
| `RESOLVED` | `CLOSED`, o `IN_PROGRESS` (reabrir) |
| `CLOSED` | ninguno |

Cualquier otro cambio, incluido el mismo estado, se rechaza. `RESOLVED` fija `resolvedAt`, `CLOSED` fija `closedAt` y reabrir borra `resolvedAt`. Un incidente no se puede reabrir si su activo está dado de baja, pero sí cerrar.

Dos cambios simultáneos sobre el mismo incidente no se pisan: el segundo recibe `409 CONCURRENT_MODIFICATION`. Vuelve a consultarlo y reintenta.

### Errores

Los errores del core, y las solicitudes que rechaza el gateway, son `application/problem+json` con un `code` estable. Los errores de validación incluyen además `errors`.

```bash
curl -i -X POST http://127.0.0.1:8080/api/v1/incidents \
  -H 'Content-Type: application/json' \
  -d '{"severity":"HIGH"}'
```

```json
{
  "type": "about:blank",
  "title": "Bad Request",
  "status": 400,
  "detail": "Validation failed",
  "instance": "/api/v1/incidents",
  "code": "VALIDATION_ERROR",
  "errors": [{"field": "title", "message": "Title is mandatory"}]
}
```

| HTTP | `code` | Cuándo |
|---|---|---|
| `400` | `VALIDATION_ERROR` | Campo, ruta o parámetro de consulta inválido, incluido `DECOMMISSIONED` en el cuerpo de un activo |
| `400` | `MALFORMED_REQUEST` | JSON ilegible, valor de enumeración desconocido o numérico, o `assetId` inválido en el cuerpo |
| `403` | `FORBIDDEN_ORIGIN` | Gateway: escritura enviada por una página web de otro sitio |
| `403` | `INVALID_HOST` | Gateway: encabezado `Host` desconocido |
| `404` | `ASSET_NOT_FOUND`, `INCIDENT_NOT_FOUND` | El id no existe |
| `404` | `RESOURCE_NOT_FOUND` | Ruta desconocida bajo un prefijo enrutado |
| `405` | `METHOD_NOT_ALLOWED` | Por ejemplo, `DELETE` |
| `409` | `ASSET_DECOMMISSIONED` | La operación necesita un activo que no esté dado de baja |
| `409` | `ASSET_HAS_ACTIVE_INCIDENTS` | Baja con incidentes `OPEN` o `IN_PROGRESS` |
| `409` | `INVALID_STATUS_TRANSITION` | Cambio de estado no permitido |
| `409` | `INCIDENT_NOT_ASSIGNABLE` | El incidente está `RESOLVED` o `CLOSED` |
| `409` | `CONCURRENT_MODIFICATION` | Otra solicitud modificó antes el incidente, o mantuvo el registro bloqueado más de 5 segundos |
| `413` | `PAYLOAD_TOO_LARGE` | Gateway: cuerpo de más de 64 KB |
| `415` | `UNSUPPORTED_MEDIA_TYPE` | El cuerpo no es JSON |
| `500` | `INTERNAL_ERROR` | Error inesperado; el detalle queda solo en el log del servidor |

Los demás errores `4xx` usan el nombre del estado HTTP, como `NOT_ACCEPTABLE`. Los demás errores que produce el gateway, por ejemplo con el core caído, todavía no siguen este formato.

## 🧪 Pruebas

Ejecuta las pruebas de cada servicio. Se pueden correr en paralelo.

```bash
cd api-gateway
sh ./mvnw -B test
```

```bash
cd core-service
sh ./mvnw -B test
```

`test` no necesita Docker. En `core-service`, `sh ./mvnw -B verify` ejecuta además las pruebas de integración (`*IT`) contra PostgreSQL 17. Necesita un motor de contenedores y falla sin él. La CI ejecuta `verify` en los dos servicios y es la verificación oficial.

Para revisar todo en tu equipo, ejecuta esto desde la raíz del repositorio:

```bash
bash .claude/skills/verificar-asthor/scripts/verificar.sh
```

Con Podman instalado, corre las pruebas de integración en contenedores sin privilegios, sin `sudo`. Sin Podman, las omite y lo avisa. También valida Compose y los scripts y, si el entorno está en ejecución, hace solicitudes de solo lectura a través del gateway. Agrega `--sin-entorno` para omitirlas.

## ⚙️ Integración continua

[GitHub Actions](.github/workflows/ci.yml) se ejecuta en los pull requests y en los push a `Dev`, `QA` y `Master`. Compila y prueba los dos servicios, busca secretos en el historial de Git, valida la versión del changelog y analiza las dos imágenes Docker en busca de vulnerabilidades críticas y altas con corrección disponible. [Dependabot](.github/dependabot.yml) revisa las dependencias cada semana, y un [análisis semanal](.github/workflows/security-weekly.yml) reconstruye y revisa las imágenes aunque no haya cambios, y revisa también las de la última versión publicada. Los hallazgos de la imagen oficial de PostgreSQL se informan sin bloquear. GitHub CodeQL analiza el código.

Un pull request hacia `Master` con una versión en [CHANGELOG.md](CHANGELOG.md) además prueba la instalación con las imágenes analizadas. Un push a `Master` con una versión nueva repite esa prueba y, si todo pasa, publica esas imágenes en GitHub Container Registry y crea una Release de GitHub que las fija por su huella. Publicar no despliega nada.

## 🩺 Problemas frecuentes

Instalación:

- **El instalador dice que el puerto está ocupado:** ejecútalo con otro `GATEWAY_PORT`.
- **El instalador dice que la carpeta ya tiene archivos:** define `ASTHOR_DIR` con una carpeta vacía o nueva.
- **El instalador pide Docker Engine 28:** actualiza Docker Engine. Las versiones anteriores podían exponer a la red local los puertos publicados en `127.0.0.1`.
- **El instalador dice que otros usuarios pueden escribir en la carpeta:** ejecuta el comando `chmod` que muestra el mensaje.
- **El instalador dice que Docker no es `amd64`:** las imágenes solo se publican para `amd64`. Usa otro equipo.
- **La API responde `500` justo después de `docker compose start`:** espera unos segundos. El core tarda más que el gateway en iniciar.
- **El instalador dice que tu usuario no puede usar Docker:** ejecútalo con `sudo`.
- **La descarga de imágenes responde `denied` o `unauthorized`:** ejecuta `docker login ghcr.io`, con `sudo` si instalas con `sudo`.
- **El instalador dice que hay datos pero falta `.env`:** sigue las opciones del mensaje. No borres el volumen: contiene tus datos.
- **Los servicios no quedan listos:** ejecuta `docker compose logs --tail 50` en la carpeta de instalación, corrige el problema y vuelve a ejecutar el instalador.

Desarrollo:

- **Compose avisa que falta la red `asthor-local`:** inicia con `scripts/dev-up.sh`, que la crea.
- **`dev-up.sh` avisa que `asthor-local` no limita los puertos publicados a `127.0.0.1`:** ejecuta los dos comandos que muestra el mensaje de error y luego vuelve a ejecutar `dev-up.sh`.
- **La API no coincide con este README después de traer cambios:** los contenedores ejecutan la compilación anterior. Vuelve a ejecutar `sudo ./scripts/dev-up.sh`.
- **`sh ./mvnw -B verify` falla sin Docker:** usa el script de verificación con Podman o confía en la CI.

Ambos:

- **Una página web no puede llamar a la API:** es lo esperado. No se permite ningún origen CORS y las escrituras desde otros sitios reciben `403`.
- **El gateway responde `INVALID_HOST`:** por defecto solo acepta `127.0.0.1` y `localhost`. Para permitir otros nombres, define `ALLOWED_HOSTS` en `.env` y vuelve a levantar los servicios. En una instalación los nombres se suman a los de por defecto. En desarrollo los reemplazan, así que mantén `127.0.0.1,localhost` en la lista.

## Planificado

Nada de lo siguiente está disponible todavía:

- Validación de JWT (Supabase Auth) en el gateway y en el core
- Roles
- Límite de solicitudes
- Cálculo y monitoreo del SLA
- Avisos de SLA por correo, antes y después del vencimiento
- Frontend
- Carga de activos desde CSV
- Observabilidad opcional con Prometheus, Loki y Grafana
