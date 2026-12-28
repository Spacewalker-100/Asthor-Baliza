# Tareas 001: Asthor Baliza

- Una tarea se marca `[x]` solo con sus pruebas ejecutadas y en verde.
- Los commits los hace el usuario. Lo que requiera Docker se le entrega como comando exacto.
- Cada fase cierra con su aprobación.
- D1 a D4, D6 y D8 (aprobadas), D5 y D7 (pendientes) están en `spec.md`.
- El orden lo dan las fases y dependencias, no el número: T49 en adelante se agregó el 28-12-2026.

## Fase 0: base (cerrada el 28-12-2026)
- [x] T01 — Variables de entorno, `.env.example` y `.gitignore` · Agente: devops · Depende de: — · HU: —
- [x] T02 — Esquema `asthor` con Flyway (`V1`) y `ddl-auto: validate` · Agente: backend-db · Depende de: T01 · HU: —
- [x] T03 — Supabase local, Compose y scripts `dev-up` / `dev-down` · Agente: devops · Depende de: T01 · HU: —
- [x] T04 — README acorde a Supabase · Agente: documentador · Depende de: T03 · HU: —
- [x] T05 — Probar el arranque: `sudo ./scripts/dev-up.sh` (lo ejecuta el usuario) y `/actuator/health` responde `UP` · Agente: qa · Depende de: T02, T03 · HU: —
- [x] T06 — Revisión de seguridad de la fase 0 · Agente: revisor-seguridad · Depende de: T05 · HU: —

## Fase 1: integración continua (cerrada el 28-12-2026)
Hecho fuera de las tareas: migración a Spring Boot 4.2.1 y Spring Cloud 2026.0.1 (commit `f6160e0`).

- [x] T07 — GitHub Actions: pruebas de ambos servicios en paralelo, con caché de Maven · Agente: devops · Depende de: T02 · HU: —
- [x] T08 — Dependabot, búsqueda de secretos y Trivy · Agente: devops · Depende de: T07 · HU: —
- [x] T09 — Confirmar CI en verde tras el push del usuario y revisar permisos del workflow · Agente: revisor-seguridad · Depende de: T07, T08 · HU: —
- [x] T71 — Análisis semanal programado de imágenes y dependencias, y CodeQL activo en GitHub · Agente: devops · Depende de: T08 · HU: —

## Fase 2: núcleo de incidentes (cerrada el 28-12-2026)
**Para comenzar:** fase 0 cerrada. D1 a D4 aprobadas. T12 va primero.

### Preparación
- [x] T10 — Testcontainers 2 (con `@ServiceConnection`) y Failsafe en lugar de H2; `contextLoads` pasa a `*IT` · Agente: backend-db · Depende de: T05 · HU: —
- [x] T11 — CI (ya ejecuta `verify`): comprobar que corren los `*IT` de `core-service` y subir también los reportes de Failsafe si fallan · Agente: devops · Depende de: T07, T10 · HU: —
- [x] T12 — Quitar CORS `*` del gateway y ajustar las pruebas que hoy lo exigen (RNF-02) · Agente: backend-db · Depende de: — · HU: —
- [x] T13 — Migración `V2`, índices y entidades con `Instant` y `version` · Agente: backend-db · Depende de: T10 · HU: HU-02, HU-05, HU-06, HU-07
- [x] T14 — Errores `ProblemDetail` con `code`, con pruebas web · Agente: backend-db · Depende de: — · HU: HU-08

### Funciones (cada una incluye sus pruebas unitarias y web)
- [x] T15 — Activos: listado paginado, validaciones y edición · Agente: backend-db · Depende de: T13, T14 · HU: HU-01, HU-02
- [x] T16 — Activos: dar de baja · Agente: backend-db · Depende de: T15 · HU: HU-03
- [x] T17 — Incidentes: crear y consultar · Agente: backend-db · Depende de: T13, T14 · HU: HU-04
- [x] T18 — Incidentes: listado con filtros, orden y paginación · Agente: backend-db · Depende de: T17 · HU: HU-05
- [x] T19 — Incidentes: asignar responsable · Agente: backend-db · Depende de: T17 · HU: HU-06
- [x] T20 — Incidentes: cambiar estado, con las 16 combinaciones probadas · Agente: backend-db · Depende de: T17 · HU: HU-07

### Verificación y cierre
- [x] T21 — Integración de activos con PostgreSQL · Agente: qa · Depende de: T15, T16 · HU: HU-01, HU-02, HU-03
- [x] T22 — Integración de incidentes, incluida la modificación simultánea · Agente: qa · Depende de: T18, T19, T20 · HU: HU-04, HU-05, HU-06, HU-07
- [x] T23 — Contrato de errores: cada `code` de `plan.md` y un 500 sin datos internos · Agente: qa · Depende de: T16, T19, T20 · HU: HU-08
- [x] T24 — Recorrido completo por el gateway con el entorno levantado por el usuario · Agente: qa · Depende de: T12, T21, T22 · HU: HU-01 a HU-08
- [x] T25 — README (API y pruebas), changelog y propuesta de comando `verify` para `CLAUDE.md` · Agente: documentador · Depende de: T24 · HU: —
- [x] T26 — Revisión de seguridad de la fase 2 · Agente: revisor-seguridad · Depende de: T11, T23, T24 · HU: —

## Fase 2B: publicación e instalación (en curso, aprobada el 28-12-2026)
D6 aprobada. T49, T50 y T52 están escritas y probadas en local; se marcan cuando se vean correr en GitHub.

- [ ] T49 — `ci.yml`: detectar y validar la versión nueva de `CHANGELOG.md` en `Master`, sin cancelar ejecuciones en esa rama · Agente: devops · Depende de: T26 · HU: HU-16
- [ ] T50 — Publicar en GHCR las imágenes analizadas y crear la Release al final, con reintento seguro · Agente: devops · Depende de: T49 · HU: HU-16
- [x] T51 — `deploy/compose.yml` e `install.sh`, con clave generada y mensajes de error claros · Agente: devops · Depende de: T26 · HU: HU-17
- [ ] T52 — Prueba en CI de instalación limpia, reinstalación y casos de error; si falla, no se publica · Agente: devops · Depende de: T50, T51 · HU: HU-16, HU-17
- [x] T53 — `README.es.md`, sección de instalación en ambos README y changelog de `0.1.0-rc.1` · Agente: documentador · Depende de: T51 · HU: HU-17, HU-20
- [x] T69 — CI: comparar secciones y bloques de comandos de ambos README · Agente: devops · Depende de: T53 · HU: HU-20
- [ ] T54 — Verificar `0.1.0-rc.1`, que el usuario publica al llevarla a `Master` e instala con el comando entregado · Agente: qa · Depende de: T52, T53, T69 · HU: HU-16, HU-17
- [ ] T55 — Revisión de seguridad de la fase 2B, previa a `0.1.0`: permisos, imágenes, instalador y claves · Agente: revisor-seguridad · Depende de: T54 · HU: —

## Fases 3 a 5 (tareas gruesas)
Se dividirán en tareas de medio día como máximo al iniciar cada fase.

### Fase 3: seguridad, frontend y carga de activos
**Para comenzar:** T55 cerrada. T56 va primero y permite resolver D5. D7 se necesita antes de T59.

- [ ] T56 — Prueba técnica de Supabase Auth solo con PostgreSQL 17: roles, JWKS, inicio de sesión y primer `ADMIN` · Agente: devops · Depende de: T55 · HU: HU-09, HU-17
- [ ] T27 — Supabase Auth local: claves asimétricas, JWKS y registro público desactivado · Agente: devops · Depende de: T56 · HU: HU-09
- [ ] T28 — Validación de JWT y roles en gateway y core, con prueba de que `Authorization` no queda en los logs y de que 401 y 403 salen como `problem+json` · Agente: backend-db · Depende de: T27 · HU: HU-09
- [ ] T29 — Usuario propio de base de datos con permisos mínimos · Agente: backend-db · Depende de: T55 · HU: —
- [ ] T30 — Auditoría y responsable vinculado al usuario de Supabase · Agente: backend-db · Depende de: T28 · HU: HU-06, HU-10
- [ ] T31 — CORS del frontend, rate limiting y errores uniformes en el gateway · Agente: backend-db · Depende de: T28 · HU: HU-08, HU-09
- [ ] T32 — Definir con el usuario tecnología, colores e interfaz · Agente: planificador · Depende de: T55 · HU: HU-11
- [ ] T57 — `code` por campo en los errores de validación, sin quitar nada del contrato actual · Agente: backend-db · Depende de: T55 · HU: HU-08, HU-20
- [ ] T58 — Base de traducción del frontend en español, con prueba de claves faltantes · Agente: frontend · Depende de: T32 · HU: HU-20
- [ ] T33 — Frontend: sesión, activos e incidentes · Agente: frontend · Depende de: T28, T31, T32, T57, T58 · HU: HU-11, HU-20
- [ ] T59 — Importar CSV: lectura, límites, validación y vista previa · Agente: backend-db · Depende de: T28, T57 · HU: HU-18
- [ ] T60 — Importar CSV: confirmar todo o nada, repetidos, cargas simultáneas y auditoría · Agente: backend-db · Depende de: T30, T59 · HU: HU-18
- [ ] T61 — Pantalla de importación con plantilla y vista previa · Agente: frontend · Depende de: T33, T60 · HU: HU-18, HU-20
- [ ] T62 — Pruebas de importación: codificación, separadores, límites, permisos y simultaneidad · Agente: qa · Depende de: T61 · HU: HU-18
- [ ] T63 — Imagen del frontend y login en la publicación y el instalador, con primer `ADMIN` y actualización desde la fase 2B · Agente: devops · Depende de: T27, T29, T33 · HU: HU-16, HU-17
- [ ] T64 — Manual de usuario en español, ambos README y changelog · Agente: documentador · Depende de: T62, T63 · HU: HU-20
- [ ] T34 — Pruebas de 401, 403, auditoría y flujo web · Agente: qa · Depende de: T29, T30, T33 · HU: HU-09, HU-10, HU-11
- [ ] T70 — Pruebas de ataque a la API en ejecución, solo en el entorno local: acceso sin sesión, sesión vencida o alterada, uso del rol o de los datos de otra persona y abuso de límites · Agente: qa · Depende de: T34 · HU: HU-09
- [ ] T35 — Revisión de seguridad de la fase 3 · Agente: revisor-seguridad · Depende de: T70, T34, T62, T63 · HU: —

### Fase 4: automatización
- [ ] T36 — SLA configurable, incluido qué hacer con incidentes sin plazo · Agente: backend-db · Depende de: T35 · HU: HU-12
- [ ] T37 — Detección de vencimientos y escalamiento · Agente: backend-db · Depende de: T36 · HU: HU-12, HU-13
- [ ] T38 — Correos con reintentos y sin duplicados · Agente: backend-db · Depende de: T37 · HU: HU-13
- [ ] T39 — Ingreso de alertas de monitoreo, autenticado y con agrupación · Agente: backend-db · Depende de: T35 · HU: HU-14
- [ ] T65 — Aviso previo al vencimiento, con ventana configurable por severidad · Agente: backend-db · Depende de: T37, T38 · HU: HU-19
- [ ] T66 — Textos de correos en español en archivos de traducción, con fechas en la zona configurada · Agente: backend-db · Depende de: T38 · HU: HU-20
- [ ] T67 — Configuración de correo y SLA en el instalador · Agente: devops · Depende de: T38, T65 · HU: HU-13, HU-17, HU-19
- [ ] T40 — Pruebas de tiempo, reintentos y duplicados · Agente: qa · Depende de: T38, T39, T65, T66, T67 · HU: HU-12, HU-13, HU-14, HU-19, HU-20
- [ ] T68 — Manual, ambos README y changelog con SLA, avisos y monitoreo · Agente: documentador · Depende de: T40 · HU: HU-20
- [ ] T41 — Revisión de seguridad de la fase 4 · Agente: revisor-seguridad · Depende de: T40 · HU: —

### Fase 5: observabilidad y despliegue
- [ ] T42 — Observabilidad opcional con Prometheus, Loki, Grafana y Alloy: métricas, paneles y logs JSON con ID de correlación · Agente: devops · Depende de: T41 · HU: HU-15
- [ ] T43 — Proyecto Supabase en la nube: conexión cifrada, migraciones y secretos · Agente: devops · Depende de: T41 · HU: HU-15
- [ ] T44 — Desplegar a QA una versión ya publicada (T50), sin reconstruirla; la misma versión pasa a producción con aprobación manual · Agente: devops · Depende de: T43, T50 · HU: HU-15
- [ ] T45 — Respaldos y restauración probada · Agente: devops · Depende de: T43 · HU: HU-15
- [ ] T46 — Pruebas en QA y medición de rendimiento · Agente: qa · Depende de: T42, T44, T45 · HU: HU-15
- [ ] T47 — Guía de operación y changelog · Agente: documentador · Depende de: T46 · HU: HU-15
- [ ] T48 — Revisión de seguridad final, previa a producción · Agente: revisor-seguridad · Depende de: T46 · HU: —
