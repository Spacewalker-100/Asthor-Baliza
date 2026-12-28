# Plan técnico 001: Asthor Baliza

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
- Reabrir bloquea la fila del activo y responde 409 `ASSET_DECOMMISSIONED` si está dado de baja (D8).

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
| 400 | `VALIDATION_ERROR` (campos y parámetros, incluidos caracteres que PostgreSQL no puede guardar), `MALFORMED_REQUEST` (JSON ilegible, enum inválido o id decimal en el cuerpo) |
| 403 | `FORBIDDEN_ORIGIN`, `INVALID_HOST` (los emite el gateway) |
| 413 | `PAYLOAD_TOO_LARGE`: más de 64 KB (gateway) |
| 404 | `ASSET_NOT_FOUND`, `INCIDENT_NOT_FOUND`, `RESOURCE_NOT_FOUND` (ruta inexistente) |
| 405 / 415 | `METHOD_NOT_ALLOWED` / `UNSUPPORTED_MEDIA_TYPE` |
| 409 | `ASSET_DECOMMISSIONED`, `ASSET_HAS_ACTIVE_INCIDENTS` (D2), `INVALID_STATUS_TRANSITION`, `INCIDENT_NOT_ASSIGNABLE`, `CONCURRENT_MODIFICATION` |
| 500 | `INTERNAL_ERROR` |
| Otros 4xx | Nombre del estado HTTP, por ejemplo `NOT_ACCEPTABLE` (406) |

`CONCURRENT_MODIFICATION` cubre también una espera de bloqueo de más de 5 s. Los demás errores del gateway, por ejemplo con el core caído, se unifican en la fase 3. `ALLOWED_ORIGINS` solo autoriza escrituras: el frontend necesitará además CORS. La carga CSV necesitará su propio límite de tamaño.

## Pruebas
- `mvnw test`: unitarias y `@WebMvcTest`, sin Docker. Las pueden ejecutar los agentes.
- `mvnw verify`: agrega las de integración (`*IT`, plugin Failsafe) con Testcontainers 2 (`testcontainers-postgresql`, `testcontainers-junit-jupiter`) y `spring-boot-testcontainers`, conectadas mediante `@ServiceConnection`. Requiere Docker.
- H2 se elimina: `V2` y los tipos con zona horaria deben probarse en PostgreSQL real.
- La imagen de prueba usa la misma versión mayor de PostgreSQL que Supabase: 17, según `major_version` en `supabase/config.jsonc`.

**D4, dónde ejecutar `verify`:** en CI (aprobado). En tu equipo Docker requiere `sudo`, y ejecutar Maven con `sudo` volvería a dejar archivos de `root` en `target/`. Por eso `verificar.sh` usa Podman sin `sudo` para correr las mismas pruebas en tu equipo.

## Decisiones técnicas
| Decisión | Motivo |
|---|---|
| Spring Boot 4.2.1 y Spring Cloud 2026.0.1, con Java 21 | La rama 3 terminó su soporte gratuito; la 4.2 lo tiene hasta el 31-12-2027 |
| Rutas propias para baja, estado y responsable | Cada una tiene reglas distintas; un `PUT` general las mezclaría. Usan métodos que el gateway ya admite |
| Fechas con zona horaria desde ahora | El SLA se mide en horas; cambiarlo con frontend y datos reales costaría más |
| Guardar `resolved_at` y `closed_at` ya | No se podrían reconstruir después para medir el SLA |
| Bloqueo optimista en incidentes | En la fase 4 la tarea programada y las personas modificarán las mismas filas |

## Fase 2B: publicación e instalación

### Publicación
Un trabajo nuevo en `ci.yml`, que depende de `ci-ok` y corre solo con un push a `Master`. Así publica exactamente el commit que pasó la CI, sin otro workflow ni credenciales nuevas.

1. Lee la versión más reciente de `CHANGELOG.md` (`## [X.Y.Z] - fecha`). Si ya tiene Release, termina en verde.
2. Construye las dos imágenes, las analiza con Trivy y prueba con ellas la instalación limpia.
3. Publica esas mismas imágenes en GitHub Container Registry (GHCR), sin reconstruirlas: `ghcr.io/spacewalker-100/asthor-baliza-core-service` y `...-api-gateway`, con etiquetas `X.Y.Z` y `latest` (esta última, solo en versiones estables).
4. Crea la etiqueta `vX.Y.Z` y la Release, con las notas del changelog, los archivos de instalación y sus sumas SHA-256.

- Permisos `contents: write` y `packages: write` solo en ese trabajo, con el `GITHUB_TOKEN` del propio workflow.
- Hoy `ci.yml` cancela la ejecución anterior de la misma rama (`cancel-in-progress`). En `Master` no debe cancelar, o cortaría una publicación.
- Ambos servicios comparten una sola versión. Primera versión propuesta: `0.1.0`, precedida por `0.1.0-rc.1` para probar.
- Un paquete nuevo en GHCR nace privado. Mientras lo sea, instalar exige iniciar sesión en GHCR; hacerlo público lo decide el usuario.

**D6, qué dispara una versión (aprobada la opción A el 28-12-2026):**
| Opción | A favor | En contra |
|---|---|---|
| **A. Versión nueva en `CHANGELOG.md` (recomendada)** | Sin herramientas ni credenciales nuevas; conserva el changelog escrito a mano y al usuario como único autor de commits | Hay que elegir el número de versión |
| B. release-please | Calcula versión y changelog desde los commits | Con el `GITHUB_TOKEN` normal, su pull request no activa la CI: requiere otra credencial con escritura. Genera un changelog menos cuidado |
| C. Etiqueta manual | La más conocida | Un paso manual extra, y puede apuntar a un commit sin CI en verde |

### Instalación
Archivos nuevos en `deploy/`: `compose.yml` (imágenes publicadas y PostgreSQL 17 con versión menor y huella fijas, que Dependabot actualiza) e `install.sh`. El `docker-compose.yml` actual sigue siendo el de desarrollo.

- `install.sh` revisa los requisitos, genera la clave, escribe `.env` con permisos `600` y ejecuta `docker compose up -d --wait`.
- Nombre de proyecto propio y puerto configurable, para convivir con el entorno de desarrollo. Usa `127.0.0.1` por defecto.
- La base guarda sus datos en un volumen con nombre. El instalador nunca lo borra.
- La versión queda fija en la instalación; no usa `latest`.
- Actualizar es ejecutar el instalador de la versión nueva. Flyway migra al arrancar y no vuelve atrás: la guía pide respaldar antes.

### D5: login en la instalación simple (pendiente)
**Tensión:** en la fase 2B basta PostgreSQL, porque no hay login. Desde la fase 3 el login depende de Supabase Auth, y exigir el entorno completo de Supabase anularía la instalación simple.

| Opción | A favor | En contra |
|---|---|---|
| **A. PostgreSQL más solo el contenedor de Supabase Auth (recomendada)** | Mantiene la arquitectura aprobada y los mismos JWT que en la nube; funciona sin Internet | Un contenedor más, que hay que mantener actualizado. Falta probar roles de base, JWKS y creación del primer `ADMIN` |
| B. Proyecto en Supabase Cloud | Nada que operar para el login | Exige cuenta, Internet y configuración manual: deja de ser un comando |
| C. Supabase autoalojado completo | Es la modalidad documentada por Supabase | Su guía pide al menos 4 GB de RAM y trae servicios que no usamos |
| D. Login propio en `core-service` | Sin contenedores extra | Cambia la arquitectura aprobada y obliga a mantener contraseñas y recuperación de cuentas |

El repositorio de Supabase Auth documenta su ejecución solo con PostgreSQL, con migraciones propias, claves asimétricas y registro desactivable. No detalla los roles de base ni el JWKS. Por eso T56 lo prueba antes de construir la fase 3; si no resulta, se recomienda B.

En todos los casos, gateway y core reciben por configuración el emisor y la URL de JWKS. Las mismas imágenes sirven con Auth local o en la nube.

## Carga desde CSV (fase 3, propuesta)
**Ubicación:** fase 3, después de login, auditoría y pantalla de activos. Antes no se pueden cargar datos reales (RNF-01), y la vista previa rinde más en la web que en un comando.

`POST /api/v1/assets/import?dryRun=true|false`, `multipart/form-data` con `file`. `dryRun` es `true` por defecto. Para confirmar se reenvía el archivo con `dryRun=false`: el servidor no guarda nada entre ambos pasos y vuelve a validar todo. La ruta ya está cubierta por el gateway.

Columnas: `name`, `type`, `status` e `ipAddress` (opcional), con las reglas de `AssetRequest`. La web ofrece una plantilla.

Respuesta 200:
```json
{
  "dryRun": true, "totalRows": 3, "validRows": 1, "createdRows": 0,
  "duplicates": [{"row": 3, "name": "srv-01", "existingAssetId": 12, "firstRow": null}],
  "errors": [{"row": 4, "field": "type", "code": "INVALID_VALUE", "message": "Unknown asset type"}]
}
```
`row` es la fila de la planilla; el encabezado es la 1. `existingAssetId` indica un activo ya registrado; `firstRow`, una repetición dentro del archivo.

| HTTP | `code` | Cuándo |
|---|---|---|
| 400 | `IMPORT_FILE_INVALID` | Vacío, sin columnas obligatorias, ilegible o no UTF-8 |
| 400 | `IMPORT_INVALID_ROWS` | Se confirma un archivo con errores; incluye `errors` |
| 413 | `IMPORT_TOO_LARGE` | Supera 1 MB o 1.000 filas |

- **Concurrencia:** confirmar toma un bloqueo de PostgreSQL dentro de la transacción, de modo que dos cargas no se crucen.
- **Lectura:** Apache Commons CSV, porque comillas y saltos de línea dentro de un campo son fáciles de leer mal a mano.
- **Fórmulas:** un valor que empieza con `=` se guarda como texto. Si después se agrega exportar, habrá que neutralizarlo.

**D7, formato y repetidos (pendiente):** recomiendo solo CSV. Excel puede guardar como "CSV UTF-8" y el separador `;` queda cubierto. Leer `.xlsx` suma una biblioteca pesada y casos como hojas, fórmulas y archivos comprimidos maliciosos; se agrega si alguien lo necesita.
Para reconocer repetidos recomiendo el nombre, porque hoy es el único dato obligatorio que identifica al activo y no cambia el modelo. La alternativa es un código de inventario único: más preciso si hay equipos con el mismo nombre, pero agrega un campo, una migración y cambios a la API. `POST /assets` sigue aceptando nombres repetidos, según lo aprobado en la fase 2.

## Avisos de SLA (fase 4, propuesta)
- La misma tarea programada busca incidentes por avisar y vencidos; no hay componentes nuevos.
- La cola de correos distingue `SLA_WARNING` y `SLA_BREACH`, con una restricción única por incidente, tipo y plazo. Eso evita duplicados aunque la tarea corra en paralelo.
- Antes de enviar se comprueba que el incidente siga activo y que el aviso previo no haya quedado obsoleto porque el plazo venció.
- Frecuencia de la tarea: [POR DEFINIR]; recomiendo 1 minuto, muy por debajo de la ventana más corta propuesta (1 h).

## Idioma (propuesta)
- **API:** en inglés, con `code` estables. La interfaz traduce por `code`, nunca por `message`.
- **Errores por campo:** hoy `errors[]` trae solo `field` y `message`. En la fase 3 se agrega `code` (`REQUIRED`, `TOO_LONG`, `INVALID_VALUE`), sin quitar nada del contrato de la fase 2.
- **Correos del core:** textos en `messages_es.properties` mediante `MessageSource` de Spring.
- **Correos de Supabase Auth** (invitación, recuperación): usan las plantillas de ese servicio, que también se configuran en español.
- **Interfaz:** archivos de traducción desde la primera pantalla; la biblioteca depende de la tecnología que se elija en T32.
- **Manual:** Markdown en `docs/es/`; otro idioma se agrega como carpeta hermana.

## Lineamientos para las fases 3 a 5
- **Fase 3, JWT:** gateway y core validan firma, emisor, audiencia y expiración. Los roles no pueden salir de `user_metadata`, que el usuario puede editar. Fuente del rol: [POR DEFINIR]; recomiendo `app_metadata`. Desactivar el registro público.
- **Fase 3, errores de acceso:** `GlobalExceptionHandler` captura `Exception`; sin ajuste, un 403 de `@PreAuthorize` saldría como 500. Los 401 y 403 de la cadena de filtros necesitan su propio manejador para mantener `problem+json`. `SecurityConfig` pasa a denegar por defecto y sin sesión; CSRF sigue desactivado solo si el token viaja en `Authorization`, no en cookies.
- **Fase 3, base de datos:** el core deja de conectarse como `postgres` y usa un usuario propio con permisos solo sobre `asthor`.
- **Fase 3, frontend:** tecnología, colores e interfaz [POR DEFINIR] contigo al comenzar.
- **Fase 4:** tarea programada y cola de correos en PostgreSQL, sin infraestructura nueva. Proveedor SMTP, destinatarios y regla de escalamiento: [POR DEFINIR]. En local se usa el buzón de prueba de Supabase.
- **Trabajo asíncrono (desde la fase 4):** el aviso se guarda en la misma transacción que el cambio que lo origina (*outbox*) y un proceso lo envía con reintentos, tomando filas con `FOR UPDATE SKIP LOCKED`. No se usa Kafka ni RabbitMQ. Reconsiderar RabbitMQ si varios servicios deben consumir los mismos eventos, o si las mediciones muestran que PostgreSQL no da abasto; Kafka, si además hay que conservar y releer flujos grandes.
- **Fase 5, observabilidad:** Prometheus (métricas), Loki (logs), Grafana (paneles) y Alloy como recolector, porque Promtail terminó su soporte el 02-03-2026. Va en un Compose opcional con retención limitada: la instalación simple no lo exige.
- **Fase 5:** plan y región de Supabase, plataforma de despliegue, frecuencia y retención de respaldos: [POR DEFINIR]. Se despliegan las imágenes ya publicadas, sin reconstruirlas: primero en QA y, con aprobación manual, esa misma versión en producción.

## Riesgos
| Riesgo | Mitigación |
|---|---|
| Sin login, cualquier proceso del equipo puede operar la API local; volver a abrir CORS se lo permitiría también a sitios web externos | T12 quitó CORS `*`, pero eso no impide un `POST` simple desde otra página: el gateway rechaza además las escrituras con `Origin` no permitido y los `Host` desconocidos. La API sigue solo en `127.0.0.1` hasta la fase 3 |
| Las pruebas de integración locales usan Podman y la CI usa Docker | D4; la CI es la verificación oficial |
| Supabase local podría firmar los JWT con clave compartida, sin publicar una clave pública por JWKS | Primera tarea de la fase 3: verificarlo y configurar claves asimétricas |
| El emisor del JWT puede diferir entre `127.0.0.1` y la red de Docker | Configurar por separado emisor y URL de JWKS |
| Las fechas existentes no estaban en UTC | Son datos de prueba (supuesto 2); confirmar antes de aplicar `V2` |
| En la nube, Flyway puede fallar con un pooler en modo transacción | Usar conexión directa o modo sesión; probarlo en la fase 5 |
| Alguien instala una versión sin login y la expone a la red | `127.0.0.1` por defecto y advertencia en README y Release; versiones `0.x` hasta cerrar la fase 3 |
| El trabajo que publica puede escribir en el repositorio y en las imágenes | Permisos solo en ese trabajo y en `Master`; acciones fijadas por hash; revisión T55 antes de la primera versión estable |
| Supabase Auth no funciona bien separado del resto | T56 lo prueba primero; la alternativa es la opción B de D5 |
| Una instalación de la fase 2B no se actualiza limpiamente a la fase 3, que agrega Auth y otro usuario de base | T63 prueba esa actualización; hasta entonces solo hay datos ficticios |
| La aprobación manual de GitHub (*required reviewers*) no está disponible en repositorios privados con los planes Free, Pro o Team | Confirmar plan y visibilidad al planificar T44; si no aplica, desplegar a producción con un workflow que se inicia a mano |
| `README.md` y `README.es.md` se desalinean | Se actualizan en la misma tarea; la CI compara la cantidad de secciones y los bloques de comandos (T69) |
