# Asthor Baliza - IT Infrastructure & Incident Management Platform

[Leer en español](README.es.md)

![Java](https://img.shields.io/badge/Java-21-orange?style=flat-square&logo=openjdk)
![Spring Boot](https://img.shields.io/badge/Spring%20Boot-4.2-green?style=flat-square&logo=springboot)
![Docker](https://img.shields.io/badge/Docker-Containerized-blue?style=flat-square&logo=docker)
![Architecture](https://img.shields.io/badge/Architecture-Microservices-purple?style=flat-square)

**Asthor Baliza** is a microservices-based platform, in active development, for IT infrastructure asset tracking, incident management and automated operational alerting.

Today it offers an asset API and an incident API behind an API gateway. **There is no login yet.** See [Planned](#planned) for what does not exist yet.

To use it, follow [Install](#install). To change the code, follow [Development](#-development).

---

## 🏛️ Architecture Overview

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

The diagram shows the development environment. An installation uses a plain PostgreSQL 17 container instead of Supabase.

### Key Services

- `api-gateway`: entry point. Routes `/api/v1/assets/**` and `/api/v1/incidents/**` to the core service and logs requests. No CORS origins are allowed.
- `core-service`: asset inventory and incident management.

## 🛠️ Tech Stack

- **Backend:** Java 21, Spring Boot 4.2, Spring Cloud Gateway 5, Spring Data JPA, Flyway, Lombok.
- **Database:** Supabase (PostgreSQL 17) in development, PostgreSQL 17 in an installation.
- **DevOps:** Docker, Docker Compose, multi-stage builds, GitHub Actions.
- **Testing:** JUnit 5. Core service integration tests use Testcontainers with PostgreSQL 17.

## Install

> **Warning:** this is a preliminary version with **no login**. Anyone who can reach the API can read and change the data. It listens only on `127.0.0.1`. Do not expose it to a network, and use test data only.

> **If a download answers `404`:** that version is not published yet. See the [releases](https://github.com/Spacewalker-100/Asthor-Baliza/releases).

> **Private images:** while the packages in GitHub Container Registry are private, run `docker login ghcr.io` before installing (`sudo docker login ghcr.io` if you install with `sudo`). Use your GitHub user and, as password, a token with the `read:packages` scope.

### Requirements

- Linux on `amd64`
- Docker Engine 28 or later with Docker Compose 2.20 or later
- `bash`, `curl` and `sha256sum`

Java, the Supabase CLI and the source code are not needed.

### Download, verify and run

```bash
mkdir -p asthor-baliza-download
cd asthor-baliza-download
curl -fsSLO https://github.com/Spacewalker-100/Asthor-Baliza/releases/download/v0.1.0-rc.1/install.sh
curl -fsSLO https://github.com/Spacewalker-100/Asthor-Baliza/releases/download/v0.1.0-rc.1/SHA256SUMS
sha256sum --ignore-missing -c SHA256SUMS && bash install.sh
```

The checksums detect damaged or incomplete downloads. They do not protect against a replaced release, because they come from the same place.

The installer downloads the images, starts the database and both services, and waits until they are ready. Then check the health:

```bash
curl http://127.0.0.1:8080/actuator/health
```

### Another port

The default port is 8080. To use another one, run the installer with `GATEWAY_PORT`, and use that port in the URLs. The installer remembers it.

```bash
GATEWAY_PORT=8090 bash install.sh
```

### With sudo

If Docker requires `sudo` on your machine, run the installer with it:

```bash
sudo bash install.sh
```

To change the port, use `sudo GATEWAY_PORT=8090 bash install.sh`.

It then installs in `/opt/asthor-baliza`, which only `root` can enter. For the commands below, open a root shell with `sudo -i`, use `/opt/asthor-baliza` instead of `~/asthor-baliza`, and leave with `exit`.

### Where it is installed

The installation folder is `~/asthor-baliza`, or `/opt/asthor-baliza` when run as `root`. It holds `compose.yml` and `.env`. The data is in the Docker volume `asthor-baliza_db-data`, not in that folder. To use another folder, set `ASTHOR_DIR` every time you run the installer. The installer stops if the folder holds other files, such as a clone of this repository. The folder must belong to the user who runs the installer, and only that user may write in it.

**Keep a private backup of `.env`.** It holds the database password. If the data exists and `.env` is missing, the installer stops without changing anything.

### Back up the database

With the services running:

```bash
cd ~/asthor-baliza
(umask 077; docker compose exec -T db pg_dump -U postgres -Fc asthor > "asthor-$(date +%F-%H%M).dump")
```

Check that the command ends without errors. Keep the file and a copy of `.env` somewhere else. A restore procedure is not documented yet.

### Update

1. Back up the database.
2. Download the files of the new version and run its installer, as in [Download, verify and run](#download-verify-and-run), with the new version in the URLs.

The data, the password and the port are kept. Database migrations run when the new version starts.

**You cannot go back to an earlier version.** The database is already migrated, and the installer refuses to install an older version.

### Stop and start

```bash
cd ~/asthor-baliza
docker compose stop
```

```bash
cd ~/asthor-baliza
docker compose start
```

Stopping keeps the data.

## 🚀 Development

### Prerequisites

- Docker and Docker Compose
- Supabase CLI
- Java 21 JDK (only to run tests or build outside Docker)

### Quick Start

Clone the repository:

```bash
git clone https://github.com/Spacewalker-100/asthor-baliza.git
cd asthor-baliza
```

Start everything (Supabase, core-service and api-gateway):

```bash
sudo ./scripts/dev-up.sh
```

Check the gateway health:

```bash
curl http://127.0.0.1:8080/actuator/health
```

Supabase Studio runs at http://127.0.0.1:54323 and the test mailbox at http://127.0.0.1:54324.

Stop everything, keeping the data:

```bash
sudo ./scripts/dev-down.sh
```

### Configuration

The defaults target the local Supabase. To override them, copy `.env.example` to `.env`, which Git ignores.

> **Warning:** the API has no authentication. Anyone who can reach it can read and change the data. Keep it on `127.0.0.1`, which is the default, and use test data only. Only the gateway publishes a port in Docker Compose.

### Database Schema

Flyway migrations in `core-service/src/main/resources/db/migration` manage the `asthor` schema and run when the core service starts. Never edit an applied migration; add a new one.

`V2` adds audit columns, incident assignment and indexes, and converts existing timestamps to `TIMESTAMPTZ`, reading them as UTC.

## 📡 API

All requests go through the gateway on port 8080. Bodies are JSON. Dates are ISO 8601 in UTC.

| Method | Path | Success |
|---|---|---|
| `POST` | `/api/v1/assets` | `201` with the asset |
| `GET` | `/api/v1/assets?page&size` | `200` with a page, ordered by `id` |
| `GET` | `/api/v1/assets/{id}` | `200` with the asset |
| `PUT` | `/api/v1/assets/{id}` | `200` with the updated asset |
| `POST` | `/api/v1/assets/{id}/decommission` | `200` with the asset |
| `POST` | `/api/v1/incidents` | `201` with the incident and a relative `Location` header |
| `GET` | `/api/v1/incidents?status&severity&assetId&assignee&page&size&sort` | `200` with a page |
| `GET` | `/api/v1/incidents/{id}` | `200` with the incident |
| `PUT` | `/api/v1/incidents/{id}/assignee` | `200` with the incident |
| `PUT` | `/api/v1/incidents/{id}/status` | `200` with the incident |
| `GET` | `/actuator/health` | Gateway health |

Nothing is physically deleted.

### Pages

Lists return a page. `page` starts at 0 (default 0, maximum 21474836). `size` goes from 1 to 100 (default 20).

```json
{"content": [], "page": 0, "size": 20, "totalElements": 0, "totalPages": 0}
```

### Assets

| Field | Required | Values |
|---|---|---|
| `name` | yes | non-blank, up to 255 characters |
| `type` | yes | `SERVER`, `WORKSTATION`, `DATABASE`, `NETWORK_DEVICE`, `FIREWALL`, `APPLICATION`, `CLOUD_RESOURCE`, `OTHER` |
| `status` | yes | `ACTIVE`, `INACTIVE`, `UNDER_MAINTENANCE`, `COMPROMISED` |
| `ipAddress` | no | text up to 255 characters; the format is not checked |

The server sets `id`, `createdAt` and `updatedAt`.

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

The examples below assume `id` 1. Use the ids returned to you.

```bash
curl 'http://127.0.0.1:8080/api/v1/assets?page=0&size=20'
```

`PUT` replaces all the fields: an omitted `ipAddress` is cleared.

```bash
curl -X PUT http://127.0.0.1:8080/api/v1/assets/1 \
  -H 'Content-Type: application/json' \
  -d '{"name":"demo-server-01","type":"SERVER","status":"UNDER_MAINTENANCE","ipAddress":"192.0.2.10"}'
```

Decommissioning sets `status` to `DECOMMISSIONED`. It cannot be undone through the API, and the asset can no longer be edited or receive incidents. It is rejected while the asset has `OPEN` or `IN_PROGRESS` incidents.

```bash
curl -X POST http://127.0.0.1:8080/api/v1/assets/1/decommission
```

### Incidents

| Field | Required | Values |
|---|---|---|
| `title` | yes | non-blank, up to 255 characters |
| `severity` | yes | `LOW`, `MEDIUM`, `HIGH`, `CRITICAL` |
| `description` | no | up to 5000 characters |
| `assetId` | no | id of an asset that is not decommissioned |

A new incident is always `OPEN`; a `status` sent on creation is ignored.

```bash
curl -i -X POST http://127.0.0.1:8080/api/v1/incidents \
  -H 'Content-Type: application/json' \
  -d '{"title":"Demo high CPU","severity":"HIGH","assetId":1}'
```

The response has `Location: /api/v1/incidents/1` and this body:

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

`slaDueDate` is always `null`: SLA calculation is not implemented yet.

Listing filters are optional and combined with "and". `assignee` is an exact match. `sort` is `createdAt,desc` (default) or `createdAt,asc`.

```bash
curl 'http://127.0.0.1:8080/api/v1/incidents?status=OPEN&severity=HIGH&assetId=1&sort=createdAt,asc'
```

```bash
curl http://127.0.0.1:8080/api/v1/incidents/1
```

Assign or reassign, only while `OPEN` or `IN_PROGRESS`. `assignee` is non-blank free text up to 100 characters.

```bash
curl -X PUT http://127.0.0.1:8080/api/v1/incidents/1/assignee \
  -H 'Content-Type: application/json' \
  -d '{"assignee":"demo-technician"}'
```

Change the status:

```bash
curl -X PUT http://127.0.0.1:8080/api/v1/incidents/1/status \
  -H 'Content-Type: application/json' \
  -d '{"status":"IN_PROGRESS"}'
```

| From | Allowed to |
|---|---|
| `OPEN` | `IN_PROGRESS` |
| `IN_PROGRESS` | `RESOLVED` |
| `RESOLVED` | `CLOSED`, or `IN_PROGRESS` (reopen) |
| `CLOSED` | none |

Any other change, including to the same status, is rejected. `RESOLVED` sets `resolvedAt`, `CLOSED` sets `closedAt`, and reopening clears `resolvedAt`. An incident cannot be reopened if its asset is decommissioned, but it can be closed.

Two simultaneous changes to the same incident do not overwrite each other: the later one gets `409 CONCURRENT_MODIFICATION`. Read it again and retry.

### Errors

Errors from the core service, and requests rejected by the gateway, are `application/problem+json` with a stable `code`. Validation errors also list `errors`.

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

| HTTP | `code` | When |
|---|---|---|
| `400` | `VALIDATION_ERROR` | Invalid field, path or query parameter, including `DECOMMISSIONED` in an asset body |
| `400` | `MALFORMED_REQUEST` | Unreadable JSON, unknown or numeric enum value, or invalid `assetId` in the body |
| `403` | `FORBIDDEN_ORIGIN` | Gateway: write sent by a web page of another site |
| `403` | `INVALID_HOST` | Gateway: unknown `Host` header |
| `404` | `ASSET_NOT_FOUND`, `INCIDENT_NOT_FOUND` | The id does not exist |
| `404` | `RESOURCE_NOT_FOUND` | Unknown path under a routed prefix |
| `405` | `METHOD_NOT_ALLOWED` | For example, `DELETE` |
| `409` | `ASSET_DECOMMISSIONED` | The operation needs an asset that is not decommissioned |
| `409` | `ASSET_HAS_ACTIVE_INCIDENTS` | Decommission with `OPEN` or `IN_PROGRESS` incidents |
| `409` | `INVALID_STATUS_TRANSITION` | Status change not allowed |
| `409` | `INCIDENT_NOT_ASSIGNABLE` | The incident is `RESOLVED` or `CLOSED` |
| `409` | `CONCURRENT_MODIFICATION` | Another request changed the incident first, or kept the record locked for more than 5 seconds |
| `413` | `PAYLOAD_TOO_LARGE` | Gateway: body larger than 64 KB |
| `415` | `UNSUPPORTED_MEDIA_TYPE` | The body is not JSON |
| `500` | `INTERNAL_ERROR` | Unexpected error; details are only in the server log |

Other `4xx` errors use the HTTP status name, such as `NOT_ACCEPTABLE`. Other errors produced by the gateway, for example when the core service is down, do not follow this format yet.

## 🧪 Tests

Run the tests of each service. Both can run in parallel.

```bash
cd api-gateway
sh ./mvnw -B test
```

```bash
cd core-service
sh ./mvnw -B test
```

`test` does not need Docker. In `core-service`, `sh ./mvnw -B verify` also runs the integration tests (`*IT`) against PostgreSQL 17. It needs a container engine and fails without one. CI runs `verify` for both services and is the official check.

To check everything locally, run this from the repository root:

```bash
bash .claude/skills/verificar-asthor/scripts/verificar.sh
```

With Podman installed, it runs the integration tests in rootless containers, without `sudo`. Without Podman, it skips them and says so. It also validates Compose and the scripts and, if the environment is running, makes read-only requests through the gateway. Add `--sin-entorno` to skip those requests. Its messages are in Spanish.

## ⚙️ Continuous Integration

[GitHub Actions](.github/workflows/ci.yml) runs on pull requests and on pushes to `Dev`, `QA` and `Master`. It builds and tests both services, scans the Git history for secrets, validates the changelog version and scans both Docker images for fixable critical and high vulnerabilities. [Dependabot](.github/dependabot.yml) checks dependencies weekly, and a [weekly scan](.github/workflows/security-weekly.yml) rebuilds and checks the images even without changes, and also checks those of the last published release. Findings in the official PostgreSQL image are reported without blocking. GitHub CodeQL analyzes the code.

A pull request to `Master` with a version in [CHANGELOG.md](CHANGELOG.md) also tests the installation with the scanned images. A push to `Master` with a new version repeats that test and, if everything passes, publishes those images to GitHub Container Registry and creates a GitHub Release that pins them by digest. Publishing does not deploy anything.

## 🩺 Troubleshooting

Installation:

- **The installer says the port is busy:** run it with another `GATEWAY_PORT`.
- **The installer says the folder already has files:** set `ASTHOR_DIR` to an empty or new folder.
- **The installer asks for Docker Engine 28:** update Docker Engine. Older versions could expose ports published on `127.0.0.1` to the local network.
- **The installer says other users can write in the folder:** run the `chmod` command shown in the message.
- **The installer says Docker is not `amd64`:** the images are only published for `amd64`. Use another machine.
- **The API answers `500` just after `docker compose start`:** wait a few seconds. The core service takes longer to start than the gateway.
- **The installer says your user cannot use Docker:** run it with `sudo`.
- **The image download answers `denied` or `unauthorized`:** run `docker login ghcr.io`, with `sudo` if you install with `sudo`.
- **The installer says there is data but `.env` is missing:** follow the options in the message. Do not delete the volume: it holds your data.
- **The services do not become ready:** run `docker compose logs --tail 50` in the installation folder, fix the problem and run the installer again.

Development:

- **Compose reports that the `asthor-local` network is missing:** start with `scripts/dev-up.sh`, which creates it.
- **`dev-up.sh` reports that `asthor-local` does not restrict published ports to `127.0.0.1`:** run the two commands shown in the error message, then run `dev-up.sh` again.
- **The API does not match this README after pulling changes:** the containers run the old build. Run `sudo ./scripts/dev-up.sh` again.
- **`sh ./mvnw -B verify` fails without Docker:** use the verification script with Podman, or rely on CI.

Both:

- **A browser page cannot call the API:** expected. No CORS origins are allowed, and writes from other sites get `403`.
- **The gateway answers `INVALID_HOST`:** by default it only accepts `127.0.0.1` and `localhost`. To allow other names, set `ALLOWED_HOSTS` in `.env` and start the services again. In an installation the names are added to the default ones. In development they replace them, so keep `127.0.0.1,localhost` in the list.

## Planned

None of the following is available yet:

- JWT validation (Supabase Auth) in the gateway and core service
- Roles
- Rate limiting
- SLA calculation and monitoring
- SLA notices by email, before and after the deadline
- Frontend
- CSV import of assets
- Optional observability with Prometheus, Loki and Grafana
