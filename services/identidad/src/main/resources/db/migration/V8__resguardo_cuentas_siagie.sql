ALTER TABLE cuentas ADD COLUMN resguardo_siagie boolean NOT NULL DEFAULT false;
ALTER TABLE cuentas ADD CONSTRAINT cuenta_siagie_en_resguardo CHECK (
  NOT resguardo_siagie OR (activo=false AND cambio_clave_obligatorio=true)
);
