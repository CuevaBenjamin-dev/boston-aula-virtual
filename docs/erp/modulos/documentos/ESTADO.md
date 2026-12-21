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
| Verificación y pruebas | Completada | El propietario validó la incorporación real y las correcciones de visibilidad. Los ajustes finales del directorio y los estados visuales se verifican con [pruebas focalizadas](PRUEBAS.md#ajustes-finales-del-directorio-y-documentos). |

## Incremento 3A

| Verificación | Estado | Evidencia y pendiente |
|---|---|---|
| Requisitos | Completada | Registro y asociación autorizados a partir de v1.21. |
| Análisis funcional | Completada | Titular, versiones, tutorías, conciliación explícita y autorización por Dirección. |
| Arquitectura | Completada | V15 y V16 en PostgreSQL, PNG en SeaweedFS privado y API ERP. [Memoria técnica](MEMORIA_TECNICA_SIAGIE.md). |
| Implementación | Completada | Administración ERP de firmas, sellos y tutorías documentales. |
| Verificación y pruebas | Disponible para revisión | Diez versiones registradas localmente. La imagen de Dirección tiene autorización general para SIAGIE 2026 y las nueve firmas de tutores esperan conciliación. [Pruebas de 3A](PRUEBAS.md#incremento-3a). |
## Incremento 3B

| Verificación | Estado | Evidencia y pendiente |
|---|---|---|
| Requisitos | Completada | Carga, automatización, versiones y publicación privada autorizadas en v1.28. |
| Análisis funcional | Completada | Ámbitos, vigencia del año documental, confirmación de tutor y publicación por edición. [Especificación](ESPECIFICACION.md#incremento-3b--libretas-siagie). |
| Arquitectura | Completada | ERP V17, outbox de Identidad existente y SeaweedFS privado. [Modelo](MODELO_DATOS.md#v17--procesamiento-y-ediciones-siagie). |
| Implementación | Completada | Procesamiento persistente, firmado, correcciones y registro privado de publicación. El acceso familiar se reserva para el incremento 4. |
| Verificación y pruebas | Completada | Pruebas focalizadas, compilación y acceso autenticado local en V17 comprobados. El piloto manual del propietario queda pendiente. [Pruebas](PRUEBAS.md#incremento-3b). |
