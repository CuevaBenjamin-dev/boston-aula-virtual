package pe.boston.identidad;

import java.util.List;
import java.util.Map;
import java.util.UUID;
import org.springframework.http.HttpStatus;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.bind.annotation.*;
import org.springframework.web.server.ResponseStatusException;

/** Proyección de cuentas solicitada exclusivamente por el cliente técnico ERP. */
@RestController
@RequestMapping("/api/identidad/integracion/v1/cuentas")
public class IntegracionCuentasController {
  public record Cuenta(UUID personaId, String tipo, String usuario, boolean activa,Boolean solicitarAlta) {
    Cuenta(UUID personaId,String tipo,String usuario,boolean activa) { this(personaId,tipo,usuario,activa,null); }
  }
  public record CuentaSiagie(String usuario,Boolean codigoSiagie) {}
  public record Resultado(UUID cuentaId, String estado,String usuario,String claveTemporal) {
    Resultado(UUID cuentaId,String estado) { this(cuentaId,estado,null,null); }
    @Override public String toString() { return "Resultado[cuentaId="+cuentaId+", estado="+estado+"]"; }
  }
  private final JdbcTemplate jdbc;
  private final PasswordEncoder claves;
  private final TemporalesEstudiantiles temporales;
  private final CustodiaSiagie custodia;
  public IntegracionCuentasController(JdbcTemplate jdbc, PasswordEncoder claves,
      TemporalesEstudiantiles temporales,CustodiaSiagie custodia) {
    this.jdbc=jdbc; this.claves=claves; this.temporales=temporales; this.custodia=custodia;
  }

  @PutMapping("/{personaId}/{tipo}/siagie")
  @Transactional
  public Resultado crearSiFalta(@PathVariable UUID personaId, @PathVariable String tipo,
      @RequestBody CuentaSiagie entrada) {
    if (!List.of("DOCENTE","ESTUDIANTE").contains(tipo))
      throw new ResponseStatusException(HttpStatus.BAD_REQUEST,"Tipo de cuenta no admitido");
    if ("ESTUDIANTE".equals(tipo)) return reservarEstudianteSiagie(personaId,entrada.usuario(),Boolean.TRUE.equals(entrada.codigoSiagie()));
    UUID existente = cuentaExistente(personaId,tipo);
    if (existente != null) return new Resultado(existente,"REUTILIZADA");
    String usuario = entrada.usuario() == null ? "" : entrada.usuario();
    String patron = "[a-z]{2,120}";
    if (!usuario.matches(patron))
      throw new ResponseStatusException(HttpStatus.UNPROCESSABLE_ENTITY,"Identificador inicial inválido");
    UUID id = UUID.randomUUID();
    int creado = jdbc.update("""
        INSERT INTO cuentas(id,usuario,clave_hash,tipo,referencia_erp,activo,cambio_clave_obligatorio,resguardo_siagie)
        VALUES(?,?,?,?,?,false,true,true) ON CONFLICT DO NOTHING
        """,id,usuario,claves.encode(usuario),tipo,personaId);
    if (creado == 0) {
      UUID concurrente = cuentaExistente(personaId,tipo);
      if (concurrente != null) return new Resultado(concurrente,"REUTILIZADA");
      throw new ResponseStatusException(HttpStatus.CONFLICT,"Identificador en uso por otra cuenta");
    }
    jdbc.update("INSERT INTO auditoria_seguridad(id,cuenta_id,accion) VALUES(?,?,'CUENTA_SIAGIE_EN_RESGUARDO')",
        UUID.randomUUID(),id);
    return new Resultado(id,"CREADA");
  }

  private Resultado reservarEstudianteSiagie(UUID personaId,String usuario,boolean codigoSiagie) {
    if (usuario==null || !usuario.matches(codigoSiagie?"[0-9]{1,24}":"[0-9]{8}"))
      throw new ResponseStatusException(HttpStatus.UNPROCESSABLE_ENTITY,"Identificador inicial inválido");
    UUID existente=cuentaExistente(personaId,"ESTUDIANTE");
    if (existente!=null) return reutilizarSiagie(existente,usuario,codigoSiagie);
    UUID id=UUID.randomUUID();
    if (jdbc.update("""
      INSERT INTO cuentas(id,usuario,clave_hash,tipo,referencia_erp,activo,cambio_clave_obligatorio,resguardo_siagie,origen_siagie)
      VALUES(?,?,?,'ESTUDIANTE',?,false,true,true,true) ON CONFLICT DO NOTHING
      """,id,usuario,claves.encode(temporales.generar()),personaId)==1) {
      temporales.auditar(id,"CUENTA_SIAGIE_EN_RESGUARDO","erp-integracion");
      return new Resultado(id,"CREADA");
    }
    existente=cuentaExistente(personaId,"ESTUDIANTE");
    if (existente!=null) return reutilizarSiagie(existente,usuario,codigoSiagie);
    throw new ResponseStatusException(HttpStatus.CONFLICT,"Identificador en uso por otra cuenta");
  }

  private Resultado reutilizarSiagie(UUID cuenta,String usuario,boolean codigoSiagie) {
    if (codigoSiagie && !usuario.equals(jdbc.queryForObject("SELECT usuario FROM cuentas WHERE id=?",String.class,cuenta)))
      throw new ResponseStatusException(HttpStatus.CONFLICT,"La cuenta vinculada usa otro identificador");
    return new Resultado(cuenta,"REUTILIZADA");
  }

  Resultado estudianteSiagie(UUID personaId,String usuario,String actor) {
    var filas=jdbc.queryForList("""
      SELECT id,usuario,clave_hash,resguardo_siagie,bloqueo_administrativo,cambio_clave_obligatorio
      FROM cuentas WHERE referencia_erp=? AND tipo='ESTUDIANTE' FOR UPDATE
      """,personaId);
    if (!filas.isEmpty()) {
      var actual=filas.getFirst();
      UUID id=(UUID)actual.get("id");
      if (!Boolean.TRUE.equals(actual.get("resguardo_siagie")) || Boolean.TRUE.equals(actual.get("bloqueo_administrativo")))
        return new Resultado(id,"REUTILIZADA");
      String vigente=(String)actual.get("usuario");
      if (!vigente.matches("[0-9]{1,24}") || !vigente.equals(usuario))
        throw new ResponseStatusException(HttpStatus.CONFLICT,"Identificación en resguardo no coincide");
      boolean reemplazar=claves.matches(vigente,(String)actual.get("clave_hash"));
      String temporal=reemplazar?temporales.generar():null;
      jdbc.update("""
        UPDATE cuentas SET activo=true,resguardo_siagie=false,origen_siagie=true,clave_hash=?,
        cambio_clave_obligatorio=?,sesion_version=sesion_version+1 WHERE id=?
        """,reemplazar?claves.encode(temporal):actual.get("clave_hash"),
        reemplazar||Boolean.TRUE.equals(actual.get("cambio_clave_obligatorio")),id);
      temporales.revocar(id,vigente);
      if (temporal!=null) custodia.actualizar(vigente,temporal);
      temporales.auditar(id,"CUENTA_SIAGIE_HABILITADA",actor);
      return new Resultado(id,"REUTILIZADA");
    }
    if (usuario==null || !usuario.matches("[0-9]{8}"))
      throw new ResponseStatusException(HttpStatus.UNPROCESSABLE_ENTITY,"DNI inicial inválido");
    UUID id=UUID.randomUUID();
    String temporal=temporales.generar();
    int creadas=jdbc.update("""
      INSERT INTO cuentas(id,usuario,clave_hash,tipo,referencia_erp,activo,cambio_clave_obligatorio,origen_siagie)
      VALUES(?,?,?,'ESTUDIANTE',?,true,true,true) ON CONFLICT DO NOTHING
      """,id,usuario,claves.encode(temporal),personaId);
    if (creadas==0) {
      UUID concurrente=cuentaExistente(personaId,"ESTUDIANTE");
      if (concurrente!=null) return new Resultado(concurrente,"REUTILIZADA");
      throw new ResponseStatusException(HttpStatus.CONFLICT,"Identificador en uso por otra cuenta");
    }
    custodia.actualizar(usuario,temporal);
    temporales.auditar(id,"CUENTA_SIAGIE_CREADA",actor);
    return new Resultado(id,"CREADA");
  }

  private UUID cuentaExistente(UUID personaId, String tipo) {
    return jdbc.query("SELECT id FROM cuentas WHERE referencia_erp=? AND tipo=?",
        (r,n) -> r.getObject(1,UUID.class),personaId,tipo).stream().findFirst().orElse(null);
  }

  public record CuentaLaboral(String dni,String nombres,String apellidos,boolean crear) {}
  public record RetiroLaboral(UUID personaId,String actor) {}

  @GetMapping("/laboral/{cuentaId}/retiro")
  public Map<String,UUID> revisarRetiroLaboral(@PathVariable UUID cuentaId) {
    return Map.of("personaId",referenciaParaRetiro(cuentaId));
  }

  @PutMapping("/laboral/{cuentaId}/retiro") @Transactional
  public Map<String,String> retirarLaboral(@PathVariable UUID cuentaId,@RequestBody RetiroLaboral datos) {
    var bloqueada=jdbc.queryForList("SELECT usuario FROM cuentas WHERE id=? FOR UPDATE",cuentaId);
    UUID persona=referenciaParaRetiro(cuentaId);
    if (!persona.equals(datos.personaId()) || datos.actor()==null || datos.actor().isBlank())
      throw new ResponseStatusException(HttpStatus.CONFLICT,"La cuenta debe volver a revisarse");
    String usuario=(String)bloqueada.getFirst().get("usuario");
    temporales.revocar(cuentaId,usuario);
    jdbc.update("""
      UPDATE cuentas SET usuario='retirada.'||id,referencia_erp=NULL,sesion_version=sesion_version+1 WHERE id=?
      """,cuentaId);
    temporales.auditar(cuentaId,"CUENTA_DOCENTE_LABORAL_RETIRADA",datos.actor()+" / ERP "+persona);
    return Map.of("estado","CONFIRMADA");
  }

  private UUID referenciaParaRetiro(UUID cuentaId) {
    return jdbc.queryForList("""
      SELECT c.referencia_erp FROM cuentas c
      WHERE c.id=? AND c.tipo='DOCENTE' AND c.origen_laboral AND c.referencia_erp IS NOT NULL
        AND NOT c.activo AND c.bloqueo_administrativo
        AND NOT EXISTS (SELECT 1 FROM cuentas otra WHERE otra.referencia_erp=c.referencia_erp AND otra.id<>c.id)
        AND EXISTS (SELECT 1 FROM auditoria_seguridad a WHERE a.cuenta_id=c.id AND a.accion='CUENTA_DOCENTE_LABORAL_CREADA')
        AND NOT EXISTS (SELECT 1 FROM auditoria_seguridad a WHERE a.cuenta_id=c.id
          AND a.accion NOT IN ('CUENTA_DOCENTE_LABORAL_CREADA','CUENTA_SUSPENDIDA'))
      """,UUID.class,cuentaId).stream().findFirst().orElseThrow(() ->
        new ResponseStatusException(HttpStatus.CONFLICT,"Solo se puede retirar una cuenta laboral suspendida, sin uso y sin otras cuentas vinculadas"));
  }

  @GetMapping("/{personaId}/retiro-erp")
  public Map<String,Boolean> revisarRetiroErp(@PathVariable UUID personaId) {
    return Map.of("admitido",!hayCuentaInstitucional(personaId));
  }

  @PutMapping("/{personaId}/retiro-erp") @Transactional
  public Map<String,String> retirarErp(@PathVariable UUID personaId,@RequestBody RetiroErp datos) {
    if (datos.actor()==null || datos.actor().isBlank())
      throw new ResponseStatusException(HttpStatus.BAD_REQUEST,"Responsable requerido");
    jdbc.query("SELECT pg_advisory_xact_lock(hashtextextended(?::text,413))",r -> {},personaId);
    var vinculadas=jdbc.queryForList("SELECT id,usuario FROM cuentas WHERE referencia_erp=? ORDER BY id FOR UPDATE",personaId);
    if (hayCuentaInstitucional(personaId))
      throw new ResponseStatusException(HttpStatus.CONFLICT,"La ficha tiene una cuenta con privilegios institucionales");
    jdbc.update("INSERT INTO ident_retiros_erp(persona_id) VALUES (?) ON CONFLICT DO NOTHING",personaId);
    for (var cuenta:vinculadas) {
      UUID id=(UUID)cuenta.get("id");
      String usuario=(String)cuenta.get("usuario");
      temporales.revocar(id,usuario);
      temporales.revocar(id,id.toString());
      jdbc.update("DELETE FROM oauth2_authorization_consent WHERE principal_name IN (?,?)",usuario,id.toString());
      jdbc.update("""
        UPDATE cuentas SET usuario='retirada.'||id,referencia_erp=NULL,activo=false,
          bloqueo_administrativo=true,retirada_erp=true,sesion_version=sesion_version+1 WHERE id=?
        """,id);
      temporales.auditar(id,"CUENTA_RETIRADA_POR_ELIMINACION_ERP",datos.actor()+" / ERP "+personaId);
    }
    return Map.of("estado","CONFIRMADA");
  }

  public record RetiroErp(String actor) {}

  private boolean hayCuentaInstitucional(UUID personaId) {
    return Boolean.TRUE.equals(jdbc.queryForObject("""
      SELECT EXISTS (SELECT FROM cuentas WHERE referencia_erp=?
        AND (tipo NOT IN ('DOCENTE','ESTUDIANTE') OR developer OR tesoreria))
      """,Boolean.class,personaId));
  }

  @GetMapping("/{personaId}/vinculos")
  public org.springframework.http.ResponseEntity<Map<String,Boolean>> vinculos(@PathVariable UUID personaId) {
    boolean vinculada=Boolean.TRUE.equals(jdbc.queryForObject("""
        SELECT EXISTS (SELECT 1 FROM cuentas WHERE referencia_erp=?)
        """,Boolean.class,personaId));
    return org.springframework.http.ResponseEntity.ok().cacheControl(org.springframework.http.CacheControl.noStore())
        .body(Map.of("vinculada",vinculada));
  }

  @PutMapping("/{personaId}/DOCENTE/laboral")
  @Transactional
  public org.springframework.http.ResponseEntity<Resultado> laboral(@PathVariable UUID personaId,
      @RequestBody CuentaLaboral datos) {
    String dni=datos.dni();
    if (dni==null || !dni.matches("[0-9]{8}"))
      throw new ResponseStatusException(HttpStatus.UNPROCESSABLE_ENTITY,"DNI docente inválido");
    Resultado resultado=cuentaLaboral(personaId,datos);
    return org.springframework.http.ResponseEntity.ok()
        .cacheControl(org.springframework.http.CacheControl.noStore()).body(resultado);
  }

  private Resultado cuentaLaboral(UUID persona,CuentaLaboral datos) {
    String dni=datos.dni();
    UUID existente=cuentaExistente(persona,"DOCENTE");
    if (existente!=null) return new Resultado(existente,"REUTILIZADA");
    if (Boolean.TRUE.equals(jdbc.queryForObject("""
        SELECT EXISTS(SELECT 1 FROM cuentas WHERE usuario=? AND (referencia_erp IS DISTINCT FROM ? OR tipo<>'DOCENTE'))
        """,Boolean.class,dni,persona)))
      throw new ResponseStatusException(HttpStatus.CONFLICT,"El DNI ya identifica otra cuenta");
    if (!datos.crear()) return new Resultado(null,"SIN_CUENTA");
    String clave=primeraPalabra(datos.nombres())+primeraPalabra(datos.apellidos())+dni.substring(0,2);
    UUID id=UUID.randomUUID();
    if (jdbc.update("""
        INSERT INTO cuentas(id,usuario,clave_hash,tipo,referencia_erp,activo,cambio_clave_obligatorio,origen_laboral)
        VALUES (?,?,?,'DOCENTE',?,true,false,true) ON CONFLICT DO NOTHING
        """,id,dni,claves.encode(clave),persona)==1) {
      temporales.auditar(id,"CUENTA_DOCENTE_LABORAL_CREADA","erp-integracion");
      return new Resultado(id,"CREADA",dni,clave);
    }
    existente=cuentaExistente(persona,"DOCENTE");
    if (existente!=null) return new Resultado(existente,"REUTILIZADA");
    throw new ResponseStatusException(HttpStatus.CONFLICT,"El DNI ya identifica otra cuenta");
  }

  private static String primeraPalabra(String valor) {
    if (valor!=null && valor.length()<=200) {
      String parte=valor.strip().split("(?U)\\s+",2)[0];
      String resultado=java.text.Normalizer.normalize(parte,java.text.Normalizer.Form.NFD)
          .replaceAll("\\p{M}+","").toLowerCase(java.util.Locale.ROOT).replaceAll("[^a-z]","");
      if (!resultado.isEmpty()) return resultado;
    }
    throw new ResponseStatusException(HttpStatus.UNPROCESSABLE_ENTITY,"El nombre oficial requiere revisión");
  }

  @PutMapping("/{personaId}/{tipo}")
  @Transactional
  public Resultado proyectar(@PathVariable UUID personaId, @PathVariable String tipo, @RequestBody Cuenta entrada) {
    if (entrada==null || !personaId.equals(entrada.personaId()) || !tipo.equals(entrada.tipo())
        || !List.of("DOCENTE","ESTUDIANTE").contains(tipo))
      throw new ResponseStatusException(HttpStatus.BAD_REQUEST,"Cuenta institucional inválida");
    if ("ESTUDIANTE".equals(tipo)) return estudianteOrdinario(personaId,entrada);
    // La proyección académica solo puede aprovisionar. Una cuenta existente conserva su acceso.
    UUID existente=cuentaExistente(personaId,tipo);
    if (existente!=null) return new Resultado(existente,"REUTILIZADA");
    if (!entrada.activa()) return new Resultado(null,"SIN_CUENTA");
    String usuario=entrada.usuario()==null?"":entrada.usuario().trim().toLowerCase();
    if (!usuario.matches("[a-z0-9._-]{4,120}"))
      throw new ResponseStatusException(HttpStatus.UNPROCESSABLE_ENTITY,"Identificación de acceso no disponible");
    if (jdbc.queryForObject("SELECT count(*) FROM cuentas WHERE usuario=? AND (referencia_erp IS DISTINCT FROM ? OR tipo<>?)",
      Long.class,usuario,personaId,tipo)>0)
      throw new ResponseStatusException(HttpStatus.CONFLICT,"Identificador de acceso ya asignado a otra cuenta");
    UUID id=UUID.randomUUID();
    if (jdbc.update("""
        INSERT INTO cuentas(id,usuario,clave_hash,tipo,referencia_erp,activo,cambio_clave_obligatorio)
        VALUES(?,?,?,?,?,TRUE,TRUE) ON CONFLICT DO NOTHING
        """,id,usuario,claves.encode(usuario),tipo,personaId)==1) {
      temporales.auditar(id,"CUENTA_INSTITUCIONAL_CREADA","erp-integracion");
      return new Resultado(id,"CREADA");
    }
    existente=cuentaExistente(personaId,tipo);
    if (existente!=null) return new Resultado(existente,"REUTILIZADA");
    throw new ResponseStatusException(HttpStatus.CONFLICT,"Cuenta o identificador en conflicto");
  }

  private Resultado estudianteOrdinario(UUID persona,Cuenta entrada) {
    var filas=jdbc.queryForList("""
      SELECT id,usuario,origen_siagie,activo,bloqueo_administrativo,resguardo_siagie FROM cuentas
      WHERE referencia_erp=? AND tipo='ESTUDIANTE' FOR UPDATE
      """,persona);
    if (!filas.isEmpty()) {
      var actual=filas.getFirst();
      UUID id=(UUID)actual.get("id");
      if (entrada.activa() && Boolean.TRUE.equals(entrada.solicitarAlta())
          && Boolean.TRUE.equals(actual.get("resguardo_siagie")) && !Boolean.TRUE.equals(actual.get("bloqueo_administrativo"))) {
        String usuario=(String)actual.get("usuario");
        if (!usuario.equals(entrada.usuario())) throw new ResponseStatusException(HttpStatus.CONFLICT,"El DNI de la cuenta no coincide");
        String temporal=temporales.generar();
        jdbc.update("""
          UPDATE cuentas SET activo=true,resguardo_siagie=false,clave_hash=?,cambio_clave_obligatorio=true,
            sesion_version=sesion_version+1 WHERE id=?
          """,claves.encode(temporal),id);
        temporales.revocar(id,usuario);
        custodia.actualizar(usuario,null);
        temporales.auditar(id,"CUENTA_ORDINARIA_HABILITADA","erp-integracion");
        return new Resultado(id,"REUTILIZADA",usuario,temporal);
      }
      if (!Boolean.TRUE.equals(actual.get("origen_siagie")) && !Boolean.TRUE.equals(actual.get("resguardo_siagie"))
          && !Boolean.TRUE.equals(actual.get("bloqueo_administrativo"))
          && Boolean.TRUE.equals(actual.get("activo"))!=entrada.activa()) {
        jdbc.update("UPDATE cuentas SET activo=?,sesion_version=sesion_version+1 WHERE id=?",entrada.activa(),id);
        if (!entrada.activa()) temporales.revocar(id,(String)actual.get("usuario"));
        temporales.auditar(id,entrada.activa()?"CUENTA_INSTITUCIONAL_ACTUALIZADA":"CUENTA_INSTITUCIONAL_SUSPENDIDA","erp-integracion");
      }
      return new Resultado(id,"REUTILIZADA");
    }
    if (!entrada.activa() || Boolean.FALSE.equals(entrada.solicitarAlta())) return new Resultado(null,"SIN_CUENTA");
    String usuario=entrada.usuario();
    if (usuario==null || !usuario.matches("[0-9]{8}"))
      throw new ResponseStatusException(HttpStatus.UNPROCESSABLE_ENTITY,"DNI requerido para el acceso estudiantil");
    String temporal=temporales.generar();
    UUID id=UUID.randomUUID();
    if (jdbc.update("""
      INSERT INTO cuentas(id,usuario,clave_hash,tipo,referencia_erp,activo,cambio_clave_obligatorio)
      VALUES(?,?,?,'ESTUDIANTE',?,true,true) ON CONFLICT DO NOTHING
      """,id,usuario,claves.encode(temporal),persona)==0) {
      UUID concurrente=cuentaExistente(persona,"ESTUDIANTE");
      if (concurrente!=null) return new Resultado(concurrente,"REUTILIZADA");
      throw new ResponseStatusException(HttpStatus.CONFLICT,"Identificador en uso por otra cuenta");
    }
    temporales.auditar(id,"CUENTA_INSTITUCIONAL_CREADA","erp-integracion");
    return new Resultado(id,"CREADA",usuario,temporal);
  }
}
