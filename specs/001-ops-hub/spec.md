# Spec 001: Asthor Baliza

Fecha: 27-12-2026 · Actualizada: 28-12-2026 · Ver también `plan.md` y `tasks.md`
Estado: fase 2 aprobada el 28-12-2026. Lo agregado ese día para las demás fases (HU-16 a HU-20) es **propuesta** hasta que se apruebe su detalle.

## Problema
Los activos TI y sus incidentes necesitan un registro único, con responsable, estado, plazo de atención (SLA) y aviso cuando algo se vence. La fase 2 entrega la API de activos e incidentes; faltan login, pantallas, plazos y avisos.

Ya existen productos para esto. Asthor Baliza busca ser más cómodo y automatizable: instalar con un comando, cargar los activos que ya están en una planilla, avisar antes de que venza un plazo y publicar versiones sin pasos manuales.

## Usuarios
Uso personal. Los roles `ADMIN`, `TECNICO` y `LECTOR` se aplican desde la fase 3. En la fase 2 no hay login y la API solo escucha en `127.0.0.1`.

## Alcance
**Incluido en la fase 2 (próxima):** API de incidentes (crear, consultar, listar, asignar, cambiar estado), edición y baja de activos, errores uniformes, índices y pruebas con PostgreSQL real.

**Fases posteriores, en este orden:**

| Fase | Contenido |
|---|---|
| 2B | Publicación automática de versiones, instalación simple y README en dos idiomas |
| 3 | Login, roles, auditoría, frontend en español, carga de activos desde CSV e instalación con login |
| 4 | SLA, avisos antes y al vencer, correos en español e ingreso desde monitoreo |
| 5 | Observabilidad y despliegue con Supabase en la nube |

**Excluido:** más microservicios, Kafka, Kubernetes, borrado físico de activos o incidentes. También, hasta nueva decisión: importar Excel (`.xlsx`), actualizar activos existentes desde un archivo, exportar, idiomas distintos del español e imágenes para arquitecturas distintas de `amd64`. En la fase 2, además: editar título, descripción o severidad de un incidente, quitar un responsable sin reemplazarlo, comentarios, adjuntos y cálculo del SLA.

## Decisiones de la fase 2
Aprobadas por el usuario: D1 a D4 el 27-12-2026; D6 y D8 el 28-12-2026.

| ID | Pregunta | Estado | Decisión |
|---|---|---|---|
| D1 | ¿Se puede reabrir un incidente resuelto? | Aprobada | Sí, solo `RESOLVED` → `IN_PROGRESS`. `CLOSED` queda final. |
| D2 | ¿Se puede dar de baja un activo con incidentes `OPEN` o `IN_PROGRESS`? | Aprobada | No: responder 409 hasta resolverlos. |
| D3 | ¿Cómo se guarda el responsable antes de que exista login? | Aprobada | Texto libre `assignee`; en la fase 3 se agrega el UUID del usuario de Supabase Auth. |
| D4 | ¿Dónde corren las pruebas que necesitan Docker? | Aprobada | En CI, que es la verificación oficial. Ver `plan.md`, "Pruebas". |
| D6 | ¿Qué dispara una versión nueva? (fase 2B) | Aprobada | Llevar a `Master` un `CHANGELOG.md` con una versión nueva y la CI en verde; el resto es automático. |
| D8 | ¿Se puede reabrir un incidente si su activo está dado de baja? | Aprobada | No: responder 409 `ASSET_DECOMMISSIONED`. Cerrarlo sí se puede. |

## Decisiones pendientes
Las opciones y sus motivos están en `plan.md`.

| ID | Pregunta | Bloquea | Recomendación |
|---|---|---|---|
| D5 | ¿Cómo funciona el login en la instalación simple? | T27 y T63 | Incluir solo el servicio Auth de Supabase junto a PostgreSQL, si la prueba técnica T56 resulta |
| D7 | ¿Qué formato se importa y cómo se reconoce un activo repetido? | T59 | Solo CSV; se compara el nombre, sin distinguir mayúsculas ni espacios en los extremos |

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
- Dado un incidente `RESOLVED` cuyo activo está dado de baja, cuando intento reabrirlo, entonces recibo 409 `ASSET_DECOMMISSIONED` y nada cambia (D8).
- Dadas dos modificaciones simultáneas sobre la misma versión, entonces una se guarda y la otra recibe 409 `CONCURRENT_MODIFICATION`.

### HU-08 Recibir errores uniformes
- Dado cualquier error generado por `core-service`, entonces la respuesta es `application/problem+json` con `status`, `title`, `detail`, `instance` y `code`.
- Dado un error inesperado, entonces recibo 500 `INTERNAL_ERROR` sin traza, SQL ni nombres de clases; el detalle queda solo en el log.

## Historias de usuario: fase 2B (propuesta)

### HU-16 Publicar versiones automáticamente
- Dado un cambio en `Master` con una versión nueva en `CHANGELOG.md`, cuando la CI termina en verde, entonces se publican las imágenes de ambos servicios con esa versión y una Release de GitHub con las notas de esa sección.
- Dado que la CI falla, que Trivy encuentra una vulnerabilidad `CRITICAL` o `HIGH` corregible, o que la prueba de instalación falla, entonces no se publica nada.
- Dado que la versión ya tiene Release, entonces no se vuelve a publicar ni se reemplaza, y la CI sigue en verde.
- Dado que la publicación se corta a la mitad, cuando la repito, entonces se completa. La Release se crea al final, solo si están las dos imágenes.
- Dada una versión mal escrita (que no cumple SemVer) o sin notas, entonces la CI falla con un mensaje claro.
- Dado un pull request o un cambio en otra rama, entonces nunca se publica.
- Dada una versión preliminar (`-rc.N`), entonces se publica como tal y la etiqueta `latest` no cambia.
- Publicar no despliega: producción siempre requiere aprobación manual (fase 5).

### HU-17 Instalar con un comando
- Dado un equipo con Docker y Docker Compose, sin Java, Supabase CLI ni el código fuente, cuando ejecuto el instalador de una versión publicada, entonces `/actuator/health` responde `UP` por `127.0.0.1:8080` y puedo crear un activo.
- Dado que instalo, entonces la clave de la base se genera al azar, queda en un `.env` legible solo por su dueño y no se muestra en pantalla ni en logs. La base no publica puertos.
- Dada una instalación existente, cuando ejecuto el instalador otra vez, entonces se conservan los datos y la clave.
- Dado que existen los datos pero falta el `.env`, entonces el instalador se detiene sin tocar nada y explica cómo seguir.
- Dado que falta Docker o el puerto está ocupado, entonces termina con un error que dice qué corregir.
- Dada una versión anterior instalada, cuando instalo una más nueva, entonces las migraciones se aplican y los datos se conservan. Se prueba desde la segunda versión.
- Desde la fase 3: dada una instalación nueva, entonces puedo crear el primer `ADMIN` y entrar, sin registro público (según D5).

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
| HU-18 | Cargar mis activos desde un archivo (fase 3) | Detalle abajo |
| HU-19 | Recibir un aviso antes de que venza un SLA (fase 4) | Detalle abajo |
| HU-20 | Usar el producto en español (fases 2B a 5) | Detalle abajo |

### HU-18 Cargar activos desde CSV (propuesta)
- Dado un CSV con filas correctas y con errores, cuando pido la vista previa, entonces veo el total, las filas válidas, las repetidas y cada error con su número de fila y campo, y no se guarda nada.
- Dado un archivo sin errores, cuando confirmo, entonces se crean los activos y las filas repetidas se omiten e informan. Es todo o nada: si algo falla, no queda ninguno.
- Dado un archivo con errores, cuando confirmo, entonces recibo 400 `IMPORT_INVALID_ROWS` y no se guarda nada.
- Dado que importo dos veces el mismo archivo, incluso a la vez, entonces la segunda no crea activos.
- Dada una fila repetida dentro del archivo o igual a un activo registrado, aunque esté dado de baja, entonces se marca como repetida e indica con cuál coincide.
- Dado un archivo separado por `,` o `;`, con o sin BOM, entonces se lee igual, incluidos tildes y eñes.
- Dado un archivo vacío, sin las columnas obligatorias o que no está en UTF-8, entonces recibo 400 `IMPORT_FILE_INVALID`.
- Dado un archivo que supera el límite de tamaño o filas, entonces recibo 413 `IMPORT_TOO_LARGE`.
- Dado un usuario sin permiso, entonces recibo 403. Cada activo creado queda en la auditoría (HU-10).

### HU-19 Aviso antes del vencimiento (propuesta)
- Dado un incidente `OPEN` o `IN_PROGRESS`, cuando entra en la ventana de aviso de su severidad, entonces se envía un solo correo, aunque la tarea se repita, corra en paralelo o el primer envío falle.
- Dado que se resuelve antes de la ventana o antes del envío, entonces no se envía.
- Dado que el sistema estuvo detenido y el plazo ya venció, entonces solo se envía el aviso de vencimiento (HU-13).
- Dado que ya se envió el aviso previo y el plazo vence, entonces también se envía el de vencimiento.
- Ventana por severidad, configurable: [POR DEFINIR]; recomiendo avisar cuando quede el 25 % del plazo: `CRITICAL` 1 h, `HIGH` 2 h, `MEDIUM` 6 h, `LOW` 18 h.

### HU-20 Producto en español, listo para traducir (propuesta)
- Dado cualquier texto de la interfaz o de un correo, entonces viene de un archivo de traducción en español; una prueba falla si falta una clave.
- Dado un error de la API, entonces la interfaz lo muestra en español a partir de su `code`; la API sigue respondiendo en inglés.
- Dada una fecha en la interfaz o en un correo, entonces se muestra como dd-mm-aaaa, en la zona horaria configurada.
- Dado el repositorio, entonces `README.md` está en inglés y `README.es.md` en español, enlazados entre sí y con las mismas secciones y comandos.
- Dado un usuario nuevo, entonces cuenta con un manual en español que cubre instalación, carga de activos e incidentes.

## Requisitos no funcionales
- **RNF-01 Seguridad:** no exponer la API a Internet ni cargar datos reales hasta cerrar la fase 3. Consultas siempre parametrizadas. No registrar cuerpos de solicitudes en logs.
- **RNF-02 CORS:** el gateway no acepta cualquier origen (`*`). Cumplido con T12; debe mantenerse, porque sin login una página web abierta en el mismo equipo podría leer y modificar los datos.
- **RNF-03 Rendimiento:** todo listado está paginado, con máximo de 100 por página. Tiempo de respuesta y volumen esperado: [POR DEFINIR]; recomiendo medir en la fase 5 antes de fijar una meta.
- **RNF-04 Fechas:** se guardan con zona horaria y la API responde en UTC (ISO 8601).
- **RNF-05 Accesibilidad:** aplica desde el frontend. Nivel: [POR DEFINIR]; recomiendo WCAG 2.2 AA.
- **RNF-06 Publicación (propuesta):** solo el trabajo que publica tiene permiso de escritura, y solo en `Master`. Una versión publicada no se modifica: se corrige con otra. Las imágenes no contienen secretos.
- **RNF-07 Traducción (propuesta):** agregar un idioma no exige cambiar código, solo sumar archivos de traducción.

## Supuestos
1. Cambiar `GET /assets` de lista a página no rompe a nadie, porque aún no hay frontend.
2. Los datos locales actuales son de prueba y sus fechas están en UTC.
3. Límites propuestos: descripción 5.000 caracteres, responsable 100, página 20 por defecto y 100 como máximo.
4. Dar de baja un activo es definitivo en la fase 2.
5. `ipAddress` sigue siendo texto opcional (máximo 255), sin validar su formato.
6. La instalación de la fase 2B no tiene login: sirve para probar con datos ficticios y solo escucha en `127.0.0.1` (RNF-01).
7. Límites propuestos para importar: 1 MB y 1.000 filas por archivo; solo `ADMIN` puede hacerlo.
8. El idioma y la zona horaria se configuran por instalación, no por usuario. Valores propuestos: `es-CL` y `America/Santiago`.
