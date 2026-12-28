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

### Changed

- Core service errors are now `application/problem+json` responses with a stable `code`. A missing asset returns `ASSET_NOT_FOUND` instead of an empty 404.
- Core service integration tests run against PostgreSQL 17 with Testcontainers instead of H2. CI fails if they do not run.
- Upgraded to Spring Boot 4.2.1 and Spring Cloud 2026.0.1.

### Security

- Removed the wildcard CORS configuration from the gateway.
- The gateway health endpoint no longer shows details.
- Gateway request logs no longer include query parameters.
- `scripts/dev-up.sh` rejects an existing Docker network that does not restrict published ports to `127.0.0.1`.
