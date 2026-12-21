CREATE TABLE doc_firmantes (
  id uuid PRIMARY KEY,
  persona_id uuid UNIQUE REFERENCES per_personas(id),
  tutor_provisional_id uuid UNIQUE REFERENCES doc_siagie_tutores(id),
  nombre_pendiente text,
  clave_pendiente text,
  conciliado_a uuid REFERENCES doc_firmantes(id),
  creado_en timestamptz NOT NULL DEFAULT now(),
  CHECK (num_nonnulls(persona_id,tutor_provisional_id,nombre_pendiente)=1),
  CHECK ((nombre_pendiente IS NULL) = (clave_pendiente IS NULL)),
  CHECK (conciliado_a IS NULL OR (nombre_pendiente IS NOT NULL AND conciliado_a<>id))
);
CREATE UNIQUE INDEX doc_firmantes_pendiente ON doc_firmantes(clave_pendiente)
  WHERE nombre_pendiente IS NOT NULL AND conciliado_a IS NULL;

CREATE TABLE doc_firmas (
  id uuid PRIMARY KEY,
  firmante_id uuid NOT NULL REFERENCES doc_firmantes(id),
  tipo text NOT NULL CHECK (tipo IN ('FIRMA','SELLO','COMBINADA')),
  etiqueta text NOT NULL,
  UNIQUE (firmante_id,tipo,etiqueta)
);

CREATE TABLE doc_firma_versiones (
  id uuid PRIMARY KEY,
  firma_id uuid NOT NULL REFERENCES doc_firmas(id),
  numero integer NOT NULL CHECK(numero>0),
  desde date NOT NULL,
  hasta date,
  sha256 char(64) NOT NULL,
  bytes integer NOT NULL CHECK(bytes BETWEEN 1 AND 4194304),
  creado_por text NOT NULL,
  creado_en timestamptz NOT NULL DEFAULT now(),
  CHECK (hasta IS NULL OR hasta>=desde),
  UNIQUE (firma_id,numero)
);

CREATE TABLE doc_tutorias_documentales (
  id uuid PRIMARY KEY,
  firmante_id uuid NOT NULL REFERENCES doc_firmantes(id),
  anio smallint NOT NULL CHECK(anio BETWEEN 2000 AND 2100),
  nivel text NOT NULL CHECK (nivel IN ('PRIMARIA','SECUNDARIA')),
  grado smallint NOT NULL CHECK (grado BETWEEN 1 AND 6 AND (nivel='PRIMARIA' OR grado<=5)),
  seccion text NOT NULL DEFAULT '' CHECK (seccion ~ '^[A-Z0-9]{0,6}$'),
  desde date NOT NULL,
  hasta date NOT NULL,
  CHECK (hasta>=desde AND EXTRACT(YEAR FROM desde)=anio AND EXTRACT(YEAR FROM hasta)=anio),
  EXCLUDE USING gist (anio WITH =, nivel WITH =, grado WITH =, seccion WITH =,
    daterange(desde,hasta,'[]') WITH &&)
);

CREATE TABLE doc_firma_autorizaciones (
  id uuid PRIMARY KEY,
  version_id uuid NOT NULL REFERENCES doc_firma_versiones(id),
  tipo_documental text NOT NULL CHECK(tipo_documental ~ '^[A-Z][A-Z0-9_]{1,49}$'),
  funcion text NOT NULL CHECK(funcion IN ('DIRECCION','TUTORIA')),
  tutoria_id uuid REFERENCES doc_tutorias_documentales(id),
  anio smallint NOT NULL CHECK (anio BETWEEN 2000 AND 2100),
  desde date NOT NULL,
  hasta date NOT NULL,
  sustento text NOT NULL,
  autorizado_por text NOT NULL,
  autorizado_en timestamptz NOT NULL DEFAULT now(),
  revocado_por text,
  revocado_en timestamptz,
  motivo_revocacion text,
  CHECK ((funcion='TUTORIA') = (tutoria_id IS NOT NULL)),
  CHECK (hasta>=desde AND EXTRACT(YEAR FROM desde)=anio AND EXTRACT(YEAR FROM hasta)=anio)
);
CREATE INDEX doc_firma_autorizaciones_ambito
  ON doc_firma_autorizaciones(tipo_documental,funcion,anio,tutoria_id) WHERE revocado_en IS NULL;
CREATE INDEX doc_firma_autorizaciones_version ON doc_firma_autorizaciones(version_id);

CREATE TABLE doc_firmas_eventos (
  id uuid PRIMARY KEY,
  recurso_id uuid NOT NULL,
  accion text NOT NULL,
  actor_sub text NOT NULL,
  ocurrido_en timestamptz NOT NULL DEFAULT now()
);
