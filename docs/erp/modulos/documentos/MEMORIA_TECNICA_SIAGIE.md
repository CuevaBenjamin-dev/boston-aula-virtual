# Memoria técnica · Documentos SIAGIE

Actualización del 18/12/2026. Continuidad BBS ERP y decisiones de coordinación v1.10. Rama de trabajo `feature/asistencia-cierre-f01-f05`, base `620dfe9`.

El incremento 1 implementa la API privada del diagnóstico, la recepción en SeaweedFS, los estados y trabajos persistentes de V13 y la conciliación de lectura. Tras la aprobación explícita de la [maqueta](PROPUESTA_INTERACTIVA_SIAGIE.html) y la memoria de coordinación v1.12, ERP Web integra el flujo en Documentos, con progreso por archivo y recuperación del lote activo. El módulo se dejó operativo en el ERP local con imágenes compiladas de la base más los cambios de Documentos. El alcance y métricas, incluida la variante de segundo de primaria con espacio limitado, están en [Pruebas](PRUEBAS.md).

Decisiones recientes reservadas para incrementos posteriores: incorporar estudiantes históricos 2026 con faltantes pendientes de regularización, registrar tutores provisionales y tutorías flexibles, distinguir acceso documental permanente de matrícula vigente y suspensión explícita, admitir publicación automática o confirmada, y conservar patrones de firma corregidos y verificados con su versión. Este incremento no cambia cuentas, matrículas ni oferta, ni habilita publicación o aprendizaje. La activación privada y los permisos productivos siguen pendientes.

MODULA rev. 532 es la última base local revisada. Se preparó el [paquete CLARO](MODULA_CLARO_SIAGIE_INCREMENTO_1.json) para validar en la instancia sin modificar los requisitos existentes. Falta la vista previa de importación y la confirmación. El siguiente incremento es la incorporación histórica y requiere autorización separada.
