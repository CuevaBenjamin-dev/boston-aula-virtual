package pe.boston.identidad;

import java.security.SecureRandom;
import java.time.Instant;
import java.util.Base64;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import org.springframework.http.HttpStatus;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.security.oauth2.jwt.Jwt;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.security.access.AccessDeniedException;
import org.springframework.web.bind.annotation.*;
import org.springframework.web.server.ResponseStatusException;

@RestController @RequestMapping("/api/identidad") public class CuentasController {
  private final JdbcTemplate db; private final PasswordEncoder encoder; private final Restablecimiento restablecimiento; private final SecureRandom aleatorio=new SecureRandom();
  private final TemporalesEstudiantiles temporales;
  private final CustodiaSiagie custodia;
  private final IntegracionCuentasController integracion;
  public CuentasController(JdbcTemplate db,PasswordEncoder encoder,Restablecimiento restablecimiento,
      TemporalesEstudiantiles temporales,CustodiaSiagie custodia,IntegracionCuentasController integracion) {
    this.db=db;this.encoder=encoder;this.restablecimiento=restablecimiento;
    this.temporales=temporales;this.custodia=custodia;this.integracion=integracion;
  }
  public record Nueva(String usuario,String claveInicial,String tipo,UUID referenciaErp,boolean developer) {}
  public record NuevaDocente(String usuario,String claveInicial,UUID referenciaErp) {}
  public record Suspension(boolean activo) {}
  public record CambioClave(String token,String nuevaClave) {}
  public record CambioPropio(String claveActual,String nuevaClave) {}
  @GetMapping("/directorio") public List<Map<String,Object>> directorio() {
    return db.queryForList("SELECT id,usuario,tipo,referencia_erp FROM cuentas WHERE activo=TRUE ORDER BY usuario");
  }
  @PostMapping("/mi-clave") @Transactional public void cambiarMiClave(@RequestBody CambioPropio d,@AuthenticationPrincipal Jwt actor) {
    if(actor==null||actor.getClaimAsString("cuenta_id")==null) throw new AccessDeniedException("Cuenta requerida");
    if(d.claveActual()==null||d.nuevaClave()==null||d.nuevaClave().length()<5) throw new IllegalArgumentException("Contraseña inválida; usa al menos 5 caracteres");
    UUID id=UUID.fromString(actor.getClaimAsString("cuenta_id"));
    var actual=db.queryForMap("SELECT clave_hash,activo,usuario,tipo FROM cuentas WHERE id=? FOR UPDATE",id);
    if(!Boolean.TRUE.equals(actual.get("activo"))) throw new AccessDeniedException("Cuenta suspendida");
    if(!encoder.matches(d.claveActual(),(String)actual.get("clave_hash"))) throw new IllegalArgumentException("Contraseña actual incorrecta");
    if ("ESTUDIANTE".equals(actual.get("tipo")) && d.nuevaClave().equals(actual.get("usuario")))
      throw new IllegalArgumentException("La contraseña debe ser distinta del usuario");
    db.update("UPDATE cuentas SET clave_hash=?,intentos_fallidos=0,bloqueado_hasta=NULL,sesion_version=sesion_version+1 WHERE id=?",encoder.encode(d.nuevaClave()),id);
    temporales.revocar(id,(String)actual.get("usuario"));
    custodia.actualizar((String)actual.get("usuario"),null);
    auditar(id,"CLAVE_CAMBIADA");
  }
  @GetMapping("/cuentas") public List<Map<String,Object>> listar() { return db.queryForList("SELECT id,usuario,tipo,referencia_erp,activo,developer,tesoreria,creado_en FROM cuentas ORDER BY creado_en DESC LIMIT 200"); }
  @GetMapping("/documentos/estado") @ResponseStatus(HttpStatus.NO_CONTENT)
  public void estadoDocumental(@AuthenticationPrincipal Jwt actor) {
    if (actor == null || !Boolean.TRUE.equals(actor.getClaim("documentos_propios"))
        || actor.getClaimAsString("cuenta_id") == null
        || !Boolean.TRUE.equals(db.queryForObject("""
          SELECT EXISTS(SELECT 1 FROM cuentas WHERE id=? AND referencia_erp=? AND tipo=?
            AND activo AND NOT bloqueo_administrativo AND NOT resguardo_siagie AND NOT cambio_clave_obligatorio AND sesion_version=?)
          """,Boolean.class,UUID.fromString(actor.getClaimAsString("cuenta_id")),
          UUID.fromString(actor.getClaimAsString("referencia_erp")),actor.getClaimAsString("tipo"),
          ((Number)actor.getClaim("sesion_version")).intValue())))
      throw new AccessDeniedException("Acceso documental no habilitado");
  }

  @GetMapping("/administracion/cuentas")
  public Map<String,Object> administracion(@RequestParam(defaultValue="") String usuario,
      @RequestParam(defaultValue="0") int pagina) {
    if (pagina < 0 || usuario.length() > 120) throw new ResponseStatusException(HttpStatus.BAD_REQUEST);
    String filtro=usuario.strip().toLowerCase(java.util.Locale.ROOT);
    var filas=db.queryForList("""
      SELECT id,usuario,tipo,activo,resguardo_siagie,cambio_clave_obligatorio,
        (tipo='DOCENTE' AND origen_laboral AND referencia_erp IS NOT NULL AND NOT activo AND bloqueo_administrativo) AS retiro_laboral,
        (retirada_erp OR (tipo='DOCENTE' AND origen_laboral AND referencia_erp IS NULL)) AS retirada
      FROM cuentas
      WHERE strpos(usuario,?) > 0 OR ?='' ORDER BY usuario,id LIMIT 26 OFFSET ?
      """,filtro,filtro,25L*pagina);
    return Map.of("cuentas",filas.stream().limit(25).toList(),"haySiguiente",filas.size()>25);
  }
  @GetMapping("/estado/{id}") public Map<String,Object> activo(@PathVariable UUID id) {
    var encontrados=db.query("SELECT activo,sesion_version FROM cuentas WHERE id=?",(rs,n)->Map.<String,Object>of("activo",rs.getBoolean("activo"),"sesionVersion",rs.getInt("sesion_version")),id);
    return encontrados.isEmpty()?Map.of("activo",false,"sesionVersion",-1):encontrados.getFirst();
  }
  @PostMapping("/cuentas") @ResponseStatus(HttpStatus.CREATED) @Transactional public Map<String,UUID> crear(@RequestBody Nueva d) {
    if(d.usuario()==null||!d.usuario().matches("[a-z0-9._-]{4,120}")||d.claveInicial()==null||d.claveInicial().length()<12
      ||d.claveInicial().length()>128
      ||!List.of("ESTUDIANTE","DOCENTE","COORDINACION","DIRECCION","ADMINISTRADOR","RECURSOS_HUMANOS").contains(d.tipo())) throw new IllegalArgumentException("Cuenta inválida");
    if(("ESTUDIANTE".equals(d.tipo())||"DOCENTE".equals(d.tipo()))&&d.referenciaErp()==null) throw new IllegalArgumentException("Vínculo ERP requerido");
    if(d.developer()&&!"ADMINISTRADOR".equals(d.tipo())) throw new IllegalArgumentException("Developer requiere administración");
    UUID id=UUID.randomUUID();
    if (db.update("""
        INSERT INTO cuentas(id,usuario,clave_hash,tipo,referencia_erp,developer) VALUES (?,?,?,?,?,?)
        ON CONFLICT DO NOTHING
        """,id,d.usuario(),encoder.encode(d.claveInicial()),d.tipo(),d.referenciaErp(),d.developer())==0)
      throw new ResponseStatusException(HttpStatus.CONFLICT,"La cuenta ya existe");
    auditar(id,"CUENTA_CREADA"); return Map.of("id",id);
  }
  @PostMapping("/docentes") @ResponseStatus(HttpStatus.CREATED) @Transactional public Map<String,UUID> crearDocente(@RequestBody NuevaDocente d) {
    return crear(new Nueva(d.usuario(),d.claveInicial(),"DOCENTE",d.referenciaErp(),false));
  }
  @PutMapping("/cuentas/{id}/estado") @Transactional public void estado(@PathVariable UUID id,@RequestBody Suspension d) {
    var filas=db.queryForList("""
      SELECT usuario,resguardo_siagie,(retirada_erp OR (tipo='DOCENTE' AND origen_laboral AND referencia_erp IS NULL)) AS retirada
      FROM cuentas WHERE id=? FOR UPDATE
      """,id);
    if (filas.isEmpty()) throw new ResponseStatusException(HttpStatus.NOT_FOUND);
    if (d.activo() && Boolean.TRUE.equals(filas.getFirst().get("resguardo_siagie")))
      throw new ResponseStatusException(HttpStatus.CONFLICT,"La cuenta SIAGIE requiere activación segura");
    if (Boolean.TRUE.equals(filas.getFirst().get("retirada")))
      throw new ResponseStatusException(HttpStatus.CONFLICT,"La cuenta laboral quedó archivada");
    db.update("UPDATE cuentas SET activo=?,bloqueo_administrativo=?,sesion_version=sesion_version+1 WHERE id=?",
      d.activo(),!d.activo(),id);
    auditar(id,d.activo()?"CUENTA_ACTIVADA":"CUENTA_SUSPENDIDA");
    if(!d.activo()) temporales.revocar(id,(String)filas.getFirst().get("usuario"));
  }
  @PostMapping("/cuentas/{id}/habilitar-estudiante") @ResponseStatus(HttpStatus.NO_CONTENT) @Transactional
  public void habilitarEstudiante(@PathVariable UUID id,@AuthenticationPrincipal Jwt actor) {
    var filas=db.queryForList("""
      SELECT referencia_erp,usuario FROM cuentas WHERE id=? AND tipo='ESTUDIANTE' AND resguardo_siagie FOR UPDATE
      """,id);
    if (filas.isEmpty()) throw new ResponseStatusException(HttpStatus.NOT_FOUND);
    db.update("UPDATE cuentas SET bloqueo_administrativo=false WHERE id=?",id);
    var cuenta=filas.getFirst();
    integracion.estudianteSiagie((UUID)cuenta.get("referencia_erp"),(String)cuenta.get("usuario"),actor.getSubject());
  }
  @PostMapping("/cuentas/{id}/clave-temporal") @Transactional
  public org.springframework.http.ResponseEntity<TemporalesEstudiantiles.Emision> claveTemporal(
      @PathVariable UUID id,@AuthenticationPrincipal Jwt actor) {
    return org.springframework.http.ResponseEntity.ok()
      .cacheControl(org.springframework.http.CacheControl.noStore()).body(temporales.restablecer(id,actor.getSubject()));
  }
  @PostMapping("/cuentas/{id}/recuperacion") @Transactional public Map<String,String> recuperacion(@PathVariable UUID id) {
    var cuentas=db.queryForList("SELECT id FROM cuentas WHERE id=? AND NOT retirada_erp FOR UPDATE",UUID.class,id);
    if (cuentas.isEmpty()) throw new ResponseStatusException(HttpStatus.NOT_FOUND,"Cuenta no disponible");
    byte[] bytes=new byte[32]; aleatorio.nextBytes(bytes); String token=Base64.getUrlEncoder().withoutPadding().encodeToString(bytes);
    db.update("INSERT INTO recuperaciones(id,cuenta_id,token_hash,vence_en) VALUES (?,?,?,now()+interval '30 minutes')",UUID.randomUUID(),id,Restablecimiento.hash(token));
    auditar(id,"RECUPERACION_CREADA"); return Map.of("token",token,"aviso","Mostrar una sola vez al titular; vence en 30 minutos");
  }
  @PostMapping("/restablecer") public void restablecer(@RequestBody CambioClave d) { restablecimiento.cambiar(d.token(),d.nuevaClave()); }
  private void auditar(UUID id,String accion) { db.update("INSERT INTO auditoria_seguridad(id,cuenta_id,accion) VALUES (?,?,?)",UUID.randomUUID(),id,accion); }
}
