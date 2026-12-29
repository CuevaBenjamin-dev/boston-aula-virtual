ALTER TABLE doc_certificados_taller
  ADD COLUMN retirado_en timestamptz,
  ADD COLUMN retirado_por text,
  ADD CONSTRAINT doc_certificado_retiro_completo CHECK ((retirado_en IS NULL) = (retirado_por IS NULL)),
  DROP CONSTRAINT doc_certificados_taller_estudiante_id_taller_id_anio_key;

CREATE UNIQUE INDEX doc_certificado_activo_unico
  ON doc_certificados_taller(estudiante_id,taller_id,anio) WHERE retirado_en IS NULL;
CREATE INDEX doc_certificado_activos_por_periodo
  ON doc_certificados_taller(anio,creado_en DESC,id) WHERE retirado_en IS NULL;
