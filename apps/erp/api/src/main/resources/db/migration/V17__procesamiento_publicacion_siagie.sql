CREATE TABLE doc_siagie_grupos (
  id uuid PRIMARY KEY,
  anio integer NOT NULL CHECK (anio BETWEEN 2000 AND 2100),
  nivel text NOT NULL CHECK (nivel IN ('PRIMARIA','SECUNDARIA')),
  grado integer NOT NULL CHECK (grado BETWEEN 1 AND 6 AND (nivel <> 'SECUNDARIA' OR grado <= 5)),
  seccion text NOT NULL CHECK (seccion ~ '^[A-Z0-9]{1,6}$'),
  esperados integer CHECK (esperados > 0),
  UNIQUE (anio,nivel,grado,seccion)
);

ALTER TABLE doc_lotes_siagie
  ADD COLUMN modo_publicacion text CHECK (modo_publicacion IN ('AUTOMATICA','CONFIRMADA')),
  ADD COLUMN grupo_declarado uuid REFERENCES doc_siagie_grupos,
  ADD COLUMN correcciones boolean NOT NULL DEFAULT false;

CREATE TABLE doc_siagie_proceso (
  lote_id uuid NOT NULL,
  posicion smallint NOT NULL,
  grupo_id uuid REFERENCES doc_siagie_grupos,
  estado text NOT NULL DEFAULT 'EN_COLA' CHECK (estado IN
    ('EN_COLA','TUTOR','FIRMAS','CUENTAS','GEOMETRIA','REVISION','LISTA','PUBLICADA','DUPLICADO','ERROR')),
  motivo text,
  siguiente_en timestamptz NOT NULL DEFAULT now(),
  intentos integer NOT NULL DEFAULT 0,
  PRIMARY KEY (lote_id,posicion),
  FOREIGN KEY (lote_id,posicion) REFERENCES doc_archivos_siagie(lote_id,posicion)
);
CREATE INDEX doc_siagie_proceso_pendiente ON doc_siagie_proceso (siguiente_en)
  WHERE estado IN ('EN_COLA','CUENTAS');

CREATE TABLE doc_siagie_tutores_confirmados (
  tutoria_id uuid PRIMARY KEY REFERENCES doc_tutorias_documentales,
  tutor_id uuid NOT NULL REFERENCES doc_siagie_tutores,
  clave_nombre text NOT NULL,
  actor_sub text NOT NULL,
  confirmado_en timestamptz NOT NULL DEFAULT now()
);

CREATE TABLE doc_siagie_patrones_firma (
  id bigint GENERATED ALWAYS AS IDENTITY PRIMARY KEY,
  estructura text NOT NULL,
  funcion text NOT NULL CHECK (funcion IN ('TUTORIA','DIRECCION')),
  ajuste jsonb NOT NULL,
  lote_id uuid NOT NULL,
  posicion smallint NOT NULL,
  actor_sub text NOT NULL,
  verificado_en timestamptz NOT NULL DEFAULT now(),
  FOREIGN KEY (lote_id,posicion) REFERENCES doc_siagie_proceso(lote_id,posicion)
);
CREATE INDEX doc_siagie_patron_reciente ON doc_siagie_patrones_firma (estructura,funcion,id DESC);

CREATE TABLE doc_siagie_ediciones (
  id uuid PRIMARY KEY,
  huella_documental char(64) NOT NULL,
  numero integer NOT NULL CHECK (numero > 0),
  lote_id uuid NOT NULL,
  posicion smallint NOT NULL,
  estudiante_id uuid NOT NULL REFERENCES per_personas,
  firmas uuid[] NOT NULL CHECK (cardinality(firmas) BETWEEN 2 AND 3),
  ajustes jsonb NOT NULL,
  sha256 char(64) NOT NULL,
  bytes integer NOT NULL CHECK (bytes > 0),
  creado_por text NOT NULL,
  creado_en timestamptz NOT NULL DEFAULT now(),
  publicado_por text,
  publicado_en timestamptz,
  UNIQUE (huella_documental,numero),
  FOREIGN KEY (lote_id,posicion) REFERENCES doc_siagie_proceso(lote_id,posicion),
  CHECK ((publicado_por IS NULL) = (publicado_en IS NULL))
);
CREATE INDEX doc_siagie_ediciones_origen ON doc_siagie_ediciones (lote_id,posicion,numero DESC);

-- Proyección privada de la edición publicada vigente. Los consumidores futuros deberán
-- autorizar el acceso al estudiante antes de recuperar el objeto en SeaweedFS.
CREATE VIEW doc_siagie_publicacion_vigente AS
  SELECT DISTINCT ON (huella_documental) id,huella_documental,estudiante_id,numero,publicado_en
  FROM doc_siagie_ediciones WHERE publicado_en IS NOT NULL
  ORDER BY huella_documental,numero DESC;
