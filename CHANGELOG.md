# Changelog

All notable changes to this project are documented in this file.

The format is based on [Keep a Changelog](https://keepachangelog.com/en/1.1.0/).

## [Unreleased]

### Added

- Local environment on Supabase, started with `scripts/dev-up.sh` and stopped with `scripts/dev-down.sh`.
- Database schema `asthor`, managed by Flyway migrations.
- `CORE_SERVICE_URL` setting to configure where the gateway reaches the core service.
- GitHub Actions CI with tests, secret scan and image scan.
- Dependabot updates for Maven, Docker and GitHub Actions.
- Project specs, agent definitions and verification skills.
- Incident API: create, get, list with filters and sorting by creation date, assign, and change status. An incident cannot be reopened if its asset is decommissioned.
- Asset editing (`PUT /api/v1/assets/{id}`) and decommissioning (`POST /api/v1/assets/{id}/decommission`). Decommissioning is rejected while the asset has open or in progress incidents.
- `updatedAt` in asset responses.
- Database migration `V2`, applied on startup: audit columns, incident assignee and version, and incident indexes. Existing timestamps are converted to `TIMESTAMPTZ`, reading them as UTC.
- Optimistic locking for incidents: a conflicting change returns `409 CONCURRENT_MODIFICATION`.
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
- Weekly vulnerability scan of the images.
