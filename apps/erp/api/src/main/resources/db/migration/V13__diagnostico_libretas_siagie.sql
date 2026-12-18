CREATE TABLE doc_lotes_siagie (
  id uuid PRIMARY KEY,
  actor_sub text NOT NULL,
  estado text NOT NULL CHECK (estado IN ('RECIBIENDO','PROCESANDO','TERMINADO','VENCIDO')),
  cantidad smallint NOT NULL CHECK (cantidad BETWEEN 1 AND 50),
  creado_en timestamptz NOT NULL DEFAULT now(),
  actualizado_en timestamptz NOT NULL DEFAULT now()
);
CREATE UNIQUE INDEX doc_lote_siagie_activo ON doc_lotes_siagie ((true))
  WHERE estado IN ('RECIBIENDO','PROCESANDO');

CREATE TABLE doc_archivos_siagie (
  lote_id uuid NOT NULL REFERENCES doc_lotes_siagie(id),
  posicion smallint NOT NULL CHECK (posicion BETWEEN 1 AND 50),
  estado text NOT NULL DEFAULT 'ESPERANDO' CHECK (estado IN
    ('ESPERANDO','PENDIENTE','PROCESANDO','DIAGNOSTICADO','REVISION','DUPLICADO','ERROR')),
  sha256 char(64),
  huella_documental char(64),
  bytes integer CHECK (bytes BETWEEN 1 AND 10000000),
  diagnostico jsonb,
  actualizado_en timestamptz NOT NULL DEFAULT now(),
  ejecucion uuid,
  intentos integer NOT NULL DEFAULT 0,
  PRIMARY KEY(lote_id,posicion)
);
CREATE INDEX doc_archivos_siagie_hash ON doc_archivos_siagie(sha256);
CREATE INDEX doc_archivos_siagie_huella ON doc_archivos_siagie(huella_documental);
