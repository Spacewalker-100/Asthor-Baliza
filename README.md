# Asthor Ops-Hub - IT Infrastructure & Incident Management Platform

![Java](https://img.shields.io/badge/Java-21-orange?style=flat-square&logo=openjdk)
![Spring Boot](https://img.shields.io/badge/Spring%20Boot-4.2-green?style=flat-square&logo=springboot)
![Docker](https://img.shields.io/badge/Docker-Containerized-blue?style=flat-square&logo=docker)
![Architecture](https://img.shields.io/badge/Architecture-Microservices-purple?style=flat-square)

**Asthor Ops-Hub** is a microservices-based platform, in active development, for IT infrastructure asset tracking, incident management and automated operational alerting.

Today it offers an asset API behind an API gateway. See [Planned](#-planned) for what does not exist yet.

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

### Key Services

- `api-gateway`: entry point. Routes `/api/v1/assets/**` and `/api/v1/incidents/**` to the core service and logs requests. No CORS origins are allowed.
- `core-service`: asset inventory. It also has the incident data model, but no incident API.

## 🛠️ Tech Stack

- **Backend:** Java 21, Spring Boot 4.2, Spring Cloud Gateway 5, Spring Data JPA, Flyway, Lombok.
- **Database:** Supabase (PostgreSQL 17).
- **DevOps:** Docker, Docker Compose, multi-stage builds, GitHub Actions.
- **Testing:** JUnit 5. Core service integration tests use Testcontainers with PostgreSQL 17.

## 🚀 Getting Started

### Prerequisites

- Docker and Docker Compose
- Supabase CLI
- Java 21 JDK (only to run tests or build outside Docker)

### Quick Start

Clone the repository:

```bash
git clone https://github.com/Spacewalker-100/asthor-project.git
cd asthor-project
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

The API has no authentication yet. Keep it on `127.0.0.1`, which is the default. Only the gateway publishes a port in Docker Compose.

### Database Schema

Flyway migrations in `core-service/src/main/resources/db/migration` manage the `asthor` schema. Never edit an applied migration; add a new one.

## 📡 API

All requests go through the gateway on port 8080. No authentication is required.

| Method | Path | Result |
|---|---|---|
| `POST` | `/api/v1/assets` | `201` with the created asset; `400` if validation fails |
| `GET` | `/api/v1/assets` | `200` with all assets |
| `GET` | `/api/v1/assets/{id}` | `200` with the asset; `404` if it does not exist |
| `GET` | `/actuator/health` | Gateway health |

Asset fields:

| Field | Required | Values |
|---|---|---|
| `name` | yes | non-blank text |
| `type` | yes | `SERVER`, `WORKSTATION`, `DATABASE`, `NETWORK_DEVICE`, `FIREWALL`, `APPLICATION`, `CLOUD_RESOURCE`, `OTHER` |
| `status` | yes | `ACTIVE`, `INACTIVE`, `UNDER_MAINTENANCE`, `DECOMMISSIONED`, `COMPROMISED` |
| `ipAddress` | no | text |

`id` and `createdAt` are set by the server.

Create an asset:

```bash
curl -i -X POST http://127.0.0.1:8080/api/v1/assets \
  -H 'Content-Type: application/json' \
  -d '{"name":"demo-server-01","type":"SERVER","status":"ACTIVE","ipAddress":"192.0.2.10"}'
```

Example response body:

```json
{
  "id": 1,
  "name": "demo-server-01",
  "type": "SERVER",
  "ipAddress": "192.0.2.10",
  "status": "ACTIVE",
  "createdAt": "2026-01-15T10:30:00"
}
```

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

`test` does not need Docker. In `core-service`, `sh ./mvnw -B verify` also runs the integration tests (`*IT`) against PostgreSQL. It requires Docker and fails without it. CI runs `verify` for both services.

## ⚙️ Continuous Integration

[GitHub Actions](.github/workflows/ci.yml) runs on pull requests and on pushes to `Dev`, `QA` and `Master`. It builds and tests both services, scans the Git history for secrets and scans both Docker images for fixable critical and high vulnerabilities. [Dependabot](.github/dependabot.yml) checks dependencies weekly.

## 🩺 Troubleshooting

- **Compose reports that the `asthor-local` network is missing:** start with `scripts/dev-up.sh`, which creates it.
- **`dev-up.sh` reports that `asthor-local` does not restrict published ports to `127.0.0.1`:** run the two commands shown in the error message, then run `dev-up.sh` again.
- **`/api/v1/incidents` returns `404`:** expected. The gateway route exists, but the incident API does not.

## 🗺️ Planned

None of the following is available yet:

- JWT validation (Supabase Auth) in the gateway and core service
- Roles
- Rate limiting
- Incident API
- SLA monitoring
- Alerts
- Frontend
