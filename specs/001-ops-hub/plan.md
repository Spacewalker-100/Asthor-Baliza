# Plan técnico 001: Asthor Ops-Hub

## Stack y arquitectura
Cliente → `api-gateway` (:8080) → `core-service` (:8081) → Supabase (PostgreSQL + Auth). Java 21, Spring Boot 4.2.1, Spring Cloud 2026.0.1 (solo gateway), JPA y Flyway. Las reglas de base están en `CLAUDE.md`.

En `core-service`: controller → service → repository. Las reglas de negocio van en el servicio; las transiciones válidas, en `IncidentStatus`. La API expone DTO, nunca entidades.

### Consecuencias de Spring Boot 4 para la fase 2
- **JSON:** Jackson 3. Las clases se importan desde `tools.jackson` (`JsonMapper`); las anotaciones siguen en `com.fasterxml.jackson.annotation`.
- **Pruebas:** los starters están separados por tecnología (`spring-boot-starter-webmvc-test`, `spring-boot-starter-security-test`). `@WebMvcTest` está en `org.springframework.boot.webmvc.test.autoconfigure`.
- **Gateway:** su configuración va bajo `spring.cloud.gateway.server.webflux`.
- **`Location`:** el gateway ya no envía `Forwarded` ni `X-Forwarded-*` al core, salvo que se configure `trusted-proxies`. Una URL absoluta apuntaría a la dirección interna del core; por eso `POST /incidents` devuelve una ruta relativa, `/api/v1/incidents/{id}`.

## Modelo de datos (fase 2)
Migración nueva `V2__...sql`; `V1` no se edita.

**`assets`**
| Cambio | Detalle |
|---|---|
| `created_at` | Pasa a `TIMESTAMPTZ`, interpretando lo existente como UTC |
| `updated_at` | `TIMESTAMPTZ NOT NULL`; en filas existentes, igual a `created_at` |

**`incidents`**
| Cambio | Detalle |
|---|---|
| `created_at`, `sla_due_date` | Pasan a `TIMESTAMPTZ`, interpretando lo existente como UTC |
| `updated_at` | `TIMESTAMPTZ NOT NULL`; en filas existentes, igual a `created_at` |
| `assignee` | `VARCHAR(100)`, nulo (según D3) |
| `resolved_at`, `closed_at` | `TIMESTAMPTZ`, nulos |
| `version` | `BIGINT NOT NULL DEFAULT 0`, para bloqueo optimista |

**Índices en `incidents`**
| Índice | Uso |
|---|---|
| `(created_at DESC, id DESC)` | Listado sin filtros |
| `(status, created_at DESC)` | Filtro por estado y, en la fase 4, búsqueda de vencidos |
| `(asset_id)` | Filtro por activo y control de la baja |

No se indexan `severity` ni `assignee` hasta que una medición lo justifique.

En Java, las fechas pasan de `LocalDateTime` a `Instant`. En las entidades conviene reemplazar `@Data` por `@Getter`/`@Setter`: hoy `toString` y `hashCode` de `Incident` pueden cargar el activo sin querer.

## Transiciones de estado
| Desde \ Hacia | OPEN | IN_PROGRESS | RESOLVED | CLOSED |
|---|---|---|---|---|
| **OPEN** | No | Sí | No | No |
| **IN_PROGRESS** | No | No | Sí | No |
| **RESOLVED** | No | Sí (reabrir) | No | Sí |
| **CLOSED** | No | No | No | No |

- "No" responde 409 `INVALID_STATUS_TRANSITION`.
- No se exige responsable para avanzar.
- Al pasar a `RESOLVED` se fija `resolved_at`; a `CLOSED`, `closed_at`. Reabrir deja `resolved_at` en nulo.

## Contratos de API (fase 2)
Prefijo `/api/v1`. JSON, fechas ISO 8601 en UTC.

| Método y ruta | Cuerpo | Éxito | Errores propios |
|---|---|---|---|
| `POST /assets` | `AssetRequest` | 201 | 400 |
| `GET /assets?page&size` | | 200 página | 400 |
| `GET /assets/{id}` | | 200 | 404 |
| `PUT /assets/{id}` | `AssetRequest` | 200 | 400, 404, 409 |
| `POST /assets/{id}/decommission` | | 200 | 404, 409 |
| `POST /incidents` | `IncidentRequest` | 201 + `Location` relativa | 400, 404, 409 |
| `GET /incidents?status&severity&assetId&assignee&page&size&sort` | | 200 página | 400 |
| `GET /incidents/{id}` | | 200 | 404 |
| `PUT /incidents/{id}/assignee` | `{"assignee": "..."}` | 200 | 400, 404, 409 |
| `PUT /incidents/{id}/status` | `{"status": "IN_PROGRESS"}` | 200 | 400, 404, 409 |

**`AssetRequest`:** `name` (obligatorio, máx. 255), `type` y `status` (obligatorios; `status` no admite `DECOMMISSIONED`), `ipAddress` (opcional, máx. 255).
**Respuesta de activo:** esos campos más `id`, `createdAt`, `updatedAt`.

**`IncidentRequest`:** `title` (obligatorio, máx. 255), `severity` (obligatorio), `description` (opcional, máx. 5.000), `assetId` (opcional).

Respuesta de incidente:
```json
{
  "id": 101, "title": "Server high CPU", "description": null,
  "severity": "HIGH", "status": "OPEN", "assignee": null, "assetId": 1,
  "createdAt": "2026-12-27T15:00:00Z", "updatedAt": "2026-12-27T15:00:00Z",
  "slaDueDate": null, "resolvedAt": null, "closedAt": null
}
```

**Página:** `{"content": [], "page": 0, "size": 20, "totalElements": 0, "totalPages": 0}`, con un DTO propio para no depender del formato interno de Spring.
**Filtros:** un valor por parámetro, combinados con "y"; `assignee` busca coincidencia exacta.
**Orden:** `sort=createdAt,desc` (por defecto) o `createdAt,asc`; desempata por `id`. Otro campo da 400. No se ordena por severidad, porque guardada como texto quedaría en orden alfabético.

### Errores
Formato RFC 9457 mediante `ProblemDetail` de Spring, con `code` como propiedad adicional y `errors` solo en validaciones:
```json
{
  "type": "about:blank", "title": "Bad Request", "status": 400,
  "detail": "Validation failed", "instance": "/api/v1/incidents",
  "code": "VALIDATION_ERROR",
  "errors": [{"field": "title", "message": "Title is mandatory"}]
}
```

| HTTP | `code` |
|---|---|
| 400 | `VALIDATION_ERROR` (campos y parámetros), `MALFORMED_REQUEST` (JSON ilegible o enum inválido en el cuerpo) |
| 404 | `ASSET_NOT_FOUND`, `INCIDENT_NOT_FOUND`, `RESOURCE_NOT_FOUND` (ruta inexistente) |
| 405 / 415 | `METHOD_NOT_ALLOWED` / `UNSUPPORTED_MEDIA_TYPE` |
| 409 | `ASSET_DECOMMISSIONED`, `ASSET_HAS_ACTIVE_INCIDENTS` (D2), `INVALID_STATUS_TRANSITION`, `INCIDENT_NOT_ASSIGNABLE`, `CONCURRENT_MODIFICATION` |
| 500 | `INTERNAL_ERROR` |
| Otros 4xx | Nombre del estado HTTP, por ejemplo `NOT_ACCEPTABLE` (406) |

Los errores que genera el propio gateway, por ejemplo con el core caído, se unifican en la fase 3.

## Pruebas
- `mvnw test`: unitarias y `@WebMvcTest`, sin Docker. Las pueden ejecutar los agentes.
- `mvnw verify`: agrega las de integración (`*IT`, plugin Failsafe) con Testcontainers 2 (`testcontainers-postgresql`, `testcontainers-junit-jupiter`) y `spring-boot-testcontainers`, conectadas mediante `@ServiceConnection`. Requiere Docker.
- H2 se elimina: `V2` y los tipos con zona horaria deben probarse en PostgreSQL real.
- La imagen de prueba usa la misma versión mayor de PostgreSQL que Supabase: 17, según `major_version` en `supabase/config.jsonc`.

**D4, dónde ejecutar `verify`:** en CI (aprobado). En tu equipo Docker requiere `sudo`, y ejecutar Maven con `sudo` volvería a dejar archivos de `root` en `target/`. La alternativa es Docker sin root (*rootless*), que evita ese problema pero hay que configurarlo. Agregar tu usuario al grupo `docker` también sirve, aunque equivale a darle permisos de root.

## Decisiones técnicas
| Decisión | Motivo |
|---|---|
| Spring Boot 4.2.1 y Spring Cloud 2026.0.1, con Java 21 | La rama 3 terminó su soporte gratuito; la 4.2 lo tiene hasta el 31-12-2027 |
| Rutas propias para baja, estado y responsable | Cada una tiene reglas distintas; un `PUT` general las mezclaría. Usan métodos que el gateway ya admite |
| Fechas con zona horaria desde ahora | El SLA se mide en horas; cambiarlo con frontend y datos reales costaría más |
| Guardar `resolved_at` y `closed_at` ya | No se podrían reconstruir después para medir el SLA |
| Bloqueo optimista en incidentes | En la fase 4 la tarea programada y las personas modificarán las mismas filas |

## Lineamientos para las fases 3 a 5
- **Fase 3, JWT:** gateway y core validan firma, emisor, audiencia y expiración. Los roles no pueden salir de `user_metadata`, que el usuario puede editar. Fuente del rol: [POR DEFINIR]; recomiendo `app_metadata`. Desactivar el registro público.
- **Fase 3, base de datos:** el core deja de conectarse como `postgres` y usa un usuario propio con permisos solo sobre `asthor`.
- **Fase 3, frontend:** tecnología, colores e interfaz [POR DEFINIR] contigo al comenzar.
- **Fase 4:** tarea programada y cola de correos en PostgreSQL, sin infraestructura nueva. Proveedor SMTP, destinatarios y regla de escalamiento: [POR DEFINIR]. En local se usa el buzón de prueba de Supabase.
- **Fase 5:** plan y región de Supabase, plataforma de despliegue, frecuencia y retención de respaldos: [POR DEFINIR].

## Riesgos
| Riesgo | Mitigación |
|---|---|
| Sin login, cualquier proceso del equipo puede operar la API local; volver a abrir CORS se lo permitiría también a sitios web externos | T12 ya quitó CORS `*` y las pruebas del gateway verifican que no se envíe `Access-Control-Allow-Origin`. La API sigue solo en `127.0.0.1` hasta la fase 3 |
| Los agentes no pueden correr las pruebas de integración | D4; ninguna tarea se da por probada sin `verify` en verde |
| Supabase local podría firmar los JWT con clave compartida, sin publicar una clave pública por JWKS | Primera tarea de la fase 3: verificarlo y configurar claves asimétricas |
| El emisor del JWT puede diferir entre `127.0.0.1` y la red de Docker | Configurar por separado emisor y URL de JWKS |
| Las fechas existentes no estaban en UTC | Son datos de prueba (supuesto 2); confirmar antes de aplicar `V2` |
| En la nube, Flyway puede fallar con un pooler en modo transacción | Usar conexión directa o modo sesión; probarlo en la fase 5 |
