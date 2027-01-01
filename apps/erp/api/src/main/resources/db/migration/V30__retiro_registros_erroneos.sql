ALTER TABLE doc_certificado_trabajo ALTER COLUMN persona_id DROP NOT NULL;
ALTER TABLE doc_certificado_trabajo ADD COLUMN descartado_en TIMESTAMPTZ;
ALTER TABLE doc_certificado_trabajo ADD COLUMN descartado_por TEXT;
ALTER TABLE doc_certificado_trabajo ADD CONSTRAINT doc_certificado_trabajo_descarte
  CHECK ((descartado_en IS NULL AND descartado_por IS NULL AND persona_id IS NOT NULL)
      OR (descartado_en IS NOT NULL AND descartado_por IS NOT NULL AND persona_id IS NULL AND publicado_en IS NULL));

ALTER TABLE per_eliminaciones ADD COLUMN historial JSONB NOT NULL DEFAULT '{}'::jsonb;
