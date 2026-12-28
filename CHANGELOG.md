# Changelog

All notable changes to this project are documented in this file.

The format is based on [Keep a Changelog](https://keepachangelog.com/en/1.1.0/).

## [Unreleased]

## [0.1.0-rc.1] - 2026-12-28

**Preliminary version with no login. It is not fit to be exposed to a network.** Anyone who can reach the API can read and change the data. It listens only on `127.0.0.1` by default. Use test data only.

First versioned release of Asthor Baliza: an API to track IT assets and incidents. There is no web interface, SLA calculation or email alerting yet.

[Installation instructions](https://github.com/Spacewalker-100/Asthor-Baliza/blob/v0.1.0-rc.1/README.md#install) (Linux `amd64`, Docker Engine 28 or later, Docker Compose 2.20 or later). Entries under "Changed" are relative to earlier builds from source.

### Added

- Installer for published versions: `install.sh` sets up PostgreSQL 17 and both services with Docker Compose, generates the database password, keeps data when run again or updated, and refuses to go back to an older version.
- Automatic publication: a new version in this changelog on `Master`, with CI passing, publishes the images to GitHub Container Registry and creates a GitHub Release with `install.sh`, `compose.yml` and their SHA-256 sums.
- README in Spanish, `README.es.md`.
- Asset API: create, get, list, edit (`PUT /api/v1/assets/{id}`) and decommission (`POST /api/v1/assets/{id}/decommission`). Decommissioning is rejected while the asset has open or in progress incidents.
- Incident API: create, get, list with filters and sorting by creation date, assign, and change status. An incident cannot be reopened if its asset is decommissioned.
- `updatedAt` in asset responses.
- Optimistic locking for incidents: a conflicting change returns `409 CONCURRENT_MODIFICATION`.
- Database schema `asthor`, managed by Flyway migrations applied on startup.
- Database migration `V2`: audit columns, incident assignee and version, and incident indexes. Existing timestamps are converted to `TIMESTAMPTZ`, reading them as UTC.
- Local development environment on Supabase, started with `scripts/dev-up.sh` and stopped with `scripts/dev-down.sh`.
- `CORE_SERVICE_URL` setting to configure where the gateway reaches the core service.
- GitHub Actions CI with tests, secret scan and image scan.
- Dependabot updates for Maven, Docker and GitHub Actions.
- Local verification script, `.claude/skills/verificar-asthor/scripts/verificar.sh`, which runs the integration tests with rootless Podman.

### Changed

- **Breaking:** `GET /api/v1/assets` returns a page object with `content` instead of a list. It accepts `page` and `size` (default 20, maximum 100).
- **Breaking:** creating an asset with status `DECOMMISSIONED` is rejected. Use the decommission operation.
- **Breaking:** dates are returned in UTC with the `Z` suffix.
- Asset `name` and `ipAddress` are limited to 255 characters. Null characters are rejected.
- Numbers as enum values and decimal numbers as ids are rejected.
- Core service errors are now `application/problem+json` responses with a stable `code`. A missing asset returns `ASSET_NOT_FOUND` instead of an empty 404.
- Core service integration tests run against PostgreSQL 17 with Testcontainers instead of H2. CI fails if they do not run.
- Upgraded to Spring Boot 4.2.1 and Spring Cloud 2026.0.1.

### Security

- Removed the wildcard CORS configuration from the gateway.
- The gateway health endpoint no longer shows details.
- Gateway request logs no longer include query parameters.
- `scripts/dev-up.sh` rejects an existing Docker network that does not restrict published ports to `127.0.0.1`.
- The gateway rejects writes sent by web pages of other sites and unknown `Host` headers.
- Request bodies are limited to 64 KB.
- A write that waits more than 5 seconds for a lock fails with `409` instead of blocking the API.
- Outside Docker, both services listen only on `127.0.0.1`.
- Weekly vulnerability scan of the images, including those of the last published release.
- The installer requires Docker Engine 28 or later: older versions could expose ports published on `127.0.0.1` to the local network.
- Releases pin every image by digest.
- The installation runs with reduced container capabilities, and both services use a read-only file system.
