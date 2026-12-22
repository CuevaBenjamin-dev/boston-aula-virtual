# Asistencia — modelo de datos

[Flyway V9](../../../../apps/erp/api/src/main/resources/db/migration/V9__asistencia.sql) añade calendarios y excepciones, tramos efectivos de matrícula, jornadas, borradores privados, registros oficiales, auditoría, operaciones idempotentes, justificaciones y eventos, metadatos de comprobantes, salidas y avisos pendientes. Los comprobantes binarios se almacenan en el servicio S3 ya existente; la base ERP conserva clave, tipo, tamaño y nombre.

El índice único parcial `(persona_id, fecha) WHERE valido` impide dos hechos oficiales válidos diarios y permite conservar versiones invalidadas. La exclusión temporal impide solapar tramos de una misma matrícula. Las marcas invalidadas no alimentan estadísticas ni pendientes.

[Flyway V29 de Aula](../../../../apps/aula/api/src/main/resources/db/migration/V29__avisos_asistencia.sql) contiene solo las notificaciones de Aula y su estado de lectura; no duplica el expediente ERP.

[ERP V10](../../../../apps/erp/api/src/main/resources/db/migration/V10__borradores_asistencia_por_actor.sql) separa borradores por actor y conserva versión base y huella de operación. [ERP V11](../../../../apps/erp/api/src/main/resources/db/migration/V11__decisiones_calendario_asistencia.sql) añade secuencia y archivo inmutable de decisiones lectivas, procedencia de invalidación y auditoría de cambios base sin reescribir V9; migra las excepciones anteriores al historial. [ERP V12](../../../../apps/erp/api/src/main/resources/db/migration/V12__adjuntos_asistencia_cinco_mb.sql) eleva solo la restricción de adjuntos de Asistencia a 5 000 000 bytes. [Aula V30](../../../../apps/aula/api/src/main/resources/db/migration/V30__referencias_avisos_asistencia.sql) incorpora referencias y fecha a avisos existentes, sin copia de hechos de asistencia.

Las invalidaciones anteriores a V11 carecen de procedencia suficiente para recuperación automática. Se conservan y siguen consultables como historia, sin atribuirles una causa inventada.
