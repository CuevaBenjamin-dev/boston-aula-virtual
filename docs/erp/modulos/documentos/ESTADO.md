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
| Verificación y pruebas | Completada | El piloto de incorporación de 17 libretas fue confirmado por el propietario. En V17 se verificó que Coordinación y Dirección pueden consultar la confirmación de tutoría del lote existente. Sigue pendiente la validación manual de la firma y su publicación. [Memoria técnica](MEMORIA_TECNICA_SIAGIE.md#permisos-operativos-siagie). |

La política v1.53 limita el PDF firmado a superponer imágenes. Se revirtió la corrección masiva tras respaldar y verificar las primeras versiones. Las 111 primeras ediciones están vigentes y la revisión visual individual queda a cargo del propietario. [Memoria técnica](MEMORIA_TECNICA_SIAGIE.md#reversión-y-geometría-de-solo-imágenes--coordinación-v153).

## Incremento 4

| Verificación | Estado | Evidencia y pendiente |
|---|---|---|
| Requisitos | Completada | v1.50 define la emisión aleatoria y la custodia local. Se conserva la consulta de la última edición propia sin matrícula vigente. |
| Análisis funcional | Completada | Acceso documental independiente de lo académico, con control de propiedad, publicación y estado de la cuenta en cada solicitud. |
| Arquitectura | Completada | Identidad valida la cuenta, ERP autoriza el PDF de SeaweedFS y Aula entrega la información a la sesión. Se reutiliza la vista de publicaciones de V17. |
| Implementación | Completada | V9 en Identidad, alta y recuperación con temporal, custodia local y habilitación de las 17 cuentas estudiantiles existentes. |
| Verificación y pruebas | En progreso | Pruebas focalizadas y migración local verificadas. Las 17 publicaciones se conservaron. Pendiente el primer acceso manual real. [Memoria técnica](MEMORIA_TECNICA_SIAGIE.md#contraseñas-temporales-estudiantiles--coordinación-v150). |

En v1.58 el acceso estudiantil documental pasa al registro familiar excepcional. La matrícula ordinaria conserva su entrega de contraseña temporal y cambio obligatorio. [Memoria técnica](MEMORIA_TECNICA_SIAGIE.md#registro-familiar-excepcional--coordinación-v158).
