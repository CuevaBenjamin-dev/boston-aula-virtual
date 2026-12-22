# Asistencia — pruebas y evidencia

| Matriz aprobada | Prueba automática focalizada | Verificación adicional |
|---|---|---|
| AST-T01/T04/T06 | [AsistenciaFlujoTest](../../../../apps/erp/api/src/test/java/pe/boston/erp/asistencia/AsistenciaFlujoTest.java): avance privado, versión/409, idempotencia, publicación y cierre con/sin marcas. | Concurrencia real de dos sesiones, recarga de Aula y padrón grande: pendientes. |
| AST-T02/T03/T05/T07 | Misma prueba: docente activo sin asignación, fechas vedadas, excepción parcial, tramos de traslado/retiro/reincorporación/finalización y regularización. | Cruce real de medianoche y cierre anual desde navegador: pendientes. |
| AST-T08/T09 | Misma prueba: permisos propios, ambos tipos de justificación, aprobación/rechazo, corrección obsoleta y dos salidas independientes; formato inválido y acceso ajeno a adjuntos rechazados. | Subida/descarga binaria S3 y avisos visibles en sesión estudiantil: pendientes. |
| AST-T10/T11 | Misma prueba: recordatorio deduplicado por docente/sección, token y actor inválidos; token real de servicio Aula→ERP obtuvo 200. `ErpClienteAsistenciaTest` confirma HTTP 503 cuando ERP está inaccesible. | Asignaciones futuras/inactivas, CSRF y revocación de sesión: pendientes. |
| AST-T12 | `ArquitecturaModularTest`, `MatriculasHttpTest`, `FinalizacionAnioTest`, `IntegracionInstitucionalTest`, pruebas focalizadas Aula/Identidad, builds ERP/Aula y `npm run test` Aula aprobados. | ERP Vitest: 22/24 pasan; dos fallos en Personas no modificadas (`Contacto rechazado`, `Vínculo desactivado`). |

## Incremento AST-F01–F05 (28/11/2026)

`mvn -q '-Dtest=AsistenciaFlujoTest,ArquitecturaModularTest' test` en ERP API: 15 pruebas de Asistencia y una de arquitectura aprobadas; Flyway V1–V12 aplicado en PostgreSQL Testcontainers aislado. Incluye borradores privados por actor, conflictos, recuperación de calendario con versión, paginación superior a 500 y mezcla de adjuntos válidos e inválidos con límite de 5 000 000 bytes. `AsistenciaAvisosTest` y `ErpClienteAsistenciaTest` en Aula API: dos pruebas aprobadas; Flyway V1–V30 aplicado en PostgreSQL aislado y avisos deduplicados con referencias. Las compilaciones ERP API, Aula API, ERP Web y Aula Web pasaron. `npm run test` Aula Web: 3/3; son pruebas de navegación, no pruebas funcionales de Asistencia.

`npm run test` ERP Web: 22/24; los dos fallos son casos existentes de Personas (`Contacto rechazado` y `Vínculo desactivado`) ajenos a este incremento. No se modificó Personas para forzar la suite. Pendientes: recorrido HTTP autenticado de descarga ERP/Aula y navegador por roles. La recuperación automática solo cubre invalidaciones con procedencia registrada desde V11; las históricas V9 no se reinterpretan.

Regresión focalizada adicional: `MatriculasHttpTest` 5/5, `FinalizacionAnioTest` 2/2 e `IntegracionInstitucionalTest` 1/1 en ERP; `AsistenciaAvisosTest` 1/1, `ErpClienteAsistenciaTest` 1/1, `IntegracionesArquitecturaTest` 2/2 e `IntegracionesSpringTest` 1/1 en Aula. Flyway Aula V1–V30 aplicado únicamente en PostgreSQL de prueba.

`npx vitest run src/modules/asistencia/AsistenciaModulo.test.tsx --reporter=dot`: 2/2. Verifica consulta sin resolución para Dirección, filtro de sección al servidor y envío del avance privado antes de publicar con fecha explícita. La suite ERP Web completa se ejecutó antes de añadir estos dos casos; no se volvió a repetir porque sus dos fallos de Personas son conocidos y ajenos.

El 30/11, tras exigir que la edición base revalide también el conteo de impacto, pasó `AsistenciaFlujoTest#edicionBaseRevalidaVersionEInvalidaSoloConMotivo` (1/1). ERP Web volvió a compilar y sus dos casos de Asistencia pasaron nuevamente. No se repitieron las suites completas.

También pasó `AsistenciaFlujoTest#cierreNoInventaGanadorEntreBorradoresContradictorios` (1/1): dos actores con marcas contradictorias para el mismo estudiante conservan ambos avances, el cierre no inventa una marca y la publicación posterior detecta el conflicto.

Tras ordenar los bloqueos entre escrituras de jornada y cambios de calendario, los casos de avance/cierre y de edición base pasaron juntos (2/2). La prueba con transacciones independientes concurrentes permanece pendiente; esta ejecución no demuestra por sí sola ausencia de interbloqueos bajo carga real.

`docker compose ps` no mostró servicios activos el 30/11. No se reconstruyeron contenedores ni se aplicaron V10–V12/V30 a las bases persistentes: se validó una actualización con registros en PostgreSQL aislado, pero no la disponibilidad de copias ni el estado de los volúmenes persistentes exigidos por `AGENTS.md` antes de ese despliegue. Las respuestas de navegador autenticado y los avisos reales entre aplicaciones siguen sin verificar.

`mvn -q '-Dtest=AsistenciaMigracionTest' test`: 1/1. En PostgreSQL aislado se aplicó V1–V9, se crearon un borrador, hecho oficial, justificación aprobada, adjunto y excepción, y luego se migró a V12. Los registros y autor original permanecieron; el nuevo índice permitió un segundo actor y el límite de 5 000 000 bytes quedó activo. Esta prueba reduce el riesgo de actualización, pero no equivale a una migración efectuada sobre los datos locales persistentes.

`AsistenciaFlujoTest#edicionBaseNoConservaAvanceDeDiaQueDejaDeSerLectivo`: 1/1. Al cambiar la base semanal, un avance privado sin marca oficial se retira del día que deja de ser lectivo; al habilitarlo de nuevo, no reaparece como publicación pendiente. El conteo de impacto visible sigue referido a marcas oficiales invalidadas.

`AsistenciaConcurrenciaTest`: 1/1. Dos operadores con avances contradictorios publicaron simultáneamente en transacciones independientes: solo uno confirmó el hecho oficial; el otro recibió conflicto y conservó su borrador. Después, una modificación de calendario mantuvo bloqueada la publicación pendiente hasta invalidar el día; la publicación recibió conflicto y no reactivó ni duplicó hechos. La prueba incluye bloqueos reales sobre PostgreSQL aislado, no una prueba de carga sostenida.

Regresión ERP final focalizada: `mvn -q '-Dtest=AsistenciaFlujoTest,AsistenciaConcurrenciaTest,AsistenciaMigracionTest,ArquitecturaModularTest' test` terminó sin fallos: 17 casos de flujo, uno de concurrencia, uno de migración V9→V12 y uno de arquitectura (20/20). Después se amplió el caso de concurrencia con la carrera calendario/publicación y volvió a pasar (1/1); no se repitió el lote completo.

`AdjuntosAsistenciaTest`: 1/1. Guardó, leyó y eliminó bytes reales en un contenedor efímero SeaweedFS S3, sin usar el volumen local. Esta prueba verifica el almacenamiento binario; el recorrido HTTP de subida/descarga y autorizaciones entre ERP y Aula aún requiere QA.

Tras la aprobación explícita de la [propuesta F02](PROPUESTA_INTERACTIVA_F02.html), se integró el calendario mensual en ERP Web. `npx vitest run src/modules/asistencia/AsistenciaModulo.test.tsx src/modules/asistencia/CalendarioAsistencia.test.tsx --reporter=dot`: 5/5. Verifica guardado base sin impacto en una operación, advertencia y motivo antes de invalidar, invalidación de la vista previa al cambiar parámetros y reapertura de varias secciones con recuperación por defecto. `npm run build` ERP Web pasó. Falta el recorrido visual y funcional autenticado en el navegador.

Tras incorporar a V11 el historial inmutable de decisiones lectivas, el mismo lote ERP de 20 pruebas volvió a pasar. La prueba de migración confirmó el traslado de una excepción V9 al historial, y la prueba de flujo comprobó que suspensión y reapertura sucesivas dejan tres decisiones consultables.

`AsistenciaFlujoTest#decisionesCalendarioSeEntreganComoJsonFechadoYConHistoria`: 1/1 tras corregir el contrato JSON de `fecha` a `AAAA-MM-DD`. El primer intento evidenció que `java.sql.Date` se serializaba como instante UTC, que no coincidía con la fecha escolar usada por el calendario mensual; se corrigió la consulta y se repitió con éxito. Este caso verifica además el orden y la conservación de dos decisiones sobre la misma fecha.
