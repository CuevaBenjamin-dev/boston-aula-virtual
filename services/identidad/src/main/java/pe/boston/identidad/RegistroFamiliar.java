package pe.boston.identidad;

import java.time.Duration;
import java.time.Instant;
import java.time.OffsetDateTime;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import org.springframework.http.HttpStatus;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.server.ResponseStatusException;

@Service
class RegistroFamiliar {
  record Persona(String dni,String nombre) {}
  record Envio(int anio,Persona apoderado,List<Persona> estudiantes,String clave,UUID comprobante,List<UUID> comprobantesAnteriores) {
    Envio(int anio,Persona apoderado,List<Persona> estudiantes,String clave,UUID comprobante) {
      this(anio,apoderado,estudiantes,clave,comprobante,List.of());
    }
    @Override public String toString() { return "Envio[datos reservados]"; }
  }
  record Recibo(UUID comprobante,int anio,boolean repetida,boolean recordatorio,long segundos,List<String> registrosAnteriores) {
    Recibo conRegistrosAnteriores(List<String> anteriores) {
      return new Recibo(comprobante,anio,repetida,recordatorio,segundos,anteriores);
    }
  }
  record Conteo(long total,long vencidas) {}
  record Decision(int anio,boolean aprobar,Map<String,UUID> elegibles,Set<String> actualizaciones,String operador) {
    Decision(int anio,boolean aprobar,Map<String,UUID> elegibles) { this(anio,aprobar,elegibles,Set.of(),null); }
    boolean confirmaActualizacion(String dni) { return actualizaciones!=null && actualizaciones.contains(dni); }
  }
  private static final String ESPERA_SUPERADA="s.anio=2026 AND s.recibido_en<=now()-interval '10 minutes'";
  private final JdbcTemplate db;
  private final PasswordEncoder claves;
  private final TemporalesEstudiantiles temporales;
  private final CustodiaSiagie custodia;
  private Instant periodo=Instant.EPOCH;
  private int solicitudes;

  RegistroFamiliar(JdbcTemplate db,PasswordEncoder claves,TemporalesEstudiantiles temporales,CustodiaSiagie custodia) {
    this.db=db; this.claves=claves; this.temporales=temporales; this.custodia=custodia;
  }

  private synchronized void limitar() {
    Instant ahora=Instant.now();
    if (!ahora.isBefore(periodo.plusSeconds(60))) { periodo=ahora; solicitudes=0; }
    if (++solicitudes>20) throw new ResponseStatusException(HttpStatus.TOO_MANY_REQUESTS);
  }

  static void candidato(Envio datos) {
    anio(datos.anio());
    if (!personaValida(datos.apoderado(),"[0-9]{8}") || datos.estudiantes()==null || datos.estudiantes().isEmpty()
        || datos.estudiantes().size()>6 || datos.clave()==null || datos.clave().length()<5 || datos.clave().length()>128)
      throw invalido();
    var dnis=new HashSet<String>();
    for (Persona persona:datos.estudiantes()) {
      if (!personaValida(persona,datos.anio()==2026?"[0-9]{1,24}":"[0-9]{8}") || !dnis.add(persona.dni()) || datos.apoderado().dni().equals(persona.dni()))
        throw invalido();
    }
  }

  private static boolean personaValida(Persona persona,String patron) {
    return persona!=null && persona.dni()!=null && persona.dni().matches(patron)
        && persona.nombre()!=null && persona.nombre().length()<=200
        && persona.nombre().strip().matches("[\\p{L}\\p{M}.'’ -]+ +[\\p{L}\\p{M}.'’ -]+");
  }

  @Transactional
  public Recibo enviar(Envio datos) {
    limitar();
    candidato(datos);
    var anteriores=registrosPropiosAnteriores(datos);
    UUID id=UUID.randomUUID();
    db.update("INSERT INTO familiar_solicitudes(id,anio) VALUES (?,?)",id,datos.anio());
    int nuevas=0;
    // El orden común evita interbloqueos entre solicitudes con hermanos solapados.
    for (var estudiante:datos.estudiantes().stream().sorted(java.util.Comparator.comparing(Persona::dni)).toList()) {
      nuevas+=db.update("""
          INSERT INTO familiar_estudiantes(solicitud_id,dni,nombre,clave_hash) VALUES (?,?,?,?)
          ON CONFLICT DO NOTHING
          """,id,estudiante.dni(),estudiante.nombre().strip(),claves.encode(datos.clave()));
    }
    if (nuevas>0) {
      db.update("UPDATE familiar_solicitudes SET apoderado_dni=?,apoderado_nombre=? WHERE id=?",
          datos.apoderado().dni(),datos.apoderado().nombre().strip(),id);
    } else if (datos.comprobante()!=null && Boolean.TRUE.equals(db.queryForObject("""
        SELECT EXISTS(SELECT FROM familiar_estudiantes WHERE solicitud_id=? AND estado='PENDIENTE' AND dni=ANY(?))
        """,Boolean.class,datos.comprobante(),dbArray(datos.estudiantes())))) {
      db.update("DELETE FROM familiar_solicitudes WHERE id=?",id);
      return recibo(datos.comprobante(),true).conRegistrosAnteriores(anteriores);
    }
    db.update("""
      DELETE FROM familiar_solicitudes WHERE recibido_en<now()-interval '24 hours' AND apoderado_dni IS NULL
        AND NOT EXISTS(SELECT FROM familiar_estudiantes WHERE solicitud_id=familiar_solicitudes.id)
      """);
    return recibo(id,false).conRegistrosAnteriores(anteriores);
  }

  private List<String> registrosPropiosAnteriores(Envio datos) {
    if (datos.anio()!=2026) return List.of();
    var comprobantes=new HashSet<UUID>();
    if (datos.comprobante()!=null) comprobantes.add(datos.comprobante());
    if (datos.comprobantesAnteriores()!=null)
      datos.comprobantesAnteriores().stream().limit(8).filter(java.util.Objects::nonNull).forEach(comprobantes::add);
    if (comprobantes.isEmpty()) return List.of();
    // Cada comprobante debe corresponder al mismo apoderado y a un hijo ya aprobado.
    return db.queryForList("""
      SELECT DISTINCT e.dni FROM familiar_estudiantes e JOIN familiar_solicitudes s ON s.id=e.solicitud_id
      WHERE s.id=ANY(CAST(? AS uuid[])) AND s.apoderado_dni=? AND e.dni=ANY(?) AND e.estado IN ('HABILITADA','PERSONALIZADA')
      ORDER BY e.dni
      """,String.class,comprobantes.stream().map(UUID::toString).toArray(String[]::new),datos.apoderado().dni(),dbArray(datos.estudiantes()));
  }

  private static String[] dbArray(List<Persona> personas) { return personas.stream().map(Persona::dni).toArray(String[]::new); }

  Recibo recibo(UUID id,boolean repetida) {
    return db.query("SELECT anio,recibido_en FROM familiar_solicitudes WHERE id=?", (r,n) -> {
      int anio=r.getInt(1);
      long segundos=Duration.between(Instant.now(),r.getObject(2,OffsetDateTime.class).toInstant().plusSeconds(600)).toSeconds();
      return new Recibo(id,anio,repetida,anio==2026 && segundos<=0,anio==2026?Math.max(0,segundos):0,List.of());
    },id).stream().findFirst().orElseThrow(() -> new ResponseStatusException(HttpStatus.NOT_FOUND));
  }

  List<Map<String,Object>> resueltas(int pagina) {
    return db.queryForList("""
      SELECT id,anio,recibido_en::text recibido,apoderado_dni,apoderado_nombre,false AS recordatorio
      FROM familiar_solicitudes s WHERE s.apoderado_dni IS NOT NULL AND EXISTS (
        SELECT 1 FROM familiar_estudiantes e WHERE e.solicitud_id=s.id AND e.estado IN ('HABILITADA','PERSONALIZADA'))
      ORDER BY recibido_en DESC,id LIMIT 25 OFFSET ?
      """,25L*pagina);
  }

  long cantidadResueltas() {
    return db.queryForObject("""
      SELECT count(*) FROM familiar_solicitudes s WHERE apoderado_dni IS NOT NULL AND EXISTS (
        SELECT 1 FROM familiar_estudiantes e WHERE e.solicitud_id=s.id AND e.estado IN ('HABILITADA','PERSONALIZADA'))
      """,Long.class);
  }

  Map<String,Object> apoderado(UUID id) {
    return db.queryForList("""
      SELECT anio,apoderado_dni,apoderado_nombre FROM familiar_solicitudes WHERE id=? AND apoderado_dni IS NOT NULL
      """,id).stream().findFirst().orElseThrow(() -> new ResponseStatusException(HttpStatus.NOT_FOUND));
  }

  List<Map<String,Object>> pendientes(int pagina) {
    return db.queryForList("""
      SELECT id,anio,recibido_en::text recibido,apoderado_dni,apoderado_nombre,
        %s AS recordatorio
      FROM familiar_solicitudes s WHERE EXISTS (SELECT FROM familiar_estudiantes
        WHERE solicitud_id=s.id AND estado='PENDIENTE') ORDER BY recibido_en,id LIMIT 25 OFFSET ?
      """.formatted(ESPERA_SUPERADA),pagina*25);
  }

  long cantidad() {
    return db.queryForObject("SELECT count(DISTINCT solicitud_id) FROM familiar_estudiantes WHERE estado='PENDIENTE'",Long.class);
  }

  Conteo conteo() {
    return db.queryForObject("""
      SELECT count(*), count(*) FILTER (WHERE %s)
      FROM familiar_solicitudes s WHERE EXISTS (
        SELECT FROM familiar_estudiantes e WHERE e.solicitud_id=s.id AND e.estado='PENDIENTE'
      )
      """.formatted(ESPERA_SUPERADA),(r,n)->new Conteo(r.getLong(1),r.getLong(2)));
  }

  List<Map<String,Object>> estudiantes(UUID id) {
    return db.queryForList("""
      SELECT e.dni,e.nombre,e.estado,c.referencia_erp persona,
        (coalesce(c.tipo='ESTUDIANTE' AND c.activo AND NOT c.resguardo_siagie,false) OR EXISTS (
          SELECT 1 FROM familiar_estudiantes anterior WHERE anterior.dni=e.dni AND anterior.solicitud_id<>e.solicitud_id
            AND anterior.estado IN ('HABILITADA','PERSONALIZADA'))) previamente_activada,
        CASE WHEN c.id IS NULL THEN 'SIN_CUENTA' WHEN c.tipo<>'ESTUDIANTE' THEN 'CONFLICTO'
          WHEN c.bloqueo_administrativo THEN 'BLOQUEADA'
          WHEN NOT c.cambio_clave_obligatorio THEN 'PERSONALIZADA'
          WHEN c.resguardo_siagie THEN 'EN_RESGUARDO' ELSE 'TEMPORAL' END cuenta
      FROM familiar_estudiantes e LEFT JOIN cuentas c ON c.usuario=e.dni WHERE e.solicitud_id=? ORDER BY e.dni
      """,id);
  }

  @Transactional
  public Map<String,String> decidir(UUID id,Decision decision) {
    anio(decision.anio());
    int anioOriginal=db.query("SELECT anio FROM familiar_solicitudes WHERE id=? AND apoderado_dni IS NOT NULL FOR UPDATE",
        (rs,n)->rs.getInt(1),id).stream().findFirst().orElseThrow(() -> new ResponseStatusException(HttpStatus.NOT_FOUND));
    db.update("UPDATE familiar_solicitudes SET anio=? WHERE id=?",decision.anio(),id);
    var resultados=new java.util.LinkedHashMap<String,String>();
    for (var fila:db.queryForList("SELECT dni,estado,clave_hash FROM familiar_estudiantes WHERE solicitud_id=? ORDER BY dni FOR UPDATE",id)) {
      String dni=(String)fila.get("dni");
      String estado=(String)fila.get("estado");
      if ("PENDIENTE".equals(estado)) {
        UUID persona=decision.aprobar() && decision.elegibles()!=null?decision.elegibles().get(dni):null;
        estado=!decision.aprobar()?"RECHAZADA":persona==null?"ORIENTACION":activar(persona,dni,(String)fila.get("clave_hash"),id,anioOriginal==2026,decision);
        db.update("UPDATE familiar_estudiantes SET estado=?,clave_hash=NULL WHERE solicitud_id=? AND dni=?",estado,id,dni);
      }
      resultados.put(dni,estado);
    }
    return resultados;
  }

  private String activar(UUID persona,String dni,String hash,UUID solicitud,boolean familiar2026,Decision decision) {
    var cuentas=db.queryForList("""
      SELECT id,usuario,tipo,referencia_erp,activo,bloqueo_administrativo,resguardo_siagie,cambio_clave_obligatorio
      FROM cuentas WHERE usuario=? OR (tipo='ESTUDIANTE' AND referencia_erp=?) ORDER BY id FOR UPDATE
      """,dni,persona);
    boolean aprobadaAntes=familiar2026 && Boolean.TRUE.equals(db.queryForObject("""
      SELECT EXISTS (SELECT 1 FROM familiar_estudiantes WHERE dni=? AND solicitud_id<>?
        AND estado IN ('HABILITADA','PERSONALIZADA'))
      """,Boolean.class,dni,solicitud));
    if (cuentas.isEmpty()) {
      if (aprobadaAntes) exigirConfirmacion(decision,dni);
      if (!dni.matches("[0-9]{8}")) return "ORIENTACION";
      UUID id=UUID.randomUUID();
      int nuevas=db.update("""
        INSERT INTO cuentas(id,usuario,clave_hash,tipo,referencia_erp,activo,cambio_clave_obligatorio,origen_siagie)
        VALUES(?,?,?,'ESTUDIANTE',?,true,false,true) ON CONFLICT DO NOTHING
        """,id,dni,hash,persona);
      if (familiar2026 && nuevas==1) auditarActivacion(id,solicitud,decision,aprobadaAntes);
      return nuevas==1?"HABILITADA":"CONFLICTO";
    }
    var cuenta=cuentas.getFirst();
    if (cuentas.size()!=1 || !dni.equals(cuenta.get("usuario")) || !persona.equals(cuenta.get("referencia_erp"))
        || !"ESTUDIANTE".equals(cuenta.get("tipo"))) return "CONFLICTO";
    if (Boolean.TRUE.equals(cuenta.get("bloqueo_administrativo"))
        || !Boolean.TRUE.equals(cuenta.get("activo")) && !Boolean.TRUE.equals(cuenta.get("resguardo_siagie")))
      return "BLOQUEADA";
    boolean activa=Boolean.TRUE.equals(cuenta.get("activo")) && !Boolean.TRUE.equals(cuenta.get("resguardo_siagie"));
    boolean actualizar=familiar2026 && (aprobadaAntes || activa);
    if (actualizar) exigirConfirmacion(decision,dni);
    if (!familiar2026 && !Boolean.TRUE.equals(cuenta.get("cambio_clave_obligatorio"))) return "PERSONALIZADA";
    UUID id=(UUID)cuenta.get("id");
    db.update("""
      UPDATE cuentas SET activo=true,resguardo_siagie=false,origen_siagie=true,clave_hash=?,cambio_clave_obligatorio=false,
        intentos_fallidos=0,bloqueado_hasta=NULL,sesion_version=sesion_version+1 WHERE id=?
      """,hash,id);
    temporales.revocar(id,dni);
    custodia.actualizar(dni,null);
    if (familiar2026) auditarActivacion(id,solicitud,decision,actualizar);
    return "HABILITADA";
  }

  private void auditarActivacion(UUID cuenta,UUID solicitud,Decision decision,boolean actualizacion) {
    temporales.auditar(cuenta,actualizacion?"CLAVE_FAMILIAR_ACTUALIZADA":"ACTIVACION_FAMILIAR_2026",
        "solicitud="+solicitud+"; operador="+(decision.operador()==null?"integracion-erp":decision.operador()));
  }

  private static void exigirConfirmacion(Decision decision,String dni) {
    if (!decision.confirmaActualizacion(dni))
      throw new ResponseStatusException(HttpStatus.CONFLICT,"Confirma expresamente la actualización de contraseña");
  }

  static void anio(int anio) { if (anio!=2026 && anio!=2027) throw invalido(); }
  private static ResponseStatusException invalido() {
    return new ResponseStatusException(HttpStatus.BAD_REQUEST,"Revisa los datos de la solicitud");
  }
}
