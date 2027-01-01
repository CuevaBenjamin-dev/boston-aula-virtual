# Estado — Personas

| Verificación | Estado | Evidencia | Pendiente / dependencia |
|---|---|---|---|
| Requisitos | Completada | [RF, RNF, RI-PER-001–037 y trazabilidad](ESPECIFICACION.md), [política transversal](../../POLITICAS_TRANSVERSALES.md) e [informe de auditoría](../../RESULTADO_CIERRE_REQUISITOS_PERSONAS_PARA_CHATGPT.md). | Decisiones funcionales D1–D5 y P1–P6 incorporadas; obligaciones operativas anteriores a datos reales y diferencias técnicas asignadas a verificaciones posteriores. |
| Análisis funcional | En progreso | [CU-PER-01–07 y criterios](ESPECIFICACION.md#4-actores-y-casos-de-uso). | Detallar flujos de corrección excepcional, alcance/revocación de contactos, información pendiente y permisos por operación con contratos de Identidad, Matrículas y Asignaciones. |
| Arquitectura | En progreso | [Diseño](ARQUITECTURA.md), [V2](MODELO_DATOS.md), [test modular](../../../../apps/erp/api/src/test/java/pe/boston/erp/arquitectura/ArquitecturaModularTest.java). | Migración correctiva para documento histórico, modelar alcances y catálogos, aprobar diseño físico; separar DTO HTTP y revisar `contratos/`/`@NamedInterface`. |
| Implementación | En progreso | [V2](../../../../apps/erp/api/src/main/resources/db/migration/V2__personas.sql), [V3](../../../../apps/erp/api/src/main/resources/db/migration/V3__mvp_oferta_matriculas.sql), [API](../../../../apps/erp/api/src/main/java/pe/boston/erp/personas/api/PersonasController.java), [ERP Web](../../../../apps/erp/web/src/modules/personas/PersonasModulo.tsx). | Alinear unicidad histórica y alcances con requisitos; completar integración efectiva con Identidad/Aula y controles de datos reales. |
| Verificación y pruebas | En progreso | [Resultados históricos y escenarios futuros](PRUEBAS.md). | Ejecutar escenarios nuevos, seguridad y contratos, WCAG 2.2 AA, navegador, rendimiento HTTP y pruebas de capas. |

Estados admitidos: Pendiente, En progreso, Bloqueada, Completada. La Verificación 1 cierra únicamente la definición funcional aprobada y trazable según el [estándar](../../ingenieria/ESTANDAR_VERIFICACION.md). No certifica implementación, pruebas ni cumplimiento legal/operativo para datos reales; las verificaciones 2–5 conservan sus pendientes.

El incremento del 19/11/2026 aplicó decisiones funcionales posteriores a la revisión MODULA 532 (campos mínimos y roles ERP). El estado formal de Requisitos arriba corresponde a su cierre anterior; esta diferencia debe reconciliarse en MODULA sin presentar la implementación como nueva aprobación.

## Eliminación de registros incorrectos

| Verificación | Estado | Evidencia |
|---|---|---|
| Requisitos | Completada | La eliminación se solicita explícitamente al resolver las dependencias de una ficha incorrecta. Los vínculos cerrados y el historial institucional se conservan en auditoría. |
| Análisis funcional | Completada | La regla anterior exigía que el único evento fuera el alta. La emisión agrega un evento docente y vincula un certificado. La cuenta laboral se crea de forma síncrona en Identidad y puede existir aunque no figure en la bandeja de integraciones de Personas. |
| Arquitectura | Completada | `PersonasServicio.eliminarRegistroIncorrecto`, `PersonasRepositorio.dependenciasDeEliminacion` y el contrato `PersonasParaCuentas` mantienen la decisión bajo bloqueo de ficha. Identidad confirma la presencia de cualquier cuenta mediante `GET /api/identidad/integracion/v1/cuentas/{persona}/vinculos`. ERP V30 conserva condiciones, vínculos cerrados y eventos en `per_eliminaciones.historial`. |
| Implementación | Completada | `PersonasModulo.tsx` envía `X-Confirmacion: ELIMINAR` con `DELETE /api/erp/v1/personas/{id}`. Se muestran las dependencias pendientes. La operación se detiene si Identidad no confirma el estado o si una restricción de integridad protege información vinculada. |
| Verificación y pruebas | Completada en el piloto | Chrome de escritorio con datos sintéticos confirmó el bloqueo por certificado publicado, el descarte auditado, el retiro administrativo de una cuenta sin uso, la eliminación explícita y la conservación del historial. Pasó `ArquitecturaModularTest` y el propietario aprobó la revisión manual. ERP V30 se desplegó en `1b3950c`. La API productiva de Personas rechazó solicitudes anónimas. [Evidencia del corte](../../../operacion/PRODUCCION.md#despliegue-de-personas-y-certificados-de-trabajo-v30). |

En Cuentas de Boston Identidad, un administrador puede suspender y retirar una cuenta docente de prueba originada por una emisión, después de resolver sus certificados. `POST /api/erp/v1/administracion/cuentas/{id}/retiro-laboral` exige `RETIRAR`. Identidad vuelve a comprobar origen, suspensión, auditoría de uso y otras cuentas vinculadas. El retiro conserva la cuenta inactiva en auditoría, libera el usuario y desvincula la ficha. Las cuentas con uso, vínculos compartidos y fichas con documentación o uso institucional quedan fuera de este procedimiento.
