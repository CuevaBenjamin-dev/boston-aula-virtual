-- Los avances anteriores conservan su actor. No se infiere una versión base histórica.
ALTER TABLE ast_borradores DROP CONSTRAINT ast_borradores_pkey;
ALTER TABLE ast_borradores ADD CONSTRAINT ast_borradores_pkey
  PRIMARY KEY (seccion_id, fecha, persona_id, actor_sub);
ALTER TABLE ast_borradores ADD COLUMN base_registro_version integer;
ALTER TABLE ast_borradores ADD COLUMN etapa_version integer NOT NULL DEFAULT 0;
CREATE INDEX ast_borradores_actor_fecha ON ast_borradores (actor_sub, seccion_id, fecha);

-- Los registros previos de idempotencia no tienen huella verificable; se conservan.
ALTER TABLE ast_operaciones ADD COLUMN tipo text;
ALTER TABLE ast_operaciones ADD COLUMN huella text;
