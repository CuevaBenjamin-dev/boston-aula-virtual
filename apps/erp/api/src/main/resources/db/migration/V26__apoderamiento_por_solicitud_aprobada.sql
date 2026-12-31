ALTER TABLE per_personas ADD COLUMN origen_solicitud_familiar uuid;
ALTER TABLE per_personas DROP CONSTRAINT per_personas_apellidos_check;
ALTER TABLE per_personas ADD CONSTRAINT per_personas_apellidos_check
  CHECK (length(btrim(apellidos)) BETWEEN 1 AND 200
    OR (apellidos = '' AND origen_solicitud_familiar IS NOT NULL));

ALTER TABLE per_apoderamientos ADD COLUMN origen_solicitud_familiar uuid;
ALTER TABLE per_apoderamientos ALTER COLUMN sin_parentesco DROP NOT NULL;
ALTER TABLE per_apoderamientos ADD CONSTRAINT per_apoderamiento_origen_familiar
  CHECK (sin_parentesco IS NOT NULL
    OR (origen_solicitud_familiar IS NOT NULL AND nullif(btrim(verificador_sub),'') IS NOT NULL));
