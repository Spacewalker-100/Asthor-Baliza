---
name: verificar-asthor
description: Verifica Asthor de punta a punta - pruebas de ambos servicios en paralelo (incluida la integración con PostgreSQL), Compose, scripts y un recorrido de solo lectura por el gateway. Usar después de cambios de código o configuración, antes de proponer un commit y al cerrar una tarea o fase.
---

# Verificar Asthor

1. Desde la raíz del proyecto, ejecuta:
   ```bash
   bash .claude/skills/verificar-asthor/scripts/verificar.sh
   ```
   Para omitir el recorrido cuando el entorno no haga falta, agrega `--sin-entorno`.
2. Lee el resumen. Si algo dice `FALLA`, abre el log indicado y busca la causa; no repitas la ejecución esperando otro resultado.
3. Si el recorrido dice `NO PROBADO`, el entorno está abajo. Pide al usuario `sudo ./scripts/dev-up.sh`.
4. El recorrido usa los contenedores en marcha, que pueden tener código anterior. Si cambió código de producción o configuración, pide el mismo comando para reconstruirlos y repite.

Informa en una tabla: comprobación, resultado y evidencia. Lo no ejecutado se declara como no probado; Trivy solo se confirma en CI. Las pruebas `*IT` de `core-service` corren aquí con Podman sin `sudo`, pero la CI sigue siendo la verificación oficial. No corrijas nada dentro de esta skill.
