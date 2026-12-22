-- Orden total para que una suspensión general posterior prevalezca sobre excepciones previas.
CREATE SEQUENCE ast_decision_orden_seq;
ALTER TABLE ast_excepciones ADD COLUMN orden bigint;
WITH anteriores AS (
  SELECT id,row_number() OVER (ORDER BY creado_en,id) AS numero FROM ast_excepciones
)
UPDATE ast_excepciones e SET orden=a.numero FROM anteriores a WHERE a.id=e.id;
SELECT setval('ast_decision_orden_seq',
  greatest(coalesce((SELECT max(orden) FROM ast_excepciones),0),1),
  EXISTS(SELECT 1 FROM ast_excepciones));
ALTER TABLE ast_excepciones ALTER COLUMN orden SET DEFAULT nextval('ast_decision_orden_seq');
ALTER TABLE ast_excepciones ALTER COLUMN orden SET NOT NULL;
-- Historial inmutable de decisiones; la tabla original sigue guardando la última por alcance.
CREATE TABLE ast_excepcion_decisiones (
  id uuid PRIMARY KEY,
  fecha date NOT NULL,
  seccion_id uuid REFERENCES ofe_secciones(id),
  lectivo boolean NOT NULL,
  motivo text NOT NULL,
  actor_sub text NOT NULL,
  decidido_en timestamptz NOT NULL,
  orden bigint NOT NULL UNIQUE
);
CREATE INDEX ast_excepcion_decisiones_fecha ON ast_excepcion_decisiones(fecha,orden DESC);
INSERT INTO ast_excepcion_decisiones(id,fecha,seccion_id,lectivo,motivo,actor_sub,decidido_en,orden)
SELECT id,fecha,seccion_id,lectivo,motivo,actor_sub,creado_en,orden FROM ast_excepciones;
-- La reapertura sin hechos afectados no exige motivo; suspender siempre lo exige.
ALTER TABLE ast_excepciones DROP CONSTRAINT ast_excepciones_motivo_check;
ALTER TABLE ast_excepciones ADD CONSTRAINT ast_excepciones_motivo_check
  CHECK (lectivo OR length(btrim(motivo))>0);

-- Vincula cada invalidación a la decisión que la causó, sin alterar el hecho original.
CREATE TABLE ast_invalidaciones_calendario (
  registro_id uuid NOT NULL REFERENCES ast_registros(id),
  decision_orden bigint NOT NULL,
  fecha date NOT NULL,
  seccion_id uuid NOT NULL REFERENCES ofe_secciones(id),
  actor_sub text NOT NULL,
  motivo text NOT NULL,
  invalidado_en timestamptz NOT NULL DEFAULT now(),
  recuperado_en timestamptz,
  PRIMARY KEY (registro_id,decision_orden)
);

CREATE TABLE ast_calendario_cambios (
  id uuid PRIMARY KEY,
  anio integer NOT NULL REFERENCES ast_calendarios(anio),
  version_anterior integer NOT NULL,
  version_nueva integer NOT NULL,
  anterior jsonb NOT NULL,
  nuevo jsonb NOT NULL,
  registros_invalidados integer NOT NULL,
  decision_orden bigint NOT NULL,
  motivo text,
  actor_sub text NOT NULL,
  ocurrido_en timestamptz NOT NULL DEFAULT now()
);
