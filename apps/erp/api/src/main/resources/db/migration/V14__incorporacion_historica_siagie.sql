ALTER TABLE ofe_secciones ADD COLUMN solo_historica boolean NOT NULL DEFAULT false;
ALTER TABLE mat_matriculas ADD COLUMN origen_siagie_2026 boolean NOT NULL DEFAULT false;
ALTER TABLE mat_matriculas ADD CONSTRAINT mat_siagie_solo_2026 CHECK (
  NOT origen_siagie_2026 OR (anio=2026 AND estado='FINALIZADA')
);
CREATE UNIQUE INDEX mat_siagie_anual ON mat_matriculas(persona_id,anio) WHERE origen_siagie_2026;

CREATE TABLE doc_siagie_config (
  id boolean PRIMARY KEY DEFAULT true CHECK (id),
  habilitado boolean NOT NULL DEFAULT true,
  actualizado_por text,
  actualizado_en timestamptz NOT NULL DEFAULT now()
);
INSERT INTO doc_siagie_config DEFAULT VALUES;

CREATE TABLE doc_siagie_config_eventos (
  id uuid PRIMARY KEY,
  habilitado boolean NOT NULL,
  actor_sub text NOT NULL,
  ocurrido_en timestamptz NOT NULL DEFAULT now()
);

CREATE TABLE doc_siagie_estudiantes (
  persona_id uuid PRIMARY KEY REFERENCES per_personas(id),
  codigo_siagie text NOT NULL UNIQUE,
  codigo_modular text NOT NULL,
  origen uuid NOT NULL REFERENCES doc_lotes_siagie(id),
  fecha_nacimiento_pendiente boolean NOT NULL,
  creado_en timestamptz NOT NULL DEFAULT now()
);

CREATE TABLE doc_siagie_tutores (
  id uuid PRIMARY KEY,
  persona_id uuid UNIQUE REFERENCES per_personas(id),
  nombres text NOT NULL,
  apellidos text NOT NULL,
  clave_nombre text NOT NULL,
  datos_pendientes boolean NOT NULL,
  creado_en timestamptz NOT NULL DEFAULT now()
);
CREATE INDEX doc_siagie_tutores_por_nombre ON doc_siagie_tutores(clave_nombre);

CREATE TABLE doc_siagie_tutorias (
  seccion_id uuid PRIMARY KEY REFERENCES ofe_secciones(id),
  tutor_id uuid NOT NULL REFERENCES doc_siagie_tutores(id),
  actor_sub text NOT NULL,
  creado_en timestamptz NOT NULL DEFAULT now()
);

CREATE TABLE doc_siagie_incorporaciones (
  lote_id uuid NOT NULL,
  posicion smallint NOT NULL,
  estudiante_id uuid NOT NULL REFERENCES per_personas(id),
  matricula_id uuid NOT NULL REFERENCES mat_matriculas(id),
  tutor_id uuid REFERENCES doc_siagie_tutores(id),
  actor_sub text NOT NULL,
  confirmado_en timestamptz NOT NULL DEFAULT now(),
  PRIMARY KEY(lote_id,posicion),
  FOREIGN KEY(lote_id,posicion) REFERENCES doc_archivos_siagie(lote_id,posicion)
);

CREATE TABLE doc_siagie_cuentas (
  id uuid PRIMARY KEY,
  persona_id uuid NOT NULL,
  tipo text NOT NULL CHECK(tipo IN ('ESTUDIANTE','DOCENTE')),
  usuario text NOT NULL,
  UNIQUE(persona_id,tipo)
);

-- Una ficha histórica con DNI oficial puede existir antes de tener fecha de
-- nacimiento. La confirmación ordinaria de matrícula sigue exigiendo esa fecha.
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
      SELECT 1 FROM doc_siagie_estudiantes h JOIN per_documentos d ON d.persona_id=h.persona_id
      WHERE h.persona_id=p_id AND h.fecha_nacimiento_pendiente AND d.tipo_codigo='DNI'
        AND d.pais_emisor='PE' AND d.periodo @> now()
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

CREATE FUNCTION doc_siagie_regularizar_nacimiento() RETURNS trigger LANGUAGE plpgsql AS $$
BEGIN
  IF NEW.fecha_nacimiento IS NOT NULL THEN
    UPDATE doc_siagie_estudiantes SET fecha_nacimiento_pendiente=false
    WHERE persona_id=NEW.id AND fecha_nacimiento_pendiente;
  END IF;
  RETURN NEW;
END $$;
CREATE TRIGGER doc_siagie_nacimiento AFTER UPDATE OF fecha_nacimiento ON per_personas
  FOR EACH ROW EXECUTE FUNCTION doc_siagie_regularizar_nacimiento();
