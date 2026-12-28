# Spec 001: Asthor Ops-Hub

Fecha: 27-12-2026 · Estado: aprobada para la fase 2 el 28-12-2026 · Ver también `plan.md` y `tasks.md`

## Problema
Los activos TI y sus incidentes necesitan un registro único, con responsable, estado, plazo de atención (SLA) y aviso cuando algo se vence. Hoy solo se pueden crear y consultar activos; los incidentes tienen tabla y entidad, pero no API.

## Usuarios
Uso personal. Los roles `ADMIN`, `TECNICO` y `LECTOR` se aplican desde la fase 3. En la fase 2 no hay login y la API solo escucha en `127.0.0.1`.

## Alcance
**Incluido en la fase 2 (próxima):** API de incidentes (crear, consultar, listar, asignar, cambiar estado), edición y baja de activos, errores uniformes, índices y pruebas con PostgreSQL real.

**Fases posteriores:** login, roles, auditoría y frontend (3); SLA, alertas por correo e ingreso desde monitoreo (4); observabilidad y despliegue con Supabase en la nube (5).

**Excluido:** más microservicios, Kafka, Kubernetes, borrado físico de activos o incidentes. En la fase 2, además: editar título, descripción o severidad de un incidente, quitar un responsable sin reemplazarlo, comentarios, adjuntos y cálculo del SLA.

## Decisiones de la fase 2
Aprobadas por el usuario el 27-12-2026.

| ID | Pregunta | Estado | Decisión |
|---|---|---|---|
| D1 | ¿Se puede reabrir un incidente resuelto? | Aprobada | Sí, solo `RESOLVED` → `IN_PROGRESS`. `CLOSED` queda final. |
| D2 | ¿Se puede dar de baja un activo con incidentes `OPEN` o `IN_PROGRESS`? | Aprobada | No: responder 409 hasta resolverlos. |
| D3 | ¿Cómo se guarda el responsable antes de que exista login? | Aprobada | Texto libre `assignee`; en la fase 3 se agrega el UUID del usuario de Supabase Auth. |
| D4 | ¿Dónde corren las pruebas que necesitan Docker? | Aprobada | En CI, que es la verificación oficial. Ver `plan.md`, "Pruebas". |

## Historias de usuario: fase 2

### HU-01 Consultar activos por página
- Dado que hay 25 activos, cuando pido `GET /api/v1/assets?page=0&size=20`, entonces recibo 200 con 20 elementos y `totalElements` = 25.
- Dado que no existe el activo 999, cuando lo consulto, entonces recibo 404 `ASSET_NOT_FOUND`.

### HU-02 Editar un activo
- Dado un activo `ACTIVE`, cuando envío `PUT` con datos válidos, entonces recibo 200, los cambios persisten, `createdAt` no cambia y `updatedAt` avanza.
- Dado un nombre vacío o de más de 255 caracteres, cuando creo o edito, entonces recibo 400 `VALIDATION_ERROR` con el campo `name`.
- Dado un activo `DECOMMISSIONED`, cuando intento editarlo, entonces recibo 409 `ASSET_DECOMMISSIONED`.
- Dado `status: DECOMMISSIONED` en el cuerpo, cuando creo o edito, entonces recibo 400: la baja tiene su propia operación.

### HU-03 Dar de baja un activo
- Dado un activo sin incidentes activos, cuando lo doy de baja, entonces recibo 200, su estado es `DECOMMISSIONED` y la fila sigue existiendo.
- Dado un activo ya dado de baja, cuando repito la operación, entonces recibo 409 `ASSET_DECOMMISSIONED`.
- Dado un activo con un incidente `OPEN` o `IN_PROGRESS`, cuando lo doy de baja, entonces recibo 409 `ASSET_HAS_ACTIVE_INCIDENTS` y su estado no cambia.

### HU-04 Crear un incidente
- Dado título y severidad válidos, cuando creo el incidente, entonces recibo 201, encabezado `Location` con la ruta relativa `/api/v1/incidents/{id}`, estado `OPEN` y `slaDueDate` nulo. Un `status` enviado por el cliente se ignora.
- Dado que falta el título o la severidad, entonces recibo 400 `VALIDATION_ERROR` con el campo.
- Dado un `assetId` inexistente, entonces recibo 404 `ASSET_NOT_FOUND`; si está dado de baja, 409 `ASSET_DECOMMISSIONED`. El activo es opcional.

### HU-05 Listar y filtrar incidentes
- Dado que hay incidentes de varios estados, cuando filtro por `status=OPEN&severity=HIGH`, entonces solo recibo los que cumplen ambas condiciones.
- Dado que no indico orden, entonces llegan del más nuevo al más antiguo.
- Dado `size=101`, `page=-1` o un estado inexistente, entonces recibo 400 `VALIDATION_ERROR`.

### HU-06 Asignar un incidente
- Dado un incidente `OPEN` o `IN_PROGRESS`, cuando asigno o reasigno un responsable, entonces recibo 200 con el nuevo `assignee` y el estado no cambia.
- Dado un incidente `RESOLVED` o `CLOSED`, entonces recibo 409 `INCIDENT_NOT_ASSIGNABLE`.

### HU-07 Cambiar el estado de un incidente
- Dada una transición permitida en la tabla de `plan.md`, cuando la solicito, entonces recibo 200 con el nuevo estado.
- Dada cualquier otra, incluido el mismo estado, entonces recibo 409 `INVALID_STATUS_TRANSITION` y nada cambia.
- Dado que paso a `RESOLVED` o `CLOSED`, entonces se registra `resolvedAt` o `closedAt`.
- Dado un incidente `RESOLVED`, cuando lo reabro a `IN_PROGRESS`, entonces recibo 200 y `resolvedAt` queda nulo.
- Dadas dos modificaciones simultáneas sobre la misma versión, entonces una se guarda y la otra recibe 409 `CONCURRENT_MODIFICATION`.

### HU-08 Recibir errores uniformes
- Dado cualquier error generado por `core-service`, entonces la respuesta es `application/problem+json` con `status`, `title`, `detail`, `instance` y `code`.
- Dado un error inesperado, entonces recibo 500 `INTERNAL_ERROR` sin traza, SQL ni nombres de clases; el detalle queda solo en el log.

## Historias de usuario: fases 3 a 5
Se detallan al iniciar cada fase.

| ID | Historia | Criterio mínimo |
|---|---|---|
| HU-09 | Entrar con mi cuenta y actuar según mi rol | Sin token: 401. Con un rol sin permiso: 403, en gateway y en core |
| HU-10 | Saber quién cambió qué | Cada escritura deja usuario, fecha, valor anterior y nuevo |
| HU-11 | Gestionar activos e incidentes desde la web | Un usuario inicia sesión, crea un incidente y lo cierra |
| HU-12 | Tener un plazo según severidad | Un incidente `CRITICAL` vence 4 h después de su creación; `HIGH` 8 h, `MEDIUM` 24 h, `LOW` 72 h; valores configurables |
| HU-13 | Recibir un correo cuando se vence un SLA | Un vencimiento genera un solo correo, aunque la tarea se repita o el primer envío falle |
| HU-14 | Que el monitoreo abra incidentes | Dos alertas iguales del mismo activo quedan en un incidente |
| HU-15 | Operar y recuperar el sistema | Una restauración de respaldo recupera los datos en un ambiente limpio |

## Requisitos no funcionales
- **RNF-01 Seguridad:** no exponer la API a Internet ni cargar datos reales hasta cerrar la fase 3. Consultas siempre parametrizadas. No registrar cuerpos de solicitudes en logs.
- **RNF-02 CORS:** el gateway no acepta cualquier origen (`*`). Cumplido con T12; debe mantenerse, porque sin login una página web abierta en el mismo equipo podría leer y modificar los datos.
- **RNF-03 Rendimiento:** todo listado está paginado, con máximo de 100 por página. Tiempo de respuesta y volumen esperado: [POR DEFINIR]; recomiendo medir en la fase 5 antes de fijar una meta.
- **RNF-04 Fechas:** se guardan con zona horaria y la API responde en UTC (ISO 8601).
- **RNF-05 Accesibilidad:** aplica desde el frontend. Nivel: [POR DEFINIR]; recomiendo WCAG 2.2 AA.

## Supuestos
1. Cambiar `GET /assets` de lista a página no rompe a nadie, porque aún no hay frontend.
2. Los datos locales actuales son de prueba y sus fechas están en UTC.
3. Límites propuestos: descripción 5.000 caracteres, responsable 100, página 20 por defecto y 100 como máximo.
4. Dar de baja un activo es definitivo en la fase 2.
5. `ipAddress` sigue siendo texto opcional (máximo 255), sin validar su formato.
