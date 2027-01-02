package pe.boston.identidad;

import java.security.SecureRandom;
import java.util.Base64;
import java.util.UUID;
import org.springframework.boot.context.event.ApplicationReadyEvent;
import org.springframework.context.event.EventListener;
import org.springframework.http.HttpStatus;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.stereotype.Service;
import org.springframework.web.server.ResponseStatusException;

@Service
class TemporalesEstudiantiles {
  record Emision(String usuario,String claveTemporal) {
    @Override public String toString() { return "Emision[credencial reservada]"; }
  }
  private final SecureRandom aleatorio=new SecureRandom();
  private final JdbcTemplate db;
  private final PasswordEncoder encoder;
  private final CustodiaSiagie custodia;

  TemporalesEstudiantiles(JdbcTemplate db,PasswordEncoder encoder,CustodiaSiagie custodia) {
    this.db=db;this.encoder=encoder;this.custodia=custodia;
  }

  @EventListener(ApplicationReadyEvent.class)
  public void verificarCustodia() { custodia.sanear(encoder); }

  String generar() {
    byte[] bytes=new byte[24];
    aleatorio.nextBytes(bytes);
    return Base64.getUrlEncoder().withoutPadding().encodeToString(bytes);
  }

  Emision restablecer(UUID id,String actor) {
    var filas=db.queryForList("""
      SELECT usuario,origen_siagie,activo,tipo FROM cuentas
      WHERE id=? AND NOT retirada_erp AND (tipo='ESTUDIANTE' OR (tipo='DOCENTE' AND NOT (origen_laboral AND referencia_erp IS NULL))) FOR UPDATE
      """,id);
    if (filas.isEmpty()) throw new ResponseStatusException(HttpStatus.NOT_FOUND,"Cuenta estudiantil o docente no encontrada");
    var fila=filas.getFirst();
    String usuario=(String)fila.get("usuario");
    String clave=generar();
    db.update("""
      UPDATE cuentas SET clave_hash=?,cambio_clave_obligatorio=?,intentos_fallidos=0,bloqueado_hasta=NULL,
        sesion_version=sesion_version+1 WHERE id=?
      """,encoder.encode(clave),"ESTUDIANTE".equals(fila.get("tipo")),id);
    revocar(id,usuario);
    if (Boolean.TRUE.equals(fila.get("origen_siagie")))
      custodia.actualizar(usuario,Boolean.TRUE.equals(fila.get("activo"))?clave:null);
    auditar(id,"CLAVE_TEMPORAL_RESTABLECIDA",actor);
    return new Emision(usuario,clave);
  }

  void revocar(UUID id,String usuario) {
    db.update("UPDATE recuperaciones SET usado_en=now() WHERE cuenta_id=? AND usado_en IS NULL",id);
    db.update("DELETE FROM oauth2_authorization WHERE principal_name=?",usuario);
    db.update("DELETE FROM spring_session WHERE principal_name=?",usuario);
  }

  void auditar(UUID id,String accion,String actor) {
    db.update("INSERT INTO auditoria_seguridad(id,cuenta_id,accion,detalle) VALUES (?,?,?,?)",UUID.randomUUID(),id,accion,actor);
  }
}
