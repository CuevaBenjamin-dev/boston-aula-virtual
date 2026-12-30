ALTER TABLE doc_siagie_estudiantes ALTER COLUMN codigo_siagie DROP NOT NULL;

CREATE TABLE doc_siagie_documentos_declarados (
  lote_id uuid NOT NULL,
  posicion smallint NOT NULL,
  persona_id uuid NOT NULL REFERENCES per_personas(id),
  actor_sub text NOT NULL,
  declarado_en timestamptz NOT NULL DEFAULT now(),
  PRIMARY KEY(lote_id,posicion),
  FOREIGN KEY(lote_id,posicion) REFERENCES doc_archivos_siagie(lote_id,posicion)
);

CREATE OR REPLACE FUNCTION per_validar_integridad_persona(p_id UUID) RETURNS void LANGUAGE plpgsql AS $$
DECLARE p per_personas%ROWTYPE;
BEGIN
  SELECT * INTO p FROM per_personas WHERE id=p_id;
  IF NOT FOUND THEN RETURN; END IF;
  IF NOT EXISTS (SELECT 1 FROM per_condiciones WHERE persona_id=p_id)
    AND NOT EXISTS (SELECT 1 FROM per_apoderamientos WHERE apoderado_id=p_id) THEN
    RAISE EXCEPTION 'Persona sin condición institucional: %', p_id USING ERRCODE='23514';
  END IF;
  IF NOT EXISTS (SELECT 1 FROM per_documentos WHERE persona_id=p_id AND periodo @> now())
    AND NOT EXISTS (SELECT 1 FROM per_identificaciones_provisionales i
      JOIN per_condiciones c ON c.persona_id=i.persona_id AND c.tipo='ESTUDIANTE'
      WHERE i.persona_id=p_id AND i.regularizada_en IS NULL) THEN
    RAISE EXCEPTION 'Persona sin identificación válida: %', p_id USING ERRCODE='23514';
  END IF;
  IF EXISTS (SELECT 1 FROM per_documentos WHERE persona_id=p_id AND periodo @> now())
    AND NOT EXISTS (SELECT 1 FROM per_documentos WHERE persona_id=p_id AND principal AND periodo @> now()) THEN
    RAISE EXCEPTION 'Persona con documentos, sin principal vigente: %', p_id USING ERRCODE='23514';
  END IF;
  IF EXISTS (SELECT 1 FROM per_identificaciones_provisionales WHERE persona_id=p_id AND regularizada_en IS NULL)
    AND EXISTS (SELECT 1 FROM per_documentos WHERE persona_id=p_id AND periodo @> now()) THEN
    RAISE EXCEPTION 'Identificación provisional pendiente junto con documento vigente: %', p_id USING ERRCODE='23514';
  END IF;
  IF EXISTS (SELECT 1 FROM per_condiciones WHERE persona_id=p_id AND tipo='ESTUDIANTE' AND periodo @> now())
    AND p.fecha_nacimiento IS NULL
    AND NOT EXISTS (
      SELECT 1 FROM doc_siagie_estudiantes h
      WHERE h.persona_id=p_id AND h.fecha_nacimiento_pendiente AND (
        EXISTS (SELECT 1 FROM per_documentos d WHERE d.persona_id=p_id AND d.periodo @> now()
          AND d.pais_emisor='PE' AND (d.tipo_codigo='DNI' OR (d.tipo_codigo='CE' AND d.numero_normalizado=h.codigo_siagie)))
        OR (h.codigo_siagie IS NOT NULL AND EXISTS (
          SELECT 1 FROM per_identificaciones_provisionales i WHERE i.persona_id=p_id
            AND i.regularizada_en IS NULL AND i.sustento_tipo='LIBRETA_SIAGIE_2026'))
      )
    ) THEN
    RAISE EXCEPTION 'Estudiante sin fecha de nacimiento: %', p_id USING ERRCODE='23514';
  END IF;
  IF NULLIF(btrim(p.telefono),'') IS NULL AND (
    EXISTS (SELECT 1 FROM per_condiciones WHERE persona_id=p_id
      AND tipo IN ('DOCENTE','PERSONAL_INSTITUCIONAL') AND periodo @> now())
    OR EXISTS (SELECT 1 FROM per_apoderamientos WHERE apoderado_id=p_id AND periodo @> now())
  ) THEN
    RAISE EXCEPTION 'Falta teléfono exigido por condición: %', p_id USING ERRCODE='23514';
  END IF;
END $$;
