ALTER TABLE per_condiciones ADD COLUMN origen_laboral BOOLEAN NOT NULL DEFAULT false;

CREATE TABLE doc_certificado_trabajo (
  id UUID PRIMARY KEY,
  persona_id UUID NOT NULL REFERENCES per_personas(id),
  dni TEXT NOT NULL CHECK (dni ~ '^[0-9]{8}$'),
  nombres TEXT NOT NULL,
  apellidos TEXT NOT NULL,
  genero TEXT NOT NULL CHECK (genero IN ('MASCULINO','FEMENINO')),
  cargo TEXT NOT NULL,
  inicio DATE NOT NULL,
  fin DATE NOT NULL CHECK (fin >= inicio),
  emision DATE NOT NULL,
  firmante TEXT NOT NULL CHECK (firmante IN ('YAELI','ELIAS')),
  solicitar_cuenta BOOLEAN NOT NULL,
  huella_pdf TEXT NOT NULL,
  bytes_pdf INTEGER NOT NULL CHECK (bytes_pdf > 0),
  emitido_por TEXT NOT NULL,
  emitido_en TIMESTAMPTZ NOT NULL DEFAULT now(),
  publicado_por TEXT,
  publicado_en TIMESTAMPTZ,
  CHECK ((publicado_en IS NULL)=(publicado_por IS NULL))
);
CREATE INDEX doc_certificado_trabajo_emision_idx ON doc_certificado_trabajo(emision DESC,id);
CREATE INDEX doc_certificado_trabajo_titular_idx ON doc_certificado_trabajo(persona_id,emision DESC)
  WHERE publicado_en IS NOT NULL;
