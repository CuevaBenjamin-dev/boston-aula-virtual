ALTER TABLE cuentas ADD COLUMN origen_siagie boolean NOT NULL DEFAULT false;
ALTER TABLE cuentas ADD COLUMN bloqueo_administrativo boolean NOT NULL DEFAULT false;

UPDATE cuentas SET origen_siagie=true WHERE tipo='ESTUDIANTE' AND resguardo_siagie;
UPDATE cuentas c SET bloqueo_administrativo=true WHERE NOT activo AND (
  SELECT a.accion FROM auditoria_seguridad a WHERE a.cuenta_id=c.id
    AND a.accion IN ('CUENTA_ACTIVADA','CUENTA_SUSPENDIDA')
    ORDER BY a.instante DESC,a.id DESC LIMIT 1
)='CUENTA_SUSPENDIDA';
