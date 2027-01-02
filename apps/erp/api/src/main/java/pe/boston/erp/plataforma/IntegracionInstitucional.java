package pe.boston.erp.plataforma;

import com.fasterxml.jackson.databind.ObjectMapper;
import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.nio.charset.StandardCharsets;
import java.time.Duration;
import java.time.Instant;
import java.util.ArrayList;
import java.util.Base64;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;

/** Concilia el estado ERP, entrega una solicitud cada vez y confirma solo tras HTTP 2xx del destino. */
@Component
public class IntegracionInstitucional {
  public record Docente(UUID personaId,String nombre) {}
  public record Curso(int version,UUID cursoId,UUID seccionId,UUID asignaturaId,int anio,
    String nivel,int grado,String seccion,String asignatura,String codigo,
    List<UUID> estudiantes,List<UUID> finalizados,List<Docente> docentes) {}
  public record Perfil(int version,UUID personaId,String tipo,String nombre) {}
  private record Solicitud(UUID id,String sistema,String entidadTipo,UUID entidadId,String accion,int intentos) {}
  private record Persona(UUID id,String nombres,String apellidos,String documento,String dni) {}
  private record Par(UUID seccion,UUID asignatura) {}
  public record EntregaTemporal(String usuario,String claveTemporal) {
    @Override public String toString() { return "EntregaTemporal[credencial reservada]"; }
  }
  private record Temporal(EntregaTemporal datos, Instant vence) {}
  private final Map<UUID,Temporal> temporales=new java.util.concurrent.ConcurrentHashMap<>();
  private final JdbcTemplate db;
  private final ObjectMapper json=new ObjectMapper();
  private final HttpClient http=HttpClient.newBuilder().connectTimeout(Duration.ofSeconds(3)).build();
  private final String tokenUri,identidadUrl,aulaUrl,secret;
  private String token;
  private Instant vencimiento=Instant.EPOCH;

  public IntegracionInstitucional(JdbcTemplate db,
      @Value("${BOSTON_TOKEN_URI:http://localhost:9000/oauth2/token}") String tokenUri,
      @Value("${BOSTON_IDENTIDAD_URL:http://localhost:9000}") String identidadUrl,
      @Value("${BOSTON_AULA_URL:http://localhost:8080}") String aulaUrl,
      @Value("${BOSTON_INTEGRACION_SECRET:cambiar-local-erp}") String secret) {
    this.db=db;this.tokenUri=tokenUri;this.identidadUrl=identidadUrl;
    this.aulaUrl=aulaUrl;this.secret=secret;
  }

  @Scheduled(fixedDelay=15000,initialDelay=8000)
  public void ejecutar() {
    try {
      temporales.entrySet().removeIf(fila -> fila.getValue().vence().isBefore(Instant.now()));
      for (UUID persona:db.queryForList("""
          SELECT persona_id FROM per_eliminaciones WHERE retirar_identidad ORDER BY ocurrido_en LIMIT 5
          """,UUID.class)) completarRetiroIdentidad(persona);
      reconciliar();
      db.update("UPDATE erp_solicitudes_externas SET estado='ERROR',motivo='Entrega interrumpida; se reintentará',actualizado_en=now() WHERE estado='PROCESANDO' AND actualizado_en<now()-interval '2 minutes'");
      for (int n=0;n<60;n++) {
        List<Solicitud> filas=db.query("""
          SELECT id,sistema,entidad_tipo,entidad_id,accion,intentos FROM erp_solicitudes_externas
          WHERE estado IN ('PENDIENTE_NO_CONECTADO','ERROR') AND (proximo_intento IS NULL OR proximo_intento<=now())
          ORDER BY creado_en,id LIMIT 1
          """,(r,i)->new Solicitud(r.getObject(1,UUID.class),r.getString(2),r.getString(3),
            r.getObject(4,UUID.class),r.getString(5),r.getInt(6)));
        if (filas.isEmpty()) break;
        Solicitud s=filas.getFirst();
        if (db.update("UPDATE erp_solicitudes_externas SET estado='PROCESANDO',actualizado_en=now() WHERE id=? AND estado IN ('PENDIENTE_NO_CONECTADO','ERROR')",s.id())!=1) continue;
        entregar(s);
      }
    } catch(Exception error) {
      org.slf4j.LoggerFactory.getLogger(getClass()).warn("Integración institucional pendiente: {}",resumen(error));
    }
  }

  /** Reconciliación por huella: la misma foto no crea solicitudes nuevas. */
  public void reconciliar() throws Exception {
    List<UUID> docentes=db.query("SELECT DISTINCT persona_id FROM per_condiciones WHERE tipo='DOCENTE' AND NOT origen_laboral",
      (r,n)->r.getObject(1,UUID.class));
    for(UUID id:docentes) {
      solicitar("IDENTIDAD","PERSONA",id,"DOCENTE",huellaCuenta(id,"DOCENTE"));
      solicitar("AULA","PERFIL",id,"DOCENTE",perfil(id,"DOCENTE"));
    }
    List<UUID> estudiantes=db.query("""
      SELECT DISTINCT persona_id FROM mat_matriculas
      WHERE persona_id IS NOT NULL AND estado<>'BORRADOR' AND NOT origen_siagie_2026
      """,
      (r,n)->r.getObject(1,UUID.class));
    for(UUID id:estudiantes) {
      if (usuarioSiagie(id,"ESTUDIANTE")==null)
        solicitar("IDENTIDAD","PERSONA",id,"ESTUDIANTE",huellaCuenta(id,"ESTUDIANTE"));
      solicitar("AULA","PERFIL",id,"ESTUDIANTE",perfil(id,"ESTUDIANTE"));
    }
    List<Par> pares=db.query("""
      SELECT s.id,a.id FROM ofe_secciones s JOIN ofe_asignaturas a
      ON a.anio=s.anio AND a.nivel=s.nivel AND a.grado=s.grado WHERE NOT s.solo_historica ORDER BY s.id,a.id
      """,(r,n)->new Par(r.getObject(1,UUID.class),r.getObject(2,UUID.class)));
    for(Par par:pares) {
      Curso curso=curso(par.seccion(),par.asignatura());
      solicitar("AULA","CURSO",curso.cursoId(),"PROYECTAR",curso);
    }
  }

  private void solicitar(String sistema,String tipo,UUID entidad,String accion,Object foto) throws Exception {
    String huella=UUID.nameUUIDFromBytes(json.writeValueAsBytes(foto)).toString();
    String clave="aula02:v1:"+sistema+":"+tipo+":"+entidad+":"+accion+":"+huella;
    db.update("""
      INSERT INTO erp_solicitudes_externas(id,clave_idempotencia,sistema,entidad_tipo,entidad_id,accion,motivo)
      VALUES(?,?,?,?,?,?,?) ON CONFLICT(clave_idempotencia) DO NOTHING
      """,UUID.randomUUID(),clave,sistema,tipo,entidad,accion,"Pendiente de confirmación del destino");
  }
  private Object huellaCuenta(UUID id,String tipo) {
    try { return cuenta(id,tipo); }
    catch(IllegalStateException error) { return tipo+":"+id+":"+resumen(error); }
  }

  private void entregar(Solicitud s) {
    try {
      int confirmaciones=0;
      if ("IDENTIDAD".equals(s.sistema())) {
        if ("SIAGIE_CUENTA".equals(s.entidadTipo())) {
          String usuario=usuarioSiagie(s.entidadId(),s.accion());
          if (usuario==null) throw new IllegalStateException("Falta la solicitud de cuenta SIAGIE");
          enviarCuentaSiagie(s,s.entidadId(),s.accion(),usuario);
          confirmaciones++;
        } else {
          UUID persona="MATRICULA".equals(s.entidadTipo())
            ?db.queryForObject("SELECT persona_id FROM mat_matriculas WHERE id=?",UUID.class,s.entidadId())
            :s.entidadId();
          if (persona==null) throw new IllegalStateException("Matrícula sin persona confirmada");
          if ("MATRICULA".equals(s.entidadTipo())) { enviarCuenta(s,persona,"ESTUDIANTE"); confirmaciones++; }
          else {
            long docente=db.queryForObject("SELECT count(*) FROM per_condiciones WHERE persona_id=? AND tipo='DOCENTE' AND NOT origen_laboral",Long.class,persona);
            long alumno=db.queryForObject("SELECT count(*) FROM mat_matriculas WHERE persona_id=? AND estado<>'BORRADOR' AND NOT origen_siagie_2026",Long.class,persona);
            if (docente>0) { enviarCuenta(s,persona,"DOCENTE"); confirmaciones++; }
            if (alumno>0) { enviarCuenta(s,persona,"ESTUDIANTE"); confirmaciones++; }
          }
        }
      } else if ("AULA".equals(s.sistema())) {
        if ("PERFIL".equals(s.entidadTipo())) {
          enviarPerfil(s); confirmaciones++;
        } else if ("CURSO".equals(s.entidadTipo())) {
          Par par=parDeCurso(s.entidadId());
          if (par==null) throw new IllegalStateException("Curso sin par institucional");
          enviarCurso(s,par); confirmaciones++;
        } else if ("ASIGNACION".equals(s.entidadTipo())) {
          Par par=db.query("SELECT seccion_id,asignatura_id FROM asi_asignaciones WHERE id=?",
            (r,n)->new Par(r.getObject(1,UUID.class),r.getObject(2,UUID.class)),s.entidadId()).getFirst();
          enviarCurso(s,par); confirmaciones++;
        } else if ("MATRICULA".equals(s.entidadTipo())) {
          List<Par> pares=db.query("""
            SELECT s.id,a.id FROM mat_matriculas m JOIN ofe_secciones s ON s.id=m.seccion_id
            JOIN ofe_asignaturas a ON a.anio=s.anio AND a.nivel=s.nivel AND a.grado=s.grado
            WHERE m.id=? AND NOT m.origen_siagie_2026 AND NOT s.solo_historica
            """,(r,n)->new Par(r.getObject(1,UUID.class),r.getObject(2,UUID.class)),s.entidadId());
          for(Par par:pares) { enviarCurso(s,par); confirmaciones++; }
        }
      }
      if (confirmaciones==0) throw new IllegalStateException("No hay proyección vigente que confirmar en el destino");
      db.update("UPDATE erp_solicitudes_externas SET estado='CONFIRMADA',motivo='Confirmada por el destino',intentos=intentos+1,proximo_intento=NULL,actualizado_en=now() WHERE id=?",s.id());
    } catch(Exception error) {
      boolean intervencion=error instanceof DestinoInvalido || error instanceof IllegalStateException;
      int demora=Math.min(900,5*(1<<Math.min(s.intentos(),7)));
      db.update("""
        UPDATE erp_solicitudes_externas SET estado=?,motivo=?,intentos=intentos+1,
        proximo_intento=CASE WHEN ? THEN NULL ELSE now()+(? * interval '1 second') END,actualizado_en=now()
        WHERE id=?
        """,intervencion?"INTERVENCION":"ERROR",resumen(error),intervencion,demora,s.id());
    }
  }

  private void enviarCuenta(Solicitud s,UUID persona,String tipo) throws Exception {
    String usuario=usuarioSiagie(persona,tipo);
    boolean alta="MATRICULA".equals(s.entidadTipo()) && "CUENTA_ESTUDIANTE".equals(s.accion());
    if (usuario!=null && "ESTUDIANTE".equals(tipo) && !alta) {
      enviarCuentaSiagie(s,persona,tipo,usuario);
      return;
    }
    var cuenta=cuenta(persona,tipo);
    var foto=new Cuenta(cuenta.personaId(),cuenta.tipo(),cuenta.usuario(),cuenta.activa(),alta);
    String ruta=identidadUrl+"/api/identidad/integracion/v1/cuentas/"+persona+"/"+tipo;
    var resultado=enviar(ruta,foto,s.id());
    if (alta && resultado.hasNonNull("claveTemporal")) {
      var entrega=new EntregaTemporal(resultado.path("usuario").asText(),resultado.path("claveTemporal").asText());
      temporales.put(s.entidadId(),new Temporal(entrega,Instant.now().plus(Duration.ofMinutes(15))));
    }
  }

  public EntregaTemporal tomarTemporal(UUID matricula) {
    Temporal dato=temporales.remove(matricula);
    return dato!=null && dato.vence().isAfter(Instant.now())?dato.datos():null;
  }

  private String usuarioSiagie(UUID persona,String tipo) {
    return db.queryForList("SELECT usuario FROM doc_siagie_cuentas WHERE persona_id=? AND tipo=?",
      String.class,persona,tipo).stream().findFirst().orElse(null);
  }

  private void enviarCuentaSiagie(Solicitud s,UUID persona,String tipo,String usuario) throws Exception {
    boolean codigo="ESTUDIANTE".equals(tipo) && Boolean.TRUE.equals(db.queryForObject("""
        SELECT EXISTS(SELECT 1 FROM doc_siagie_estudiantes h WHERE h.persona_id=? AND h.codigo_siagie=?
          AND NOT EXISTS(SELECT 1 FROM per_documentos d WHERE d.persona_id=h.persona_id
            AND d.tipo_codigo='DNI' AND d.numero_normalizado=h.codigo_siagie AND d.periodo @> now()))
        """,Boolean.class,persona,usuario));
    enviar(identidadUrl+"/api/identidad/integracion/v1/cuentas/"+persona+"/"+tipo+"/siagie",
      Map.of("usuario",usuario,"codigoSiagie",codigo),s.id());
  }
  private void enviarCurso(Solicitud s,Par par) throws Exception {
    Curso foto=curso(par.seccion(),par.asignatura());
    enviar(aulaUrl+"/api/aula/integracion/v1/cursos/"+foto.cursoId(),foto,s.id());
  }

  private void enviarPerfil(Solicitud s) throws Exception {
    if (!List.of("DOCENTE","ESTUDIANTE").contains(s.accion()))
      throw new IllegalStateException("Tipo de perfil académico inválido");
    Perfil foto=perfil(s.entidadId(),s.accion());
    enviar(aulaUrl+"/api/aula/integracion/v1/perfiles/"+foto.personaId()+"/"+foto.tipo(),foto,s.id());
  }

  private Perfil perfil(UUID id,String tipo) {
    Persona p=persona(id);
    return new Perfil(1,id,tipo,(p.nombres()+" "+p.apellidos()).trim());
  }

  private record Cuenta(UUID personaId,String tipo,String usuario,boolean activa,Boolean solicitarAlta) {}
  private Cuenta cuenta(UUID id,String tipo) {
    Persona p=persona(id);
    boolean docente="DOCENTE".equals(tipo);
    String usuario=docente?p.documento():p.dni();
    if (docente && usuario==null) throw new IllegalStateException("Documento requerido para la cuenta docente");
    boolean activa="DOCENTE".equals(tipo)
      ?db.queryForObject("SELECT EXISTS(SELECT 1 FROM per_condiciones WHERE persona_id=? AND tipo='DOCENTE' AND periodo @> now())",Boolean.class,id)
      :db.queryForObject("SELECT EXISTS(SELECT 1 FROM mat_matriculas WHERE persona_id=? AND estado IN ('VIGENTE','FINALIZADA') AND NOT origen_siagie_2026)",Boolean.class,id);
    return new Cuenta(id,tipo,usuario,activa,null);
  }
  private Persona persona(UUID id) {
    var filas=db.query("""
      SELECT p.id,p.nombres,p.apellidos,d.numero_normalizado,
        CASE WHEN d.tipo_codigo='DNI' AND d.pais_emisor='PE' THEN d.numero_normalizado END
      FROM per_personas p LEFT JOIN LATERAL (
        SELECT numero_normalizado,tipo_codigo,pais_emisor FROM per_documentos WHERE persona_id=p.id AND principal AND periodo @> now()
        ORDER BY vigente_desde DESC LIMIT 1) d ON true WHERE p.id=?
      """,(r,n)->new Persona(r.getObject(1,UUID.class),r.getString(2),r.getString(3),
        r.getString(4),r.getString(5)),id);
    if (filas.isEmpty()) throw new IllegalStateException("Persona ya no disponible en ERP");
    return filas.getFirst();
  }
  private Par parDeCurso(UUID id) {
    var pares=db.query("""
      SELECT s.id,a.id FROM ofe_secciones s JOIN ofe_asignaturas a
      ON a.anio=s.anio AND a.nivel=s.nivel AND a.grado=s.grado WHERE NOT s.solo_historica
      """,(r,n)->new Par(r.getObject(1,UUID.class),r.getObject(2,UUID.class)));
    return pares.stream().filter(p->id.equals(cursoId(p.seccion(),p.asignatura()))).findFirst().orElse(null);
  }
  private static UUID cursoId(UUID seccion,UUID asignatura) {
    return UUID.nameUUIDFromBytes(("bbs:aula:curso:v1:"+seccion+":"+asignatura).getBytes(StandardCharsets.UTF_8));
  }
  private Curso curso(UUID seccion,UUID asignatura) {
    var datos=db.query("""
      SELECT s.anio,s.nivel,s.grado,s.nombre,a.codigo,a.nombre
      FROM ofe_secciones s JOIN ofe_asignaturas a ON a.anio=s.anio AND a.nivel=s.nivel AND a.grado=s.grado
      WHERE s.id=? AND a.id=? AND NOT s.solo_historica
      """,(r,n)->new Object[]{r.getInt(1),r.getString(2),r.getInt(3),r.getString(4),r.getString(5),r.getString(6)},seccion,asignatura);
    if (datos.isEmpty()) throw new IllegalStateException("Oferta incompleta para curso");
    Object[] d=datos.getFirst();
    List<UUID> alumnos=db.query("""
      SELECT DISTINCT persona_id FROM mat_matriculas WHERE seccion_id=? AND estado='VIGENTE'
      ORDER BY persona_id
      """,(r,n)->r.getObject(1,UUID.class),seccion);
    List<UUID> finalizados=db.query("""
      SELECT DISTINCT persona_id FROM mat_matriculas WHERE seccion_id=? AND estado='FINALIZADA' AND NOT origen_siagie_2026
      ORDER BY persona_id
      """,(r,n)->r.getObject(1,UUID.class),seccion);
    List<Docente> docentes=db.query("""
      SELECT DISTINCT p.id,p.nombres||' '||p.apellidos FROM asi_asignaciones a
      JOIN per_personas p ON p.id=a.docente_id
      WHERE a.seccion_id=? AND a.asignatura_id=? AND a.estado='ACTIVA'
      AND (a.hasta IS NULL OR a.hasta>=current_date)
      AND EXISTS(SELECT 1 FROM per_condiciones c WHERE c.persona_id=a.docente_id
        AND c.tipo='DOCENTE' AND c.periodo @> now())
      ORDER BY p.id
      """,(r,n)->new Docente(r.getObject(1,UUID.class),r.getString(2)),seccion,asignatura);
    return new Curso(2,cursoId(seccion,asignatura),seccion,asignatura,(int)d[0],(String)d[1],
      (int)d[2],(String)d[3],(String)d[5],(String)d[4],alumnos,finalizados,docentes);
  }

  public record AccesoLaboral(String estado,String usuario,String claveTemporal) {
    @Override public String toString() { return "AccesoLaboral[estado="+estado+"]"; }
  }

  public void validarRetiroIdentidad(UUID persona) {
    try {
      var solicitud=HttpRequest.newBuilder(URI.create(rutaRetiroErp(persona)))
        .timeout(Duration.ofSeconds(5)).header("Authorization","Bearer "+token()).GET().build();
      var respuesta=http.send(solicitud,HttpResponse.BodyHandlers.ofString());
      if (respuesta.statusCode()==200) {
        var admision=json.readTree(respuesta.body()).path("admitido");
        if (admision.isBoolean()) {
          if (admision.asBoolean()) return;
          throw new org.springframework.web.server.ResponseStatusException(
              org.springframework.http.HttpStatus.CONFLICT,"La ficha tiene una cuenta con privilegios institucionales");
        }
      }
    } catch (org.springframework.web.server.ResponseStatusException error) { throw error; }
    catch (InterruptedException error) { Thread.currentThread().interrupt(); }
    catch (Exception error) { /* Sin verificación se conserva la ficha. */ }
    throw new org.springframework.web.server.ResponseStatusException(
        org.springframework.http.HttpStatus.SERVICE_UNAVAILABLE,"No se pudo verificar la cuenta vinculada");
  }

  public boolean completarRetiroIdentidad(UUID persona) {
    var actores=db.queryForList("""
      SELECT actor_sub FROM per_eliminaciones WHERE persona_id=? AND retirar_identidad
      """,String.class,persona);
    if (actores.isEmpty()) return true;
    try {
      enviar(rutaRetiroErp(persona), Map.of("actor",actores.getFirst()),persona);
      db.update("UPDATE per_eliminaciones SET retirar_identidad=false WHERE persona_id=?",persona);
      return true;
    } catch (InterruptedException error) {
      Thread.currentThread().interrupt();
    } catch (Exception error) {
      org.slf4j.LoggerFactory.getLogger(getClass()).warn("Retiro de Identidad pendiente para ficha {}",persona);
    }
    return false;
  }

  private String rutaRetiroErp(UUID persona) {
    return identidadUrl+"/api/identidad/integracion/v1/cuentas/"+persona+"/retiro-erp";
  }

  UUID personaParaRetiroLaboral(UUID cuenta) {
    return UUID.fromString(retiroLaboral(cuenta,null).path("personaId").asText());
  }

  void retirarCuentaLaboral(UUID cuenta,UUID persona,String actor) {
    retiroLaboral(cuenta,Map.of("personaId",persona,"actor",actor));
  }

  private com.fasterxml.jackson.databind.JsonNode retiroLaboral(UUID cuenta,Map<String,?> datos) {
    try {
      var solicitud=HttpRequest.newBuilder(URI.create(identidadUrl+"/api/identidad/integracion/v1/cuentas/laboral/"+cuenta+"/retiro"))
          .timeout(Duration.ofSeconds(8)).header("Authorization","Bearer "+token());
      if (datos==null) solicitud.GET();
      else solicitud.header("Content-Type","application/json")
          .PUT(HttpRequest.BodyPublishers.ofString(json.writeValueAsString(datos)));
      var respuesta=http.send(solicitud.build(),HttpResponse.BodyHandlers.ofString());
      if (respuesta.statusCode()==200) return json.readTree(respuesta.body());
      if (respuesta.statusCode()==409) throw new org.springframework.web.server.ResponseStatusException(
          org.springframework.http.HttpStatus.CONFLICT,"Solo se puede retirar una cuenta laboral suspendida, sin uso y sin otras cuentas vinculadas");
    } catch (org.springframework.web.server.ResponseStatusException error) { throw error; }
    catch (InterruptedException error) { Thread.currentThread().interrupt(); }
    catch (Exception error) { /* La respuesta de Identidad se mantiene privada. */ }
    throw new org.springframework.web.server.ResponseStatusException(
        org.springframework.http.HttpStatus.SERVICE_UNAVAILABLE,"Identidad no confirmó el retiro de la cuenta");
  }

  public AccesoLaboral cuentaLaboral(UUID persona,String dni,String nombres,String apellidos,boolean crear) {
    try {
      var solicitud=HttpRequest.newBuilder(URI.create(identidadUrl+"/api/identidad/integracion/v1/cuentas/"+persona+"/DOCENTE/laboral"))
          .timeout(Duration.ofSeconds(10)).header("Authorization","Bearer "+token()).header("Content-Type","application/json")
          .PUT(HttpRequest.BodyPublishers.ofString(json.writeValueAsString(Map.of(
              "dni",dni,"nombres",nombres,"apellidos",apellidos,"crear",crear)))).build();
      var respuesta=http.send(solicitud,HttpResponse.BodyHandlers.ofString());
      if (respuesta.statusCode()==200) {
        var datos=json.readTree(respuesta.body());
        return new AccesoLaboral(datos.path("estado").asText(),datos.path("usuario").asText(null),
            datos.path("claveTemporal").asText(null));
      }
      if (respuesta.statusCode()==409) return new AccesoLaboral("CONFLICTO",null,null);
      if (respuesta.statusCode()==422) return new AccesoLaboral("IDENTIDAD_INVALIDA",null,null);
    } catch (InterruptedException error) {
      Thread.currentThread().interrupt();
    } catch (Exception error) {
      // La emisión persiste sin exponer la respuesta ni credenciales remotas.
    }
    return new AccesoLaboral("PENDIENTE",null,null);
  }

  private synchronized String token() throws Exception {
    if (token!=null && Instant.now().isBefore(vencimiento)) return token;
    String basic=Base64.getEncoder().encodeToString(("erp-integracion:"+secret).getBytes(StandardCharsets.UTF_8));
    var solicitud=HttpRequest.newBuilder(URI.create(tokenUri)).timeout(Duration.ofSeconds(8))
      .header("Authorization","Basic "+basic).header("Content-Type","application/x-www-form-urlencoded")
      .POST(HttpRequest.BodyPublishers.ofString("grant_type=client_credentials&scope=identidad.provision%20aula.proyectar")).build();
    var respuesta=http.send(solicitud,HttpResponse.BodyHandlers.ofString());
    if (respuesta.statusCode()!=200) throw new Exception("Token de integración: HTTP "+respuesta.statusCode());
    var datos=json.readTree(respuesta.body());
    token=datos.path("access_token").asText();
    vencimiento=Instant.now().plusSeconds(Math.max(10,datos.path("expires_in").asLong(300)-30));
    return token;
  }
  com.fasterxml.jackson.databind.JsonNode registroFamiliar(String ruta,Object decision) {
    try {
      var solicitud=HttpRequest.newBuilder(URI.create(identidadUrl+"/api/identidad/integracion/v1/familiar"+ruta))
        .timeout(Duration.ofSeconds(12)).header("Authorization","Bearer "+token());
      if (decision==null) solicitud.GET();
      else solicitud.header("Content-Type","application/json")
        .PUT(HttpRequest.BodyPublishers.ofString(json.writeValueAsString(decision)));
      var respuesta=http.send(solicitud.build(),HttpResponse.BodyHandlers.ofString());
      if (respuesta.statusCode()==200) return json.readTree(respuesta.body());
      if (respuesta.statusCode()==409) throw new org.springframework.web.server.ResponseStatusException(
          org.springframework.http.HttpStatus.CONFLICT,"Revisa y confirma expresamente la actualización de contraseña");
      if (respuesta.statusCode()==404) throw new org.springframework.web.server.ResponseStatusException(org.springframework.http.HttpStatus.NOT_FOUND);
    } catch (org.springframework.web.server.ResponseStatusException e) { throw e; }
    catch (InterruptedException e) { Thread.currentThread().interrupt(); }
    catch (Exception e) { /* Solo se comunica la indisponibilidad, sin datos privados. */ }
    throw new org.springframework.web.server.ResponseStatusException(org.springframework.http.HttpStatus.SERVICE_UNAVAILABLE,
        "Identidad no confirmó la operación");
  }

  private com.fasterxml.jackson.databind.JsonNode enviar(String destino,Object foto,UUID operacion) throws Exception {
    var solicitud=HttpRequest.newBuilder(URI.create(destino)).timeout(Duration.ofSeconds(12))
      .header("Authorization","Bearer "+token()).header("Content-Type","application/json")
      .header("X-Operacion-Id",operacion.toString())
      .PUT(HttpRequest.BodyPublishers.ofString(json.writeValueAsString(foto))).build();
    var respuesta=http.send(solicitud,HttpResponse.BodyHandlers.ofString());
    if (respuesta.statusCode()==401) { token=null; throw new Exception("Token de integración rechazado"); }
    if (respuesta.statusCode()>=400 && respuesta.statusCode()<500)
      throw new DestinoInvalido("Destino rechazó la proyección: HTTP "+respuesta.statusCode());
    if (respuesta.statusCode()<200 || respuesta.statusCode()>=300)
      throw new Exception("Destino temporalmente no disponible: HTTP "+respuesta.statusCode());
    com.fasterxml.jackson.databind.JsonNode confirmado;
    try { confirmado=json.readTree(respuesta.body()); }
    catch (com.fasterxml.jackson.core.JsonProcessingException error) { throw new Exception("Respuesta de integración inválida"); }
    if (!confirmado.hasNonNull("estado") || !List.of("CONFIRMADA","CREADA","REUTILIZADA","SIN_CUENTA").contains(confirmado.get("estado").asText()))
      throw new Exception("Destino no confirmó la operación");
    return confirmado;
  }
  private static String resumen(Exception error) {
    String texto=error.getMessage();
    String limpio=(texto==null?error.getClass().getSimpleName():texto).replaceAll("[\\r\\n]"," ");
    return limpio.substring(0,Math.min(180,limpio.length()));
  }
  private static final class DestinoInvalido extends Exception {
    DestinoInvalido(String mensaje) { super(mensaje); }
  }
}
