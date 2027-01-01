CREATE TABLE erp_rol_modulo (
  rol TEXT NOT NULL CHECK (rol IN ('ADMINISTRADOR','DIRECCION','COORDINACION','RECURSOS_HUMANOS')),
  modulo TEXT NOT NULL CHECK (modulo IN ('inicio','personas','oferta','matriculas','asignaciones',
    'asistencia','documentos','atencion','solicitudes')),
  PRIMARY KEY (rol, modulo)
);

INSERT INTO erp_rol_modulo(rol,modulo)
SELECT rol,modulo FROM unnest(ARRAY['DIRECCION','COORDINACION','RECURSOS_HUMANOS']) AS r(rol)
CROSS JOIN unnest(ARRAY['inicio','personas','oferta','matriculas','asignaciones',
  'asistencia','documentos','atencion','solicitudes']) AS m(modulo);
INSERT INTO erp_rol_modulo VALUES ('ADMINISTRADOR','solicitudes');

CREATE TABLE erp_rol_modulo_evento (
  id UUID PRIMARY KEY,
  rol TEXT NOT NULL,
  modulos TEXT[] NOT NULL,
  actor TEXT NOT NULL,
  ocurrido_en TIMESTAMPTZ NOT NULL DEFAULT now()
);
