---
name: cerrar-fase
description: Cierra una fase de Asthor - contrasta tasks.md con la evidencia, verifica, audita seguridad, revisa documentación y propone los commits. Usar cuando se pida cerrar o revisar el cierre de una fase.
argument-hint: "[número de fase]"
---

# Cerrar fase

Fase: `$ARGUMENTS`. Si viene vacío, usa la primera fase de `tasks.md` con tareas pendientes.

1. **Tareas:** contrasta cada tarea de la fase con archivos y pruebas. Clasifícala en comprobada, incompleta o pendiente de CI o Docker.
2. **Verificación:** usa la skill `verificar-asthor`.
3. **Revisión en paralelo:** lanza `revisor-seguridad` con el alcance de la fase y `qa` con sus criterios de aceptación (solo cobertura, sin escribir). Si la fase no tiene historias de usuario, omite `qa`.
4. **Correcciones:** un hallazgo crítico o alto bloquea el cierre. Preséntalo con su agente responsable; no amplíes el alcance.
5. **Documentación:** si cambiaron comandos, API o arquitectura, encarga la actualización a `documentador`.
6. **Marcado:** marca `[x]` solo lo comprobado. Lo que depende de CI queda pendiente hasta ver la ejecución en verde.
7. **Commits:** propone grupos por tema con sus archivos exactos y un mensaje Conventional Commits en inglés. Comprueba que no incluyan `.env` ni archivos generados. No ejecutes `git add`, `commit` ni `push`.

Entrega: veredicto (lista, lista con pendientes o bloqueada), tareas y evidencia, hallazgos, commits propuestos y la pregunta de aprobación al usuario.
