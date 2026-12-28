# Asthor Ops-Hub - IT Infrastructure & Incident Management Platform

![Java](https://img.shields.io/badge/Java-21-orange?style=flat-square&logo=openjdk)
![Spring Boot](https://img.shields.io/badge/Spring%20Boot-3.x-green?style=flat-square&logo=springboot)
![Docker](https://img.shields.io/badge/Docker-Containerized-blue?style=flat-square&logo=docker)
![Architecture](https://img.shields.io/badge/Architecture-Microservices-purple?style=flat-square)

**Asthor Ops-Hub** is a microservices-based platform, in active development, designed for IT infrastructure asset tracking, incident management, and automated operational alerting. 

---

## 🏛️ Architecture Overview

```text
[ Client / Postman ]
        │
        ▼
[ API Gateway Service ] ── (JWT validation & rate limiting: planned)
        │
        ▼
[ Core Incident & Asset Service ]
        │
        ▼
[ Supabase: PostgreSQL + Auth ]

Key Services
api-gateway: Entry point handling request routing, CORS policies, rate-limiting, and centralized JWT security.

core-service: Domain microservice managing IT asset inventory, ITSM ticket workflows, SLA monitoring, and alert triggers.

🛠️ Tech Stack
Backend: Java 21, Spring Boot 3, Spring Cloud Gateway, Spring Data JPA, Lombok.

Security: OAuth2 / JWT Resource Server integration.

Database & Identity: Supabase (PostgreSQL 17, Auth).

DevOps & Containerization: Docker, Docker Compose, Multi-stage builds.

Testing: JUnit 5, Mockito.

🚀 Getting Started
Prerequisites
Docker & Docker Compose

Supabase CLI

Java 21 JDK (optional for local execution without Docker)

Quick Start (Docker)
Clone the repository:

Bash
git clone [https://github.com/Spacewalker-100/asthor-project.git](https://github.com/Spacewalker-100/asthor-project.git)
cd asthor-project
Start everything (Supabase, core-service and api-gateway):

Bash
sudo ./scripts/dev-up.sh
Stop it, keeping the data:

Bash
sudo ./scripts/dev-down.sh
Verify service health:

API Gateway: http://localhost:8080/actuator/health

Supabase Studio: http://localhost:54323

Configuration: the defaults target the local Supabase. To override them, copy `.env.example` to `.env`, which is ignored by Git.

Everything listens on 127.0.0.1 only, because the API has no authentication yet. The core service is reachable only through the gateway.

Database schema: managed by Flyway migrations in `core-service/src/main/resources/db/migration`, inside the `asthor` schema. Never edit an applied migration; add a new one.
