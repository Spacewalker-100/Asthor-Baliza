# Tareas 001: Asthor Ops-Hub

- Una tarea se marca `[x]` solo con sus pruebas ejecutadas y en verde.
- Los commits los hace el usuario. Lo que requiera Docker se le entrega como comando exacto.
- Cada fase cierra con su aprobación.
- D1 a D4 están en `spec.md`.

## Fase 0: base (cerrada el 28-12-2026)
- [x] T01 — Variables de entorno, `.env.example` y `.gitignore` · Agente: devops · Depende de: — · HU: —
- [x] T02 — Esquema `asthor` con Flyway (`V1`) y `ddl-auto: validate` · Agente: backend-db · Depende de: T01 · HU: —
- [x] T03 — Supabase local, Compose y scripts `dev-up` / `dev-down` · Agente: devops · Depende de: T01 · HU: —
- [x] T04 — README acorde a Supabase · Agente: documentador · Depende de: T03 · HU: —
- [x] T05 — Probar el arranque: `sudo ./scripts/dev-up.sh` (lo ejecuta el usuario) y `/actuator/health` responde `UP` · Agente: qa · Depende de: T02, T03 · HU: —
- [x] T06 — Revisión de seguridad de la fase 0 · Agente: revisor-seguridad · Depende de: T05 · HU: —

## Fase 1: integración continua (en curso)
Hecho fuera de las tareas: migración a Spring Boot 4.2.1 y Spring Cloud 2026.0.1 (commit `f6160e0`).

- [x] T07 — GitHub Actions: pruebas de ambos servicios en paralelo, con caché de Maven · Agente: devops · Depende de: T02 · HU: —
- [ ] T08 — Dependabot, búsqueda de secretos y Trivy · Agente: devops · Depende de: T07 · HU: —
- [ ] T09 — Confirmar CI en verde tras el push del usuario y revisar permisos del workflow · Agente: revisor-seguridad · Depende de: T07, T08 · HU: —

## Fase 2: núcleo de incidentes
**Para comenzar:** fase 0 cerrada. D1 a D4 aprobadas. T12 va primero.

### Preparación
- [ ] T10 — Testcontainers 2 (con `@ServiceConnection`) y Failsafe en lugar de H2; `contextLoads` pasa a `*IT` · Agente: backend-db · Depende de: T05 · HU: —
- [ ] T11 — CI (ya ejecuta `verify`): comprobar que corren los `*IT` de `core-service` y subir también los reportes de Failsafe si fallan · Agente: devops · Depende de: T07, T10 · HU: —
- [x] T12 — Quitar CORS `*` del gateway y ajustar las pruebas que hoy lo exigen (RNF-02) · Agente: backend-db · Depende de: — · HU: —
- [ ] T13 — Migración `V2`, índices y entidades con `Instant` y `version` · Agente: backend-db · Depende de: T10 · HU: HU-02, HU-05, HU-06, HU-07
- [x] T14 — Errores `ProblemDetail` con `code`, con pruebas web · Agente: backend-db · Depende de: — · HU: HU-08

### Funciones (cada una incluye sus pruebas unitarias y web)
- [ ] T15 — Activos: listado paginado, validaciones y edición · Agente: backend-db · Depende de: T13, T14 · HU: HU-01, HU-02
- [ ] T16 — Activos: dar de baja · Agente: backend-db · Depende de: T15 · HU: HU-03
- [ ] T17 — Incidentes: crear y consultar · Agente: backend-db · Depende de: T13, T14 · HU: HU-04
- [ ] T18 — Incidentes: listado con filtros, orden y paginación · Agente: backend-db · Depende de: T17 · HU: HU-05
- [ ] T19 — Incidentes: asignar responsable · Agente: backend-db · Depende de: T17 · HU: HU-06
- [ ] T20 — Incidentes: cambiar estado, con las 16 combinaciones probadas · Agente: backend-db · Depende de: T17 · HU: HU-07

### Verificación y cierre
- [ ] T21 — Integración de activos con PostgreSQL · Agente: qa · Depende de: T15, T16 · HU: HU-01, HU-02, HU-03
- [ ] T22 — Integración de incidentes, incluida la modificación simultánea · Agente: qa · Depende de: T18, T19, T20 · HU: HU-04, HU-05, HU-06, HU-07
- [ ] T23 — Contrato de errores: cada `code` de `plan.md` y un 500 sin datos internos · Agente: qa · Depende de: T16, T19, T20 · HU: HU-08
- [ ] T24 — Recorrido completo por el gateway con el entorno levantado por el usuario · Agente: qa · Depende de: T12, T21, T22 · HU: HU-01 a HU-08
- [ ] T25 — README (API y pruebas), changelog y propuesta de comando `verify` para `CLAUDE.md` · Agente: documentador · Depende de: T24 · HU: —
- [ ] T26 — Revisión de seguridad de la fase 2 · Agente: revisor-seguridad · Depende de: T11, T23, T24 · HU: —

## Fases 3 a 5 (tareas gruesas)
Se dividirán en tareas de medio día como máximo al iniciar cada fase.

### Fase 3: seguridad y frontend
- [ ] T27 — Supabase Auth local: claves asimétricas, JWKS y registro público desactivado · Agente: devops · Depende de: T26 · HU: HU-09
- [ ] T28 — Validación de JWT y roles en gateway y core, con prueba de que `Authorization` no queda en los logs · Agente: backend-db · Depende de: T27 · HU: HU-09
- [ ] T29 — Usuario propio de base de datos con permisos mínimos · Agente: backend-db · Depende de: T26 · HU: —
- [ ] T30 — Auditoría y responsable vinculado al usuario de Supabase · Agente: backend-db · Depende de: T28 · HU: HU-06, HU-10
- [ ] T31 — CORS del frontend, rate limiting y errores uniformes en el gateway · Agente: backend-db · Depende de: T28 · HU: HU-08, HU-09
- [ ] T32 — Definir con el usuario tecnología, colores e interfaz · Agente: planificador · Depende de: T26 · HU: HU-11
- [ ] T33 — Frontend: sesión, activos e incidentes · Agente: frontend · Depende de: T28, T31, T32 · HU: HU-11
- [ ] T34 — Pruebas de 401, 403, auditoría y flujo web · Agente: qa · Depende de: T29, T30, T33 · HU: HU-09, HU-10, HU-11
- [ ] T35 — Revisión de seguridad de la fase 3 · Agente: revisor-seguridad · Depende de: T34 · HU: —

### Fase 4: automatización
- [ ] T36 — SLA configurable, incluido qué hacer con incidentes sin plazo · Agente: backend-db · Depende de: T35 · HU: HU-12
- [ ] T37 — Detección de vencimientos y escalamiento · Agente: backend-db · Depende de: T36 · HU: HU-12, HU-13
- [ ] T38 — Correos con reintentos y sin duplicados · Agente: backend-db · Depende de: T37 · HU: HU-13
- [ ] T39 — Ingreso de alertas de monitoreo, autenticado y con agrupación · Agente: backend-db · Depende de: T35 · HU: HU-14
- [ ] T40 — Pruebas de tiempo, reintentos y duplicados · Agente: qa · Depende de: T38, T39 · HU: HU-12, HU-13, HU-14
- [ ] T41 — Revisión de seguridad de la fase 4 · Agente: revisor-seguridad · Depende de: T40 · HU: —

### Fase 5: observabilidad y despliegue
- [ ] T42 — Métricas, paneles y logs JSON con ID de correlación · Agente: devops · Depende de: T41 · HU: HU-15
- [ ] T43 — Proyecto Supabase en la nube: conexión cifrada, migraciones y secretos · Agente: devops · Depende de: T41 · HU: HU-15
- [ ] T44 — Imágenes versionadas y despliegue a QA; producción con aprobación manual · Agente: devops · Depende de: T43 · HU: HU-15
- [ ] T45 — Respaldos y restauración probada · Agente: devops · Depende de: T43 · HU: HU-15
- [ ] T46 — Pruebas en QA y medición de rendimiento · Agente: qa · Depende de: T42, T44, T45 · HU: HU-15
- [ ] T47 — Guía de operación y changelog · Agente: documentador · Depende de: T46 · HU: HU-15
- [ ] T48 — Revisión de seguridad final, previa a producción · Agente: revisor-seguridad · Depende de: T46 · HU: —
