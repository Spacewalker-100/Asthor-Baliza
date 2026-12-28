# Asthor Baliza

Gestión de activos TI, incidentes, SLA y alertas. Proyecto personal. Specs: `specs/`.

## Arquitectura
Cliente → `api-gateway` (:8080) → `core-service` (:8081) → Supabase (PostgreSQL + Auth).
- Spring Boot es la **única API**. El frontend usa Supabase solo para iniciar sesión, nunca para leer o escribir tablas.
- Las tablas viven en el esquema `asthor`, que **no** se expone en la Data API de Supabase ni recibe permisos para `anon` o `authenticated`.
- **Flyway es el único dueño del esquema**: `core-service/src/main/resources/db/migration`. No crear migraciones en `supabase/migrations`.
- JWT de Supabase validados en gateway y core por JWKS (fase 3). Hasta entonces la API no tiene login y solo escucha en `127.0.0.1`.
- Java 21, Spring Boot 4.2, Spring Cloud Gateway 5, JPA, Lombok, JUnit 5. Frontend: por definir en la fase 3.

## Comandos
- Pruebas: `sh ./mvnw -B test` dentro de `api-gateway` o `core-service` (se pueden correr en paralelo).
- Empaquetar: `sh ./mvnw -B package`.
- Verificación completa: `bash .claude/skills/verificar-asthor/scripts/verificar.sh` (con `--sin-entorno` omite el recorrido). Usa Podman sin `sudo`; la CI sigue siendo la verificación oficial.
- Validar Compose: `docker compose config -q`.
- Levantar todo: `sudo ./scripts/dev-up.sh`. **Lo ejecuta el usuario**; los agentes no tienen acceso a Docker y deben pedirlo.

## Reglas
- **Commits y push los hace solo el usuario.** Ningún agente ejecuta `git add`, `commit` ni `push`; propone el mensaje (Conventional Commits, en inglés).
- No leer ni imprimir `.env`. Secretos solo en variables de entorno.
- Nunca editar una migración aplicada: crear una nueva. No borrar datos ni volúmenes sin aprobación.
- Código, API y README en inglés; specs y reportes en español de Chile.
- SLA inicial, configurable: CRITICAL 4 h, HIGH 8 h, MEDIUM 24 h, LOW 72 h. Alertas por correo.
- Informar solo resultados comprobados; si algo no se pudo probar, decirlo.

## Agentes
Definidos en `.claude/agents/`; tienen prioridad sobre los globales del mismo nombre.

| Agente | Modelo | Responsabilidad |
|---|---|---|
| `advisor` | Opus | Consultas y segunda opinión; solo lectura, no programa |
| `orquestador` | Opus | Coordina `tasks.md`, delega y verifica |
| `planificador` | Opus | `specs/`: spec, plan y tareas |
| `revisor-seguridad` | Opus | Auditoría de solo lectura al cerrar cada fase |
| `backend-db` | Sonnet | Java, API, JPA y migraciones Flyway |
| `frontend` | Sonnet | Interfaz web (desde la fase 3) |
| `qa` | Sonnet | Pruebas; reporta defectos sin corregir producción |
| `devops` | Sonnet | GitHub Actions, Docker y scripts |
| `documentador` | Sonnet | README, changelog y ADR |

Consultar a `advisor` en decisiones difíciles de revertir o tras dos intentos fallidos, no en tareas rutinarias.
