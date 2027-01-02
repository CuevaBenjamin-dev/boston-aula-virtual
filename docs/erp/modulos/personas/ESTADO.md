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

### Incidencia: cuenta vinculada que no aparece en Personas

**Mensaje exacto:** «La ficha tiene una cuenta vinculada en Identidad. Un administrador debe resolverla antes de eliminar.»

`PersonasServicio.eliminarRegistroIncorrecto` emite ese mensaje cuando el servicio de Identidad confirma una fila de `cuentas` con `referencia_erp` igual al UUID de la ficha. El vínculo cuenta para cualquier tipo y estado. Una caída de Identidad devuelve indisponibilidad. En la ficha, el panel «Cuenta docente de Aula» depende del historial de la condición Docente y consulta `erp_solicitudes_externas`. El alta laboral por certificado es síncrona y puede existir sin esa solicitud. La diferencia entre ambas fuentes explica por qué el bloqueo puede aparecer con el panel vacío u oculto.

**Caso confirmado en producción.** La consulta de solo lectura encontró una única cuenta `DOCENTE` vinculada al UUID, activa, sin bloqueo administrativo ni resguardo y con origen laboral. Su auditoría contiene un alta por certificado, cero inicios de sesión y cero otros eventos. La ficha existe y no tiene condiciones vigentes o no laborales, parentescos o apoderamientos sin cerrar, certificados laborales asociados ni solicitudes de integración. Se trata de un vínculo laboral todavía activo y ausente de la vista ERP. La consulta no suspendió, retiró ni eliminó registros.

**Detección rápida.** Tomar el UUID de la URL de la ficha. En transacciones `BEGIN READ ONLY`, verificar la ficha y los certificados vigentes o asociados en `erp_boston_nuevo`, y contar las filas de `identidad_boston.cuentas` por `referencia_erp`. Para cada coincidencia consultar `tipo`, `activo`, `bloqueo_administrativo`, `resguardo_siagie`, `origen_laboral` y los recuentos de eventos `CUENTA_DOCENTE_LABORAL_CREADA`, `CUENTA_SUSPENDIDA`, `LOGIN` y otros. Evitar hashes, datos privados y búsquedas únicamente por nombre o usuario. Si hay cero cuentas en el momento de la consulta, cotejar el UUID, el origen de datos del servicio y la hora del mensaje antes de atribuirlo a un vínculo residual.

**Resolución según lo observado.** Para una única cuenta laboral de prueba sin uso, un Administrador puede usar **Administración → Cuentas**, suspenderla si sigue activa y ejecutar **Retirar cuenta docente de prueba** cuando el ERP valide sus dependencias. El retiro libera la referencia y mantiene auditoría. Si la cuenta tiene uso, es compartida o corresponde a otro origen, revisar institucionalmente el vínculo y conservar la ficha hasta resolverlo por el procedimiento autorizado. Suspender una cuenta por sí solo deja la referencia intacta.

**Propuesta anterior para la visualización.** Consultar Identidad desde el panel de dependencias de Personas, con los permisos de lectura de la ficha, y mostrar tipo, estado y motivo del bloqueo. La intervención posterior automatizó el retiro desde Personas, como se describe abajo.

### Retiro coordinado desde Personas

ERP V31 convierte `per_eliminaciones` en el registro durable del retiro pendiente. Con la autorización y confirmación existentes, `PersonasServicio` verifica dependencias y consulta Identidad. Elimina la ficha y registra el pendiente en la misma transacción. Tras el commit, intenta el retiro por `PUT /api/identidad/integracion/v1/cuentas/{persona}/retiro-erp`. HTTP 202 indica que Identidad aún no confirmó. La integración periódica y la repetición del mismo DELETE reintentan la operación. El Aula rechaza las referencias eliminadas desde que ERP confirma su transacción.

Identidad V13 conserva la cuenta archivada y su auditoría, libera el usuario y la referencia, revoca sesiones, autorizaciones y recuperaciones, y registra el UUID retirado para impedir que se vuelva a aprovisionar. Se preservan las restricciones sobre documentos, asignaciones, matrículas y cuentas con privilegios institucionales. La auditoría de uso por sí sola no impide el retiro. Si falla la verificación inicial, se conserva la ficha. El seguimiento rápido consiste en consultar `per_eliminaciones.retirar_identidad`, `ident_retiros_erp`, el vínculo por UUID y el evento `CUENTA_RETIRADA_POR_ELIMINACION_ERP`; no registrar hashes ni contraseñas.

Para cesar o reactivar a un docente se cierra o vuelve a incorporar la condición Docente. Se conserva el origen laboral de la condición anterior y se evita reprovisionar esas cuentas. El ERP calcula la vigencia en cada solicitud de permisos del Aula.

| Verificación | Estado local | Evidencia |
|---|---|---|
| Requisitos y análisis | Completada | Se conservan historial, titularidad y confirmación explícita y se distingue el cese del retiro definitivo. |
| Arquitectura e implementación | Completada | Pasó `ArquitecturaModularTest`. ERP V31 e Identidad V13 se aplicaron tras respaldar el piloto. |
| Validación integrada | Completada | Chrome de escritorio verificó el retiro de una cuenta sintética utilizada, el rechazo de su sesión previa, la auditoría y el reintento idempotente. El propietario aprobó el piloto. Producción activó `7b36f26` con ERP V31. [Corte técnico](../../../operacion/PRODUCCION.md#despliegue-del-retiro-coordinado-y-permisos-del-aula). |
