package pe.boston.erp.documentos.application;

import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.UUID;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.http.HttpStatus;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Service;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.transaction.support.TransactionTemplate;
import org.springframework.web.server.ResponseStatusException;
import pe.boston.erp.documentos.domain.DiagnosticoPdf;
import pe.boston.erp.plataforma.MatriculaAnualLock;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.ObjectMapper;

@Service
public class IncorporacionSiagie {
  public record Configuracion(boolean habilitado) {}
  public record TutorVinculado(UUID id, UUID personaId, String nombre, boolean tutoriaRegistrada) {}
  public record Vinculos(UUID estudianteId, UUID matriculaId, String estadoMatricula,
      String nivel, int grado, String seccion, TutorVinculado tutor) {}
  public record Incorporada(int posicion, String estado, String motivo, String cuentaEstudiante,
      String cuentaTutor, Vinculos vinculos) {}
  public record Resultado(int posicion, String estado, String motivo, String cuentaEstudiante, String cuentaTutor) {}
  private record Nombre(String nombres, String apellidos) {
    String clave() { return DiagnosticoPdf.normalizar(apellidos)+","+DiagnosticoPdf.normalizar(nombres); }
  }
  private record Tutor(UUID id, UUID personaId, Nombre nombre) {}
  private record Persona(UUID id, Nombre nombre, boolean documentoVigente, boolean nacimiento) {}
  private record Matricula(UUID id, UUID seccion, String estado) {}
  private static final int ANIO = 2026;
  private final JdbcTemplate db;
  private final TransactionTemplate tx;
  private final ObjectMapper json;

  public IncorporacionSiagie(JdbcTemplate db, PlatformTransactionManager manager, ObjectMapper json) {
    this.db=db;
    this.tx=new TransactionTemplate(manager);
    this.json=json;
  }

  public Configuracion configuracion() {
    return new Configuracion(Boolean.TRUE.equals(
        db.queryForObject("SELECT habilitado FROM doc_siagie_config WHERE id",Boolean.class)));
  }

  @Transactional
  public Configuracion configurar(String actor, boolean habilitado) {
    int modificados=db.update("""
        UPDATE doc_siagie_config SET habilitado=?,actualizado_por=?,actualizado_en=now()
        WHERE id AND habilitado<>?
        """,habilitado,actor,habilitado);
    if (modificados!=0) db.update("INSERT INTO doc_siagie_config_eventos(id,habilitado,actor_sub) VALUES(?,?,?)",
        UUID.randomUUID(),habilitado,actor);
    return configuracion();
  }

  public List<Incorporada> resultados(String actor,UUID id) {
    comprobarLote(actor,id,false);
    return db.query("""
        SELECT i.posicion,oe.estado,ot.estado,
          i.estudiante_id,m.id,m.estado,s.nivel,s.grado,s.nombre,
          t.id,t.persona_id,t.nombres||' '||t.apellidos,a.tutor_id IS NOT NULL
        FROM doc_siagie_incorporaciones i
        JOIN doc_siagie_estudiantes h ON h.persona_id=i.estudiante_id
        JOIN mat_matriculas m ON m.id=i.matricula_id
        JOIN ofe_secciones s ON s.id=m.seccion_id
        LEFT JOIN doc_siagie_tutores t ON t.id=i.tutor_id
        LEFT JOIN doc_siagie_tutorias a ON a.seccion_id=s.id AND a.tutor_id=t.id
        LEFT JOIN doc_siagie_cuentas ce ON ce.persona_id=i.estudiante_id AND ce.tipo='ESTUDIANTE'
        LEFT JOIN erp_solicitudes_externas oe ON oe.id=ce.id
        LEFT JOIN doc_siagie_cuentas ct ON ct.persona_id=coalesce(t.persona_id,t.id) AND ct.tipo='DOCENTE'
        LEFT JOIN erp_solicitudes_externas ot ON ot.id=ct.id
        WHERE i.lote_id=? ORDER BY i.posicion
        """,(r,n)->{
          UUID tutorId=r.getObject(10,UUID.class);
          var tutor=tutorId==null?null:new TutorVinculado(tutorId,r.getObject(11,UUID.class),r.getString(12),r.getBoolean(13));
          var vinculos=new Vinculos(r.getObject(4,UUID.class),r.getObject(5,UUID.class),r.getString(6),
              r.getString(7),r.getInt(8),r.getString(9),tutor);
          return new Incorporada(r.getInt(1),"INCORPORADO",null,r.getString(2),r.getString(3),vinculos);
        },id);
  }

  public List<Resultado> confirmar(String actor,UUID id,Integer posicion,boolean aceptarTutor) {
    return confirmar(actor,id,posicion,aceptarTutor,false);
  }

  public List<Resultado> confirmar(String actor,UUID id,Integer posicion,boolean aceptarTutor,boolean codigoComoCe) {
    if (codigoComoCe && posicion==null) throw conflicto("La declaración de carné requiere confirmar un solo original");
    comprobarLote(actor,id,true);
    if (!configuracion().habilitado()) throw conflicto("La incorporación excepcional 2026 está deshabilitada");
    List<Integer> posiciones = posicion==null ? db.queryForList("""
        SELECT posicion::int FROM doc_archivos_siagie WHERE lote_id=? AND estado IN ('DIAGNOSTICADO','REVISION')
          AND diagnostico #>> '{pdf,datos,anio}'='2026'
        ORDER BY posicion
        """,Integer.class,id) : List.of(posicion);
    List<Resultado> salida=new ArrayList<>();
    for (int numero : posiciones) {
      try {
        tx.executeWithoutResult(s -> {
          if (codigoComoCe) bloquearProcesamiento(id,numero);
          incorporar(actor,id,numero,posicion!=null && aceptarTutor,null,codigoComoCe);
          if (codigoComoCe) {
            completarHuellaDeLibreta(id,numero);
            reanudarLibreta(id,numero);
          }
        });
        salida.add(new Resultado(numero,"INCORPORADO",null,null,null));
      } catch (ResponseStatusException e) {
        salida.add(new Resultado(numero,"REVISION",e.getReason(),null,null));
      } catch (DataIntegrityViolationException e) {
        salida.add(new Resultado(numero,"REVISION","Los datos institucionales cambiaron o entraron en conflicto",null,null));
      }
    }
    return salida;
  }

  private void bloquearProcesamiento(UUID lote,int posicion) {
    db.update("""
        INSERT INTO doc_siagie_proceso(lote_id,posicion)
        SELECT a.lote_id,a.posicion FROM doc_archivos_siagie a JOIN doc_lotes_siagie l ON l.id=a.lote_id
        WHERE a.lote_id=? AND a.posicion=? AND l.modo_publicacion IS NOT NULL
          AND a.estado IN ('DIAGNOSTICADO','REVISION')
        ON CONFLICT DO NOTHING
        """,lote,posicion);
    // Respeta el orden de bloqueo del procesador de libretas antes del alta histórica.
    db.query("SELECT posicion FROM doc_siagie_proceso WHERE lote_id=? AND posicion=? FOR UPDATE",r -> {},lote,posicion);
  }

  private void completarHuellaDeLibreta(UUID lote,int posicion) {
    var huellas=db.query("""
        SELECT h.codigo_modular,h.codigo_siagie FROM doc_siagie_documentos_declarados d
        JOIN doc_siagie_estudiantes h ON h.persona_id=d.persona_id
        JOIN doc_archivos_siagie a ON (a.lote_id,a.posicion)=(d.lote_id,d.posicion)
        WHERE d.lote_id=? AND d.posicion=? AND a.huella_documental IS NULL
          AND a.diagnostico #>> '{pdf,datos,anio}'='2026'
          AND a.diagnostico #>> '{pdf,datos,codigoSiagie}'=h.codigo_siagie
        """,(r,n)->LotesSiagie.huellaDocumental(ANIO,r.getString(1),null,r.getString(2)),lote,posicion);
    if (!huellas.isEmpty()) db.update("""
        UPDATE doc_archivos_siagie SET huella_documental=?
        WHERE lote_id=? AND posicion=? AND huella_documental IS NULL
        """,huellas.getFirst(),lote,posicion);
  }

  private void reanudarLibreta(UUID lote,int posicion) {
    db.update("""
        UPDATE doc_siagie_proceso p SET estado='EN_COLA',motivo=NULL,siguiente_en=now(),intentos=0
        WHERE p.lote_id=? AND p.posicion=? AND p.estado IN ('TUTOR','FIRMAS','CUENTAS','GEOMETRIA','REVISION','ERROR')
          AND NOT EXISTS (SELECT 1 FROM doc_siagie_ediciones e WHERE (e.lote_id,e.posicion)=(p.lote_id,p.posicion))
        """,lote,posicion);
  }

  void incorporar(String actor,UUID id,int posicion,boolean aceptarTutor) {
    incorporar(actor,id,posicion,aceptarTutor,null);
  }

  void incorporar(String actor,UUID id,int posicion,boolean aceptarTutor,UUID tutorConfirmado) {
    incorporar(actor,id,posicion,aceptarTutor,tutorConfirmado,false);
  }

  private void incorporar(String actor,UUID id,int posicion,boolean aceptarTutor,UUID tutorConfirmado,boolean codigoComoCe) {
    if (!Boolean.TRUE.equals(db.queryForObject(
        "SELECT habilitado FROM doc_siagie_config WHERE id FOR SHARE",Boolean.class)))
      throw conflicto("La incorporación excepcional 2026 está deshabilitada");
    // Serializa el flujo excepcional. Las claves únicas protegen los vínculos persistentes.
    db.query("SELECT pg_advisory_xact_lock(2026,31415)",r -> {});
    if (existe("SELECT EXISTS(SELECT 1 FROM doc_siagie_incorporaciones WHERE lote_id=? AND posicion=?)",id,posicion)) {
      if (codigoComoCe && !existe("SELECT EXISTS(SELECT 1 FROM doc_siagie_documentos_declarados WHERE lote_id=? AND posicion=?)",id,posicion))
        throw conflicto("La libreta ya tiene una incorporación. Verifica su documento antes de regularizarlo");
      return;
    }
    var filas=db.query("""
        SELECT diagnostico::text FROM doc_archivos_siagie
        WHERE lote_id=? AND posicion=? AND estado IN ('DIAGNOSTICADO','REVISION') FOR UPDATE
        """,(r,n)->r.getString(1),id,posicion);
    if (filas.isEmpty() || filas.getFirst()==null) throw conflicto("No hay diagnóstico elegible");
    JsonNode datos=json.readTree(filas.getFirst()).path("pdf").path("datos");
    if (datos.path("anio").asInt(-1)!=ANIO) throw conflicto("Solo se puede incorporar SIAGIE 2026");
    String dni=identificador(datos,"dni","[0-9]{8}");
    String codigo=identificador(datos,"codigoSiagie","[0-9]{1,24}");
    if (dni==null && codigo==null) throw conflicto("Confirma un DNI o código de estudiante del original");
    if (codigoComoCe && dni!=null) throw conflicto("El original ya identifica al estudiante con DNI");
    String modular=campo(datos,"codigoModular","[0-9]{6,12}(-[0-9]+)?");
    String nivel=campo(datos,"nivel","PRIMARIA|SECUNDARIA");
    String seccionNombre=campo(datos,"seccion","[A-Za-z0-9]{1,6}").toUpperCase(Locale.ROOT);
    int grado=datos.path("grado").asInt(-1);
    if (grado<1 || grado>("PRIMARIA".equals(nivel)?6:5)) throw conflicto("Grado inválido para el nivel");
    Nombre estudiante=nombre(datos.path("estudiante").asText(""));
    String nombreEnLibreta=datos.path("tutor").asText("").strip();
    Nombre tutorNombre=nombreEnLibreta.isEmpty()?null:nombre(nombreEnLibreta);

    if (codigoComoCe && !existe("""
        SELECT EXISTS(SELECT 1 FROM ofe_secciones WHERE anio=2026 AND nivel=? AND grado=? AND nombre=?)
        """,nivel,grado,seccionNombre)) throw conflicto("Confirma el ámbito académico existente antes de declarar el documento");
    UUID persona=estudiante(id,posicion,estudiante,dni,codigo,modular,codigoComoCe,actor);
    UUID seccion=seccion(actor,nivel,grado,seccionNombre);
    UUID matricula=matricula(actor,persona,seccion);
    Tutor tutor=tutorNombre==null?null:tutor(actor,seccion,tutorNombre,aceptarTutor,tutorConfirmado,!codigoComoCe);
    db.update("""
        INSERT INTO doc_siagie_incorporaciones(lote_id,posicion,estudiante_id,matricula_id,tutor_id,actor_sub)
        VALUES(?,?,?,?,?,?)
        """,id,posicion,persona,matricula,tutor==null?null:tutor.id(),actor);
    encolar(persona,"ESTUDIANTE",dni==null?codigo:dni);
    if (tutor==null || codigoComoCe) return;
    String usuarioTutor=usuarioTutor(tutor.nombre());
    if (usuarioTutor.length()<2 || usuarioTutor.length()>120)
      throw conflicto("No se puede formar un identificador inicial de tutor");
    encolar(tutor.personaId()==null?tutor.id():tutor.personaId(),"DOCENTE",usuarioTutor);
  }

  private UUID estudiante(UUID lote,int posicion,Nombre nombre,String dni,String codigo,String modular,boolean codigoComoCe,String actor) {
    String tipo=dni!=null?"DNI":codigoComoCe?"CE":null;
    String documento=dni!=null?dni:codigo;
    List<Persona> porDocumento=tipo==null?List.of():db.query("""
        SELECT p.id,p.nombres,p.apellidos,bool_or(d.periodo @> now()),p.fecha_nacimiento IS NOT NULL
        FROM per_documentos d JOIN per_personas p ON p.id=d.persona_id
        WHERE d.tipo_codigo=? AND d.pais_emisor='PE' AND d.numero_normalizado=? GROUP BY p.id
        """,(r,n)->new Persona(r.getObject(1,UUID.class),new Nombre(r.getString(2),r.getString(3)),
        r.getBoolean(4),r.getBoolean(5)),tipo,documento);
    var porCodigo=codigo==null?List.<Persona>of():db.query("""
        SELECT p.id,p.nombres,p.apellidos,p.fecha_nacimiento IS NOT NULL
        FROM doc_siagie_estudiantes h JOIN per_personas p ON p.id=h.persona_id WHERE h.codigo_siagie=?
        """,(r,n)->new Persona(r.getObject(1,UUID.class),new Nombre(r.getString(2),r.getString(3)),true,r.getBoolean(4)),codigo);
    if (porDocumento.size()>1 || porDocumento.stream().anyMatch(p->!p.documentoVigente())
        || (!porDocumento.isEmpty() && !porCodigo.isEmpty() && !porDocumento.getFirst().id().equals(porCodigo.getFirst().id())))
      throw conflicto("El documento y el código no identifican a un único titular vigente");
    var candidato=!porDocumento.isEmpty()?porDocumento.getFirst():porCodigo.isEmpty()?null:porCodigo.getFirst();
    if (candidato!=null && !candidato.nombre().clave().equals(nombre.clave()))
      throw conflicto("El identificador corresponde a un nombre institucional diferente");
    if (candidato!=null && dni!=null && porDocumento.isEmpty())
      throw conflicto("El código ya está vinculado. Verifica el DNI antes de regularizar");

    UUID persona;
    boolean faltaNacimiento;
    if (candidato==null) {
      if (dni==null && (existe("SELECT EXISTS(SELECT 1 FROM per_documentos WHERE numero_normalizado=?)",codigo)
          || db.query("SELECT nombres,apellidos FROM per_personas",(r,n)->new Nombre(r.getString(1),r.getString(2)))
              .stream().anyMatch(p->p.clave().equals(nombre.clave()))))
        throw conflicto("Existe un documento o una ficha de igual nombre. Verifica el titular antes de incorporar");
      persona=UUID.randomUUID();
      faltaNacimiento=true;
      db.update("INSERT INTO per_personas(id,nombres,apellidos) VALUES(?,?,?)",persona,nombre.nombres(),nombre.apellidos());
      if (tipo!=null) agregarDocumento(persona,tipo,documento);
      else db.update("""
          INSERT INTO per_identificaciones_provisionales(id,persona_id,motivo,sustento_tipo,sustento_referencia)
          VALUES(?,?,'Identificación civil pendiente','LIBRETA_SIAGIE_2026',?)
          """,UUID.randomUUID(),persona,lote+":"+posicion);
    } else {
      persona=candidato.id();
      faltaNacimiento=!candidato.nacimiento();
      if (codigoComoCe && porDocumento.isEmpty()) {
        if (existe("SELECT EXISTS(SELECT 1 FROM per_documentos WHERE persona_id=? AND periodo @> now())",persona))
          throw conflicto("La ficha ya tiene otro documento vigente");
        db.update("""
            UPDATE per_identificaciones_provisionales SET regularizada_en=now()
            WHERE persona_id=? AND regularizada_en IS NULL AND sustento_tipo='LIBRETA_SIAGIE_2026'
            """,persona);
        agregarDocumento(persona,tipo,documento);
      }
    }
    MatriculaAnualLock.adquirir(db,persona,ANIO);
    db.update("""
        INSERT INTO per_condiciones(id,persona_id,tipo)
        SELECT ?,?,'ESTUDIANTE' WHERE NOT EXISTS (
          SELECT 1 FROM per_condiciones WHERE persona_id=? AND tipo='ESTUDIANTE')
        """,UUID.randomUUID(),persona,persona);
    int registro=db.update("""
        INSERT INTO doc_siagie_estudiantes(persona_id,codigo_siagie,codigo_modular,origen,fecha_nacimiento_pendiente)
        VALUES(?,?,?,?,?)
        ON CONFLICT(persona_id) DO UPDATE SET codigo_siagie=coalesce(doc_siagie_estudiantes.codigo_siagie,excluded.codigo_siagie)
        WHERE doc_siagie_estudiantes.codigo_modular=excluded.codigo_modular AND
          (excluded.codigo_siagie IS NULL OR doc_siagie_estudiantes.codigo_siagie IS NULL OR
           doc_siagie_estudiantes.codigo_siagie=excluded.codigo_siagie)
        """,persona,codigo,modular,lote,faltaNacimiento);
    if (registro==0) throw conflicto("El código SIAGIE no coincide con la identidad ya registrada");
    if (codigoComoCe) db.update("""
        INSERT INTO doc_siagie_documentos_declarados(lote_id,posicion,persona_id,actor_sub)
        VALUES(?,?,?,?) ON CONFLICT DO NOTHING
        """,lote,posicion,persona,actor);
    return persona;
  }

  private void agregarDocumento(UUID persona,String tipo,String numero) {
    db.update("""
        INSERT INTO per_documentos(id,persona_id,tipo_codigo,pais_emisor,numero,numero_normalizado,principal)
        VALUES(?,?,?,'PE',?,?,true)
        """,UUID.randomUUID(),persona,tipo,numero,numero);
  }

  private UUID seccion(String actor,String nivel,int grado,String nombre) {
    db.update("INSERT INTO ofe_anios(anio,actor_sub) VALUES(?,?) ON CONFLICT DO NOTHING",ANIO,actor);
    db.update("""
        INSERT INTO ofe_secciones(id,anio,nivel,grado,nombre,solo_historica) VALUES(?,?,?,?,?,true)
        ON CONFLICT(anio,nivel,grado,nombre) DO NOTHING
        """,UUID.randomUUID(),ANIO,nivel,grado,nombre);
    return db.queryForObject("SELECT id FROM ofe_secciones WHERE anio=? AND nivel=? AND grado=? AND nombre=?",
        UUID.class,ANIO,nivel,grado,nombre);
  }

  private UUID matricula(String actor,UUID persona,UUID seccion) {
    var candidatas=db.query("""
        SELECT id,seccion_id,estado FROM mat_matriculas WHERE anio=? AND persona_id=?
        """,(r,n)->new Matricula(r.getObject(1,UUID.class),r.getObject(2,UUID.class),r.getString(3)),ANIO,persona);
    if (!candidatas.isEmpty()) {
      var m=candidatas.getFirst();
      if (candidatas.size()>1 || !seccion.equals(m.seccion())
          || !List.of("FINALIZADA","VIGENTE").contains(m.estado()))
        throw conflicto("Existe una matrícula 2026 que requiere revisión de sección o estado");
      return m.id();
    }
    UUID matricula=UUID.randomUUID();
    db.update("""
        INSERT INTO mat_matriculas(id,persona_id,anio,seccion_id,estado,confirmado_en,creado_por,origen_siagie_2026)
        VALUES(?,?,?,?,'FINALIZADA',now(),?,true)
        """,matricula,persona,ANIO,seccion,actor);
    db.update("INSERT INTO mat_eventos(id,matricula_id,accion,actor_sub) VALUES(?,?,'INCORPORACION_SIAGIE_2026',?)",
        UUID.randomUUID(),matricula,actor);
    return matricula;
  }

  private Tutor tutor(String actor,UUID seccion,Nombre nombre,boolean aceptarTutor,UUID tutorConfirmado,boolean permiteAlta) {
    var yaAsignado=db.query("""
        SELECT t.id,t.persona_id,t.nombres,t.apellidos FROM doc_siagie_tutorias a
        JOIN doc_siagie_tutores t ON t.id=a.tutor_id WHERE a.seccion_id=?
        """,(r,n)->new Tutor(r.getObject(1,UUID.class),r.getObject(2,UUID.class),
        new Nombre(r.getString(3),r.getString(4))),seccion);
    if (!yaAsignado.isEmpty()) {
      var actual=yaAsignado.getFirst();
      if (!actual.nombre().clave().equals(nombre.clave()) || tutorConfirmado!=null && !tutorConfirmado.equals(actual.id()))
        throw conflicto("La sección ya tiene un tutor SIAGIE distinto");
      return actual;
    }
    if (!permiteAlta) throw conflicto("La declaración individual requiere un tutor ya vinculado al ámbito");
    if (tutorConfirmado!=null) {
      var vinculados=db.query("""
          SELECT id,persona_id,nombres,apellidos FROM doc_siagie_tutores WHERE id=? AND clave_nombre=?
          """,(r,n)->new Tutor(r.getObject(1,UUID.class),r.getObject(2,UUID.class),
          new Nombre(r.getString(3),r.getString(4))),tutorConfirmado,nombre.clave());
      if (vinculados.isEmpty()) throw conflicto("El tutor confirmado no coincide con el original");
      db.update("INSERT INTO doc_siagie_tutorias(seccion_id,tutor_id,actor_sub) VALUES(?,?,?)",seccion,tutorConfirmado,actor);
      return vinculados.getFirst();
    }
    var provisionales=db.query("SELECT id,persona_id,nombres,apellidos FROM doc_siagie_tutores WHERE clave_nombre=?",
        (r,n)->new Tutor(r.getObject(1,UUID.class),r.getObject(2,UUID.class),
        new Nombre(r.getString(3),r.getString(4))),nombre.clave());
    var ordinarios=db.query("""
        SELECT DISTINCT p.id,p.nombres,p.apellidos FROM per_personas p
        JOIN per_condiciones c ON c.persona_id=p.id AND c.tipo='DOCENTE'
        """,(r,n)->new Tutor(null,r.getObject(1,UUID.class),new Nombre(r.getString(2),r.getString(3))))
        .stream().filter(t -> t.nombre().clave().equals(nombre.clave()))
        .filter(t -> provisionales.stream().noneMatch(p -> t.personaId().equals(p.personaId()))).toList();
    int coincidencias=provisionales.size()+ordinarios.size();
    if (coincidencias>1) throw conflicto("Hay homónimos en el padrón de tutores o docentes");
    if (coincidencias==1 && !aceptarTutor)
      throw conflicto("Verifica el tutor de igual nombre y confirma la coincidencia individualmente");
    Tutor vinculado;
    if (!provisionales.isEmpty()) vinculado=provisionales.getFirst();
    else {
      UUID personaId=ordinarios.isEmpty()?null:ordinarios.getFirst().personaId();
      vinculado=new Tutor(UUID.randomUUID(),personaId,nombre);
      db.update("""
          INSERT INTO doc_siagie_tutores(id,persona_id,nombres,apellidos,clave_nombre,datos_pendientes)
          VALUES(?,?,?,?,?,?)
          """,vinculado.id(),personaId,nombre.nombres(),nombre.apellidos(),nombre.clave(),personaId==null);
    }
    db.update("INSERT INTO doc_siagie_tutorias(seccion_id,tutor_id,actor_sub) VALUES(?,?,?)",
        seccion,vinculado.id(),actor);
    return vinculado;
  }

  private void encolar(UUID persona,String tipo,String usuario) {
    UUID id=UUID.randomUUID();
    if (db.update("""
        INSERT INTO doc_siagie_cuentas(id,persona_id,tipo,usuario) VALUES(?,?,?,?)
        ON CONFLICT(persona_id,tipo) DO NOTHING
        """,id,persona,tipo,usuario)==0) {
      if ("ESTUDIANTE".equals(tipo) && !existe("""
          SELECT EXISTS(SELECT 1 FROM doc_siagie_cuentas WHERE persona_id=? AND tipo=? AND usuario=?)
          """,persona,tipo,usuario)) throw conflicto("La ficha está vinculada a otro usuario estudiantil");
      return;
    }
    db.update("""
        INSERT INTO erp_solicitudes_externas(id,clave_idempotencia,sistema,entidad_tipo,entidad_id,accion,motivo)
        VALUES(?,?,'IDENTIDAD','SIAGIE_CUENTA',?,?,'Cuenta solicitada por incorporación SIAGIE')
        """,id,"siagie:2026:"+tipo+":"+persona,persona,tipo);
  }

  private void comprobarLote(String actor,UUID id,boolean terminado) {
    var filas=db.queryForList("SELECT estado FROM doc_lotes_siagie WHERE id=? AND actor_sub=?",String.class,id,actor);
    if (filas.isEmpty()) throw new ResponseStatusException(HttpStatus.NOT_FOUND,"Lote no encontrado");
    if (terminado && !"TERMINADO".equals(filas.getFirst())) throw conflicto("Espera a que termine el diagnóstico");
  }

  private boolean existe(String sql,Object... args) { return Boolean.TRUE.equals(db.queryForObject(sql,Boolean.class,args)); }

  private static String identificador(JsonNode datos,String campo,String patron) {
    var nodo=datos.path(campo);
    if (!nodo.isString()) return null;
    String valor=nodo.asText("");
    return valor.matches(patron)?valor:null;
  }

  private static String campo(JsonNode d,String campo,String patron) {
    String valor=d.path(campo).asText("").trim();
    if (!valor.matches(patron)) throw conflicto("Datos requeridos sin confirmar: "+campo);
    return valor;
  }

  private static Nombre nombre(String texto) {
    var partes=texto.split(",",-1);
    if (partes.length!=2) throw conflicto("Se necesitan apellidos y nombres diferenciados en el original");
    String apellidos=partes[0].strip(), nombres=partes[1].strip();
    String patron="[\\p{L}\\p{M} .’'\\-]{1,200}";
    if (!apellidos.matches(patron) || !nombres.matches(patron))
      throw conflicto("El nombre del original requiere revisión");
    return new Nombre(nombres,apellidos);
  }

  private static String usuarioTutor(Nombre nombre) {
    String primero=nombre.nombres().split("\\s+")[0]+nombre.apellidos().split("\\s+")[0];
    return DiagnosticoPdf.normalizar(primero).replaceAll("[^a-z]","");
  }

  private static ResponseStatusException conflicto(String mensaje) {
    return new ResponseStatusException(HttpStatus.CONFLICT,mensaje);
  }
}
