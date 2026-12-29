
CREATE TABLE doc_talleres (
  id uuid PRIMARY KEY,
  nombre text NOT NULL CHECK (length(btrim(nombre)) BETWEEN 1 AND 120),
  clave text NOT NULL UNIQUE,
  creado_por text NOT NULL,
  creado_en timestamptz NOT NULL DEFAULT now()
);

CREATE TABLE doc_certificado_plantillas (
  id uuid PRIMARY KEY,
  anio integer NOT NULL CHECK (anio=2026),
  modelo_sha256 char(64) NOT NULL,
  modelo_bytes integer NOT NULL CHECK (modelo_bytes>0),
  firma_sha256 char(64) NOT NULL,
  firma_bytes integer NOT NULL CHECK (firma_bytes>0),
  activa boolean NOT NULL DEFAULT true,
  registrada_por text NOT NULL,
  registrada_en timestamptz NOT NULL DEFAULT now()
);
CREATE UNIQUE INDEX doc_certificado_plantilla_activa ON doc_certificado_plantillas(anio) WHERE activa;

CREATE TABLE doc_certificados_taller (
  id uuid PRIMARY KEY,
  estudiante_id uuid NOT NULL REFERENCES per_personas(id),
  matricula_id uuid NOT NULL REFERENCES mat_matriculas(id),
  taller_id uuid NOT NULL REFERENCES doc_talleres(id),
  anio integer NOT NULL REFERENCES ofe_anios(anio),
  revision integer NOT NULL DEFAULT 1 CHECK (revision>0),
  edicion_publicada uuid,
  creado_por text NOT NULL,
  creado_en timestamptz NOT NULL DEFAULT now(),
  motivo_revision text,
  revisado_por text,
  revision_en timestamptz,
  UNIQUE(estudiante_id,taller_id,anio)
);

CREATE TABLE doc_certificado_ediciones (
  id uuid PRIMARY KEY,
  certificado_id uuid NOT NULL REFERENCES doc_certificados_taller(id),
  numero integer NOT NULL CHECK (numero>0),
  plantilla_id uuid NOT NULL REFERENCES doc_certificado_plantillas(id),
  estudiante_nombre text NOT NULL,
  taller_nombre text NOT NULL,
  nivel text NOT NULL,
  grado integer NOT NULL,
  seccion text NOT NULL,
  bytes integer NOT NULL CHECK (bytes>0),
  sha256 char(64) NOT NULL,
  emitida_por text NOT NULL,
  emitida_en timestamptz NOT NULL DEFAULT now(),
  publicada_por text,
  publicada_en timestamptz,
  motivo_revision text,
  revisado_por text,
  revision_en timestamptz,
  UNIQUE(certificado_id,numero),
  UNIQUE(certificado_id,id),
  CHECK ((publicada_en IS NULL)=(publicada_por IS NULL))
);
ALTER TABLE doc_certificados_taller ADD CONSTRAINT doc_certificado_edicion_propia
  FOREIGN KEY(id,edicion_publicada) REFERENCES doc_certificado_ediciones(certificado_id,id);
