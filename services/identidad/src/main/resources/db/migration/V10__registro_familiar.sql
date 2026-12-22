CREATE TABLE familiar_solicitudes (
  id uuid PRIMARY KEY,
  anio smallint NOT NULL CHECK (anio IN (2026, 2027)),
  recibido_en timestamptz NOT NULL DEFAULT now(),
  apoderado_dni varchar(8),
  apoderado_nombre varchar(200)
);

CREATE TABLE familiar_estudiantes (
  solicitud_id uuid NOT NULL REFERENCES familiar_solicitudes(id),
  dni varchar(8) NOT NULL,
  nombre varchar(200) NOT NULL,
  clave_hash text,
  estado text NOT NULL DEFAULT 'PENDIENTE' CHECK (estado IN
    ('PENDIENTE','HABILITADA','PERSONALIZADA','BLOQUEADA','CONFLICTO','ORIENTACION','RECHAZADA')),
  PRIMARY KEY (solicitud_id, dni),
  CHECK ((estado='PENDIENTE')=(clave_hash IS NOT NULL))
);
CREATE UNIQUE INDEX familiar_un_pendiente_por_estudiante ON familiar_estudiantes(dni) WHERE estado='PENDIENTE';

-- Los accesos históricos con clave inicial se reservan para el nuevo trámite.
-- Los restablecimientos de un administrador y las matrículas ordinarias conservan su recorrido.
WITH reservadas AS (
  UPDATE cuentas c SET activo=false,resguardo_siagie=true,sesion_version=sesion_version+1
  WHERE c.tipo='ESTUDIANTE' AND c.origen_siagie AND c.activo AND c.cambio_clave_obligatorio
    AND NOT c.bloqueo_administrativo AND NOT EXISTS (
      SELECT FROM auditoria_seguridad a WHERE a.cuenta_id=c.id AND a.accion='CLAVE_TEMPORAL_RESTABLECIDA'
    )
  RETURNING c.id,c.usuario
), recuperar AS (
  UPDATE recuperaciones SET usado_en=now() WHERE usado_en IS NULL AND cuenta_id IN (SELECT id FROM reservadas)
), autorizaciones AS (
  DELETE FROM oauth2_authorization WHERE principal_name IN (SELECT usuario FROM reservadas)
)
DELETE FROM spring_session WHERE principal_name IN (SELECT usuario FROM reservadas);
