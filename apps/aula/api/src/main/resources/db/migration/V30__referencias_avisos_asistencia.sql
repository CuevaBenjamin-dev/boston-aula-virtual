-- Referencias de navegación; el hecho y su autorización siguen en ERP.
ALTER TABLE notificaciones_asistencia ADD COLUMN registro_id uuid;
ALTER TABLE notificaciones_asistencia ADD COLUMN justificacion_id uuid;
ALTER TABLE notificaciones_asistencia ADD COLUMN salida_id uuid;
ALTER TABLE notificaciones_asistencia ADD COLUMN fecha date;
