# Memoria técnica · Documentos SIAGIE

Actualización del 18/12/2026. Continuidad BBS ERP y decisiones de coordinación v1.10. Rama de trabajo `feature/asistencia-cierre-f01-f05`, base `620dfe9`.

El incremento 1 implementa la API privada del diagnóstico, la recepción en SeaweedFS, los estados y trabajos persistentes de V13 y la conciliación de lectura. Tras la aprobación explícita de la [maqueta](PROPUESTA_INTERACTIVA_SIAGIE.html) y la memoria de coordinación v1.12, ERP Web integra el flujo en Documentos, con progreso por archivo y recuperación del lote activo. El módulo se dejó operativo en el ERP local con imágenes compiladas de la base más los cambios de Documentos. El alcance y métricas, incluida la variante de segundo de primaria con espacio limitado, están en [Pruebas](PRUEBAS.md).

Decisiones recientes reservadas para incrementos posteriores: incorporar estudiantes históricos 2026 con faltantes pendientes de regularización, registrar tutores provisionales y tutorías flexibles, distinguir acceso documental permanente de matrícula vigente y suspensión explícita, admitir publicación automática o confirmada, y conservar patrones de firma corregidos y verificados con su versión. Este incremento no cambia cuentas, matrículas ni oferta, ni habilita publicación o aprendizaje. La activación privada y los permisos productivos siguen pendientes.

MODULA rev. 532 es la última base local revisada. Se preparó el [paquete CLARO](MODULA_CLARO_SIAGIE_INCREMENTO_1.json) para validar en la instancia sin modificar los requisitos existentes. Falta la vista previa de importación y la confirmación. El siguiente incremento es la incorporación histórica y requiere autorización separada.

## Incremento 2 · incorporación histórica 2026

El propietario aceptó los cuatro diagnósticos y autorizó este incremento según la memoria v1.14, aplicando v1.5–v1.9. ERP V14 registra elegibilidad documental, tutorías, vínculos y trazabilidad. Las nuevas matrículas excepcionales quedan finalizadas desde su incorporación, con marca específica de origen. La fecha registrada corresponde a la incorporación en ERP. Las secciones creadas por Documentos quedan reservadas para esa finalidad. Una sección o matrícula ordinaria compatible se reutiliza sin reclasificarla.

La confirmación vuelve a contrastar datos institucionales en una transacción por PDF. El bloqueo anual coordina el flujo con Matrículas y las claves únicas evitan duplicados. Un conflicto de identidad impide esa incorporación y permite continuar con otras posiciones. Dirección controla el interruptor, con auditoría de sus cambios.

El reconciliador excluye las altas históricas de cursos, perfiles y listas académicas. Asistencia excluye estas matrículas de sus años y trayectoria. Una matrícula ordinaria posterior puede generar su proyección académica cuando cumple sus reglas. Para un estudiante con elegibilidad documental se usa la operación de Identidad que solo crea cuentas faltantes, también en reconciliaciones posteriores. Así se evita que la automatización cambie una contraseña o levante un bloqueo existente.

Identidad V8 deja las cuentas nuevas en resguardo, deshabilitadas y con cambio obligatorio. El formato inicial del estudiante es DNI. Para el tutor se concatenan el primer nombre y el primer apellido en minúsculas y sin tildes. Una colisión de usuario requiere intervención y deja ambas identidades intactas. Las cuentas existentes se reconocen por el UUID ERP y tipo. El resultado se confirma por el servicio de Identidad y se consulta desde el lote. La activación segura sigue pendiente. Las libretas, imágenes de firma, publicación y acceso privado desde Aula quedan fuera del incremento. MODULA sigue postergado.

La implementación, sus migraciones y las pruebas viven en la misma rama local. Las causas de revisión y el recorrido de comprobación figuran en [Pruebas](PRUEBAS.md).
