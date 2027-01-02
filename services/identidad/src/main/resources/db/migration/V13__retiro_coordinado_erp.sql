CREATE TABLE ident_retiros_erp (
  persona_id uuid PRIMARY KEY,
  retirado_en timestamptz NOT NULL DEFAULT now()
);
ALTER TABLE cuentas ADD COLUMN retirada_erp boolean NOT NULL DEFAULT false;
CREATE FUNCTION ident_verificar_referencia_erp() RETURNS trigger LANGUAGE plpgsql AS $$
BEGIN
  IF NEW.referencia_erp IS NOT NULL THEN
    PERFORM pg_advisory_xact_lock(hashtextextended(NEW.referencia_erp::text, 413));
    IF EXISTS (SELECT FROM ident_retiros_erp WHERE persona_id=NEW.referencia_erp) THEN
      RAISE EXCEPTION 'Referencia ERP retirada' USING ERRCODE='23514';
    END IF;
  END IF;
  RETURN NEW;
END $$;
CREATE TRIGGER ident_referencia_erp_vigente
BEFORE INSERT OR UPDATE OF referencia_erp ON cuentas
FOR EACH ROW EXECUTE FUNCTION ident_verificar_referencia_erp();

-- El cese proyectado antes de esta versión suspendía el acceso completo.
UPDATE cuentas c SET activo=true
WHERE c.tipo='DOCENTE' AND c.referencia_erp IS NOT NULL AND NOT c.activo
  AND NOT c.bloqueo_administrativo AND NOT c.resguardo_siagie
  AND (SELECT a.accion FROM auditoria_seguridad a WHERE a.cuenta_id=c.id
    AND a.accion IN ('CUENTA_INSTITUCIONAL_SUSPENDIDA','CUENTA_INSTITUCIONAL_ACTUALIZADA','CUENTA_SUSPENDIDA','CUENTA_ACTIVADA')
    ORDER BY a.instante DESC,a.id DESC LIMIT 1)='CUENTA_INSTITUCIONAL_SUSPENDIDA';
