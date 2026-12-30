ALTER TABLE familiar_estudiantes ALTER COLUMN dni TYPE varchar(24);
ALTER TABLE familiar_estudiantes ADD CONSTRAINT familiar_identificador_estudiantil_numerico
  CHECK (dni ~ '^[0-9]{1,24}$');
