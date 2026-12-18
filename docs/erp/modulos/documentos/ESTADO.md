# Estado · Documentos

| Verificación | Estado | Evidencia y pendiente |
|---|---|---|
| Requisitos | En progreso | Diagnóstico autorizado. [Paquete CLARO](MODULA_CLARO_SIAGIE_INCREMENTO_1.json) listo para revisión previa. Importación formal pendiente. |
| Análisis funcional | Completada | Flujo de diagnóstico del incremento 1 delimitado y [maqueta](PROPUESTA_INTERACTIVA_SIAGIE.html) aprobada el 18/12/2026. |
| Arquitectura | En progreso | [API](ARQUITECTURA.md), [estados y V13](MODELO_DATOS.md). Retención y límites externos para producción pendientes. |
| Implementación | Completada | Incremento 1 integrado y disponible en ERP local. Flyway aplicó V13 sobre la base existente. |
| Verificación y pruebas | En progreso | [Resultados](PRUEBAS.md) de UI, API local con OIDC, 50 PDF sintéticos, límites y preservación de datos. Queda la comprobación manual de la pantalla en una sesión real de navegador. |

## Incremento 2

| Verificación | Estado | Evidencia y pendiente |
|---|---|---|
| Requisitos | Completada | El propietario autorizó el alcance local tras aceptar los cuatro diagnósticos. MODULA quedó expresamente postergado. |
| Análisis funcional | Completada | [Confirmación histórica y reglas de conflicto](ESPECIFICACION.md#9-incorporación-histórica-2026). |
| Arquitectura | Completada | ERP V14, Identidad V8 y outbox existente. [Memoria técnica](MEMORIA_TECNICA_SIAGIE.md#incremento-2--incorporación-histórica-2026). |
| Implementación | Completada | Confirmación en Documentos, persistencia histórica, interruptor, cuentas en resguardo y separación de la proyección académica. |
| Verificación y pruebas | En progreso | [Pruebas automatizadas](PRUEBAS.md#incremento-2). Pendiente la revisión manual del propietario de la nueva confirmación. |
