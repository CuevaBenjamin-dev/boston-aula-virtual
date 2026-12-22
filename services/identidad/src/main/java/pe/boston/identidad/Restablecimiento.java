package pe.boston.identidad;

import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.util.Base64;
import java.util.UUID;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

@Service
public class Restablecimiento {
  private final JdbcTemplate db; private final PasswordEncoder encoder;
  private final TemporalesEstudiantiles temporales;
  private final CustodiaSiagie custodia;
  public Restablecimiento(JdbcTemplate db,PasswordEncoder encoder,TemporalesEstudiantiles temporales,CustodiaSiagie custodia) {
    this.db=db;this.encoder=encoder;this.temporales=temporales;this.custodia=custodia;
  }
  @Transactional public void cambiar(String token,String nuevaClave) {
    if(token==null||token.isBlank()||nuevaClave==null||nuevaClave.length()<5) throw new IllegalArgumentException("Código o contraseña inválidos");
    String huella=hash(token);
    UUID id=db.query("SELECT cuenta_id FROM recuperaciones WHERE token_hash=? AND usado_en IS NULL AND vence_en>now()",(rs,n)->(UUID)rs.getObject(1),huella).stream().findFirst().orElseThrow(()->new IllegalArgumentException("Código inválido o vencido"));
    var cuenta=db.queryForMap("SELECT usuario,tipo FROM cuentas WHERE id=? FOR UPDATE",id);
    if ("ESTUDIANTE".equals(cuenta.get("tipo")) && nuevaClave.equals(cuenta.get("usuario")))
      throw new IllegalArgumentException("La contraseña debe ser distinta del usuario");
    if (db.update("UPDATE recuperaciones SET usado_en=now() WHERE token_hash=? AND usado_en IS NULL AND vence_en>now()",huella)!=1)
      throw new IllegalArgumentException("Código inválido o vencido");
    db.update("UPDATE cuentas SET clave_hash=?,intentos_fallidos=0,bloqueado_hasta=NULL,sesion_version=sesion_version+1 WHERE id=?",encoder.encode(nuevaClave),id);
    temporales.revocar(id,(String)cuenta.get("usuario"));
    custodia.actualizar((String)cuenta.get("usuario"),null);
    db.update("INSERT INTO auditoria_seguridad(id,cuenta_id,accion) VALUES (?,?,?)",UUID.randomUUID(),id,"CLAVE_RESTABLECIDA");
  }
  public static String hash(String token) {
    try { return Base64.getEncoder().encodeToString(MessageDigest.getInstance("SHA-256").digest(token.getBytes(StandardCharsets.UTF_8))); }
    catch(Exception e) { throw new IllegalStateException(e); }
  }
}
