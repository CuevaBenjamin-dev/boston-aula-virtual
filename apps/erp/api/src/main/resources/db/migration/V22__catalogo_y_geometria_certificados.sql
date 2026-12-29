ALTER TABLE doc_certificado_plantillas ADD COLUMN geometria smallint NOT NULL DEFAULT 1 CHECK (geometria IN (1,2));

CREATE TABLE doc_talleres_ambitos (
  taller_id uuid NOT NULL REFERENCES doc_talleres(id),
  anio integer NOT NULL CHECK (anio BETWEEN 2000 AND 2100),
  nivel text NOT NULL CHECK (nivel IN ('PRIMARIA','SECUNDARIA')),
  PRIMARY KEY (anio,nivel,taller_id)
);

INSERT INTO doc_talleres(id,nombre,clave,creado_por) VALUES
  ('b2200000-0000-4000-8000-000000000001','Ajedrez','ajedrez','sistema-catalogo-2026'),
  ('b2200000-0000-4000-8000-000000000002','Robótica','robotica','sistema-catalogo-2026'),
  ('b2200000-0000-4000-8000-000000000003','Francés','frances','sistema-catalogo-2026')
ON CONFLICT (clave) DO NOTHING;

INSERT INTO doc_talleres_ambitos(taller_id,anio,nivel)
SELECT t.id,2026,n.nivel FROM doc_talleres t
CROSS JOIN (VALUES ('PRIMARIA'),('SECUNDARIA')) n(nivel)
WHERE t.clave IN ('ajedrez','robotica','frances');
