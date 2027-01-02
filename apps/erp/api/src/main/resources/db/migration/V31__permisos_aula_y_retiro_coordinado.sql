CREATE TABLE erp_aula_perfil_modulo (
  perfil text NOT NULL,
  modulo text NOT NULL,
  PRIMARY KEY (perfil, modulo)
);
CREATE TABLE erp_aula_perfil_modulo_evento (
  id uuid PRIMARY KEY,
  perfil text NOT NULL,
  modulos text[] NOT NULL,
  actor text NOT NULL,
  ocurrido_en timestamptz NOT NULL DEFAULT now()
);
INSERT INTO erp_aula_perfil_modulo
SELECT perfil,modulo FROM unnest(ARRAY['ESTUDIANTE','DOCENTE_ACTIVO','DOCENTE_INACTIVO']) perfil
CROSS JOIN unnest(ARRAY['inicio','documentos','cuenta']) modulo;
ALTER TABLE per_eliminaciones ADD COLUMN retirar_identidad boolean NOT NULL DEFAULT false;
CREATE INDEX per_eliminaciones_retiro_pendiente ON per_eliminaciones(persona_id) WHERE retirar_identidad;
