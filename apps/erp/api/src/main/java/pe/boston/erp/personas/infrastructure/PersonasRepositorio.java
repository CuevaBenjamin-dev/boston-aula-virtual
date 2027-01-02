package pe.boston.erp.personas.infrastructure;

import java.sql.ResultSet;
import java.sql.SQLException;
import java.time.Instant;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.List;
import java.util.UUID;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.jdbc.core.RowMapper;
import org.springframework.stereotype.Repository;
import pe.boston.erp.personas.api.PersonaDto;
import pe.boston.erp.personas.api.PersonaDto.*;
import pe.boston.erp.personas.domain.ReglasPersonas;
import pe.boston.erp.plataforma.BusquedaTexto;

@Repository
public class PersonasRepositorio {
  private final JdbcTemplate jdbc;
  public PersonasRepositorio(JdbcTemplate jdbc) { this.jdbc = jdbc; }

  public Instant momento() { return jdbc.queryForObject("SELECT now()", java.sql.Timestamp.class).toInstant(); }

  private static Instant instante(ResultSet rs, String campo) throws SQLException {
    var valor = rs.getTimestamp(campo);
    return valor == null ? null : valor.toInstant();
  }

  private static final RowMapper<Resumen> RESUMEN = (rs, n) -> new Resumen(
    rs.getObject("id", UUID.class), rs.getString("nombres"), rs.getString("apellidos"),
    rs.getString("documento"), rs.getString("condiciones") == null ? List.of()
      : List.of(rs.getString("condiciones").split(",")), rs.getBoolean("tutor_provisional"));

  public boolean existe(UUID id) {
    return Boolean.TRUE.equals(jdbc.queryForObject("SELECT EXISTS(SELECT 1 FROM per_personas WHERE id=?)", Boolean.class, id));
  }

  public void bloquear(UUID id) { jdbc.queryForObject("SELECT id FROM per_personas WHERE id=? FOR UPDATE", UUID.class, id); }

  public boolean soloCondicionesLaborales(UUID id) {
    return Boolean.TRUE.equals(jdbc.queryForObject("""
      SELECT NOT EXISTS (SELECT 1 FROM per_condiciones WHERE persona_id=? AND NOT origen_laboral)
      """,Boolean.class,id));
  }

  public boolean eliminacionRegistrada(UUID id) {
    return Boolean.TRUE.equals(jdbc.queryForObject("SELECT EXISTS (SELECT FROM per_eliminaciones WHERE persona_id=?)",Boolean.class,id));
  }

  public List<String> dependenciasDeEliminacion(UUID id) { return dependenciasDeEliminacion(id,false); }

  public List<String> dependenciasDeEliminacion(UUID id,boolean retiroCoordinado) {
    jdbc.query("""
      SELECT id FROM erp_solicitudes_externas
      WHERE entidad_tipo IN ('PERSONA','PERFIL','SIAGIE_CUENTA') AND entidad_id=? FOR UPDATE
      """,r -> {},id);
    return jdbc.queryForList("""
      WITH ficha AS (SELECT CAST(? AS uuid) id, CAST(? AS boolean) retiro)
      SELECT dependencia FROM ficha CROSS JOIN LATERAL (
        SELECT 'parentescos vigentes o pendientes de cierre' AS dependencia WHERE EXISTS (
          SELECT 1 FROM per_parentescos WHERE (estudiante_id=ficha.id OR familiar_id=ficha.id)
            AND (vigente_hasta IS NULL OR vigente_hasta>now()))
        UNION ALL SELECT 'apoderamientos vigentes o pendientes de cierre' WHERE EXISTS (
          SELECT 1 FROM per_apoderamientos WHERE (estudiante_id=ficha.id OR apoderado_id=ficha.id)
            AND (vigente_hasta IS NULL OR vigente_hasta>now()))
        UNION ALL SELECT 'asignaciones docentes' WHERE EXISTS (SELECT 1 FROM asi_asignaciones WHERE docente_id=ficha.id)
        UNION ALL SELECT 'matrículas o borradores' WHERE EXISTS (SELECT 1 FROM mat_matriculas WHERE persona_id=ficha.id
          OR borrador->>'personaId'=ficha.id::text OR borrador->'apoderado'->>'personaId'=ficha.id::text)
        UNION ALL SELECT 'certificados de trabajo publicados' WHERE EXISTS (
          SELECT 1 FROM doc_certificado_trabajo WHERE persona_id=ficha.id AND publicado_en IS NOT NULL)
        UNION ALL SELECT 'certificados de trabajo emitidos. Revisa y descarta el certificado incorrecto en Documentos' WHERE EXISTS (
          SELECT 1 FROM doc_certificado_trabajo WHERE persona_id=ficha.id AND publicado_en IS NULL)
        UNION ALL SELECT 'documentos SIAGIE, certificados de talleres o firmas institucionales' WHERE
          EXISTS (SELECT 1 FROM doc_siagie_estudiantes WHERE persona_id=ficha.id)
          OR EXISTS (SELECT 1 FROM doc_siagie_tutores WHERE persona_id=ficha.id)
          OR EXISTS (SELECT 1 FROM doc_siagie_incorporaciones WHERE estudiante_id=ficha.id)
          OR EXISTS (SELECT 1 FROM doc_siagie_documentos_declarados WHERE persona_id=ficha.id)
          OR EXISTS (SELECT 1 FROM doc_certificados_taller WHERE estudiante_id=ficha.id)
          OR EXISTS (SELECT 1 FROM doc_firmantes WHERE persona_id=ficha.id)
        UNION ALL SELECT 'registros de asistencia' WHERE
          EXISTS (SELECT 1 FROM mat_tramos_asistencia WHERE persona_id=ficha.id)
          OR EXISTS (SELECT 1 FROM ast_borradores WHERE persona_id=ficha.id)
          OR EXISTS (SELECT 1 FROM ast_registros WHERE persona_id=ficha.id)
          OR EXISTS (SELECT 1 FROM ast_justificaciones WHERE estudiante_id=ficha.id)
          OR EXISTS (SELECT 1 FROM ast_salidas WHERE persona_id=ficha.id)
        UNION ALL SELECT 'integraciones institucionales procesadas o en curso' WHERE EXISTS (
          SELECT 1 FROM erp_solicitudes_externas WHERE entidad_tipo IN ('PERSONA','PERFIL','SIAGIE_CUENTA')
            AND entidad_id=ficha.id AND (estado='PROCESANDO' OR (NOT ficha.retiro AND estado<>'PENDIENTE_NO_CONECTADO')))
      ) AS dependencias
      """,String.class,id,retiroCoordinado);
  }

  public void eliminarRegistroIncorrecto(UUID id, String actor) {
    jdbc.update("""
      INSERT INTO per_eliminaciones(persona_id,actor_sub,retirar_identidad,historial)
      SELECT ?,?,true,jsonb_build_object(
        'parentescos',coalesce((SELECT jsonb_agg(to_jsonb(v)) FROM per_parentescos v
          WHERE (estudiante_id=? OR familiar_id=?) AND vigente_hasta<=now()),'[]'::jsonb),
        'apoderamientos',coalesce((SELECT jsonb_agg(to_jsonb(v)) FROM per_apoderamientos v
          WHERE (estudiante_id=? OR apoderado_id=?) AND vigente_hasta<=now()),'[]'::jsonb),
        'condiciones',coalesce((SELECT jsonb_agg(to_jsonb(c)) FROM per_condiciones c WHERE persona_id=?),'[]'::jsonb),
        'eventos',coalesce((SELECT jsonb_agg(to_jsonb(e)) FROM per_eventos e WHERE persona_id=?),'[]'::jsonb))
      """,id,actor,id,id,id,id,id,id);
    jdbc.update("DELETE FROM per_parentescos WHERE (estudiante_id=? OR familiar_id=?) AND vigente_hasta<=now()",id,id);
    jdbc.update("DELETE FROM per_apoderamientos WHERE (estudiante_id=? OR apoderado_id=?) AND vigente_hasta<=now()",id,id);
    jdbc.update("""
      DELETE FROM erp_solicitudes_externas WHERE entidad_tipo IN ('PERSONA','PERFIL','SIAGIE_CUENTA') AND entidad_id=?
        AND estado IN ('PENDIENTE_NO_CONECTADO','ERROR')
      """,id);
    jdbc.update("DELETE FROM per_eventos WHERE persona_id=?", id);
    jdbc.update("DELETE FROM per_documentos WHERE persona_id=?", id);
    jdbc.update("DELETE FROM per_identificaciones_provisionales WHERE persona_id=?", id);
    jdbc.update("DELETE FROM per_condiciones WHERE persona_id=?", id);
    jdbc.update("DELETE FROM per_personas WHERE id=?", id);
  }

  public boolean documentoExiste(String tipo, String pais, String numero) {
    return Boolean.TRUE.equals(jdbc.queryForObject(
      "SELECT EXISTS(SELECT 1 FROM per_documentos WHERE tipo_codigo=? AND pais_emisor=? AND numero_normalizado=? AND vigente_hasta IS NULL)",
      Boolean.class, tipo, pais, numero));
  }

  public UUID personaPorDocumento(String tipo,String pais,String numero) {
    var filas=jdbc.query("SELECT persona_id FROM per_documentos WHERE tipo_codigo=? AND pais_emisor=? AND numero_normalizado=? AND vigente_hasta IS NULL LIMIT 1",
      (rs,n)->rs.getObject(1,UUID.class),tipo,pais,numero);
    return filas.isEmpty()?null:filas.getFirst();
  }

  public List<UUID> apoderadosVigentes(UUID estudiante) {
    return jdbc.query("SELECT apoderado_id FROM per_apoderamientos WHERE estudiante_id=? AND periodo @> now() ORDER BY vigente_desde DESC",
      (rs,n)->rs.getObject(1,UUID.class),estudiante);
  }

  public boolean identificacionValida(UUID persona) {
    return Boolean.TRUE.equals(jdbc.queryForObject("""
      SELECT EXISTS(SELECT 1 FROM per_documentos WHERE persona_id=? AND periodo @> now())
        OR EXISTS(SELECT 1 FROM per_identificaciones_provisionales i
          JOIN per_condiciones c ON c.persona_id=i.persona_id AND c.tipo='ESTUDIANTE' AND c.periodo @> now()
          WHERE i.persona_id=? AND i.regularizada_en IS NULL)
      """,Boolean.class,persona,persona));
  }

  public boolean tipoDocumentoActivo(String tipo) {
    return Boolean.TRUE.equals(jdbc.queryForObject(
      "SELECT EXISTS(SELECT 1 FROM per_tipos_documento WHERE codigo=? AND activo)", Boolean.class, tipo));
  }

  public TipoDocumento tipoDocumento(String codigo) {
    var filas=jdbc.query("SELECT codigo,nombre,patron,activo FROM per_tipos_documento WHERE codigo=?",
      (rs,n)->new TipoDocumento(rs.getString(1),rs.getString(2),rs.getString(3),rs.getBoolean(4)),codigo);
    return filas.isEmpty()?null:filas.getFirst();
  }

  public List<TipoDocumento> tiposDocumento() {
    return jdbc.query("SELECT codigo,nombre,patron,activo FROM per_tipos_documento ORDER BY codigo",
      (rs,n) -> new TipoDocumento(rs.getString(1),rs.getString(2),rs.getString(3),rs.getBoolean(4)));
  }

  public void crearTipo(TipoDocumento t) {
    jdbc.update("INSERT INTO per_tipos_documento(codigo,nombre,patron,activo) VALUES(?,?,?,?)",
      t.codigo(),t.nombre(),t.patron(),t.activo());
  }

  public Pagina buscar(String texto, String condicion, Boolean vigente, int pagina, int tamano,
      boolean incluirTutoresProvisionales) {
    String termino = texto == null ? "" : texto.trim();
    String nombres = "position(" + BusquedaTexto.sql("?") + " in "
      + BusquedaTexto.sql("p.nombres||' '||p.apellidos") + ")>0 OR position("
      + BusquedaTexto.sql("?") + " in " + BusquedaTexto.sql("p.apellidos||' '||p.nombres") + ")>0";
    var donde = new StringBuilder(" WHERE 1=1");
    var params = new ArrayList<Object>();
    if (!termino.isEmpty()) {
      donde.append(" AND (" + nombres
        + " OR EXISTS (SELECT 1 FROM per_documentos d WHERE d.persona_id=p.id AND d.vigente_hasta IS NULL AND position("
        + BusquedaTexto.sql("?") + " in " + BusquedaTexto.sql("d.numero_normalizado") + ")>0))");
      params.add(termino); params.add(termino); params.add(termino);
    }
    boolean filtraCondicion = condicion != null && !condicion.isBlank();
    if (filtraCondicion) {
      if ("APODERADO".equals(condicion)) {
        donde.append(" AND EXISTS (SELECT 1 FROM per_apoderamientos a WHERE a.apoderado_id=p.id");
        if (Boolean.TRUE.equals(vigente)) donde.append(" AND a.periodo @> now()");
        if (Boolean.FALSE.equals(vigente)) donde.append(" AND NOT a.periodo @> now()");
        donde.append(")");
      } else {
        donde.append(" AND EXISTS (SELECT 1 FROM per_condiciones c WHERE c.persona_id=p.id AND c.tipo=?");
        params.add(condicion);
        if (Boolean.TRUE.equals(vigente)) donde.append(" AND c.periodo @> now()");
        if (Boolean.FALSE.equals(vigente)) donde.append(" AND NOT c.periodo @> now()");
        donde.append(")");
      }
    } else if (incluirTutoresProvisionales && vigente != null) {
      String periodo = vigente ? "periodo @> now()" : "NOT periodo @> now()";
      donde.append(" AND (EXISTS (SELECT 1 FROM per_condiciones WHERE persona_id=p.id AND " + periodo
        + ") OR EXISTS (SELECT 1 FROM per_apoderamientos WHERE apoderado_id=p.id AND " + periodo + "))");
    }
    String fichas = """
      SELECT p.id,p.nombres,p.apellidos,
        (SELECT d.numero_normalizado FROM per_documentos d
          WHERE d.persona_id=p.id AND d.principal AND d.vigente_hasta IS NULL LIMIT 1) documento,
        (SELECT string_agg(DISTINCT x.tipo, ',') FROM (
          SELECT c.tipo FROM per_condiciones c WHERE c.persona_id=p.id AND c.periodo @> now()
          UNION ALL SELECT 'APODERADO' FROM per_apoderamientos a WHERE a.apoderado_id=p.id AND a.periodo @> now()
        ) x) condiciones, false tutor_provisional
      FROM per_personas p
      """ + donde;
    if (incluirTutoresProvisionales && !Boolean.TRUE.equals(vigente)
        && (!filtraCondicion || "DOCENTE".equals(condicion))) {
      fichas += """
         UNION ALL SELECT p.id,p.nombres,p.apellidos,NULL::text,NULL::text,true
         FROM doc_siagie_tutores p WHERE p.persona_id IS NULL
        """;
      if (!termino.isEmpty()) {
        fichas += " AND (" + nombres + ")";
        params.add(termino); params.add(termino);
      }
    }
    String origen = " FROM (" + fichas + ") p";
    long total = jdbc.queryForObject("SELECT count(*)" + origen, Long.class, params.toArray());
    String select = "SELECT p.*" + origen;
    if (!termino.isEmpty()) {
      select += " ORDER BY CASE WHEN starts_with(" + BusquedaTexto.sql("p.nombres") + ","
        + BusquedaTexto.sql("?") + ") THEN 0 WHEN starts_with(" + BusquedaTexto.sql("p.apellidos")
        + "," + BusquedaTexto.sql("?") + ") THEN 1 ELSE 2 END,";
      params.add(termino); params.add(termino);
    } else select += " ORDER BY ";
    select += "p.apellidos,p.nombres,p.id,p.tutor_provisional";
    select += " LIMIT ? OFFSET ?";
    params.add(tamano); params.add((long) pagina * tamano);
    return new Pagina(jdbc.query(select, RESUMEN, params.toArray()), total, pagina, tamano);
  }

  public Persona ficha(UUID id) {
    var filas = jdbc.query("SELECT * FROM per_personas WHERE id=?", (rs,n) -> new Object[]{
      rs.getString("nombres"),rs.getString("apellidos"),rs.getObject("fecha_nacimiento", LocalDate.class),
      rs.getString("sexo"),rs.getString("nacionalidad"),rs.getString("telefono"),rs.getString("correo"),rs.getString("direccion")}, id);
    if (filas.isEmpty()) return null;
    var p = filas.getFirst();
    var docs = jdbc.query("SELECT * FROM per_documentos WHERE persona_id=? ORDER BY vigente_desde DESC",
      (rs,n) -> new Documento(rs.getObject("id",UUID.class),rs.getString("tipo_codigo"),
        rs.getString("pais_emisor").trim(),rs.getString("numero"),rs.getBoolean("principal"),
        instante(rs,"vigente_desde"),instante(rs,"vigente_hasta")), id);
    var condiciones = jdbc.query("SELECT * FROM per_condiciones WHERE persona_id=? ORDER BY vigente_desde DESC",
      (rs,n) -> new Condicion(rs.getObject("id",UUID.class),rs.getString("tipo"),
        instante(rs,"vigente_desde"),instante(rs,"vigente_hasta"),rs.getString("motivo_desactivacion")), id);
    var provisionales = jdbc.query("SELECT * FROM per_identificaciones_provisionales WHERE persona_id=? ORDER BY registrada_en DESC LIMIT 1",
      (rs,n) -> new Provisional(rs.getString("motivo"),rs.getString("sustento_tipo"),
        rs.getString("sustento_referencia"),instante(rs,"registrada_en"),instante(rs,"regularizada_en")), id);
    var parentescos = jdbc.query("SELECT * FROM per_parentescos WHERE estudiante_id=? OR familiar_id=? ORDER BY vigente_desde DESC",
      (rs,n) -> new Parentesco(rs.getObject("id",UUID.class),rs.getObject("estudiante_id",UUID.class),
        rs.getObject("familiar_id",UUID.class),rs.getString("tipo"),instante(rs,"vigente_desde"),instante(rs,"vigente_hasta")), id,id);
    var apoderamientos = jdbc.query("SELECT * FROM per_apoderamientos WHERE estudiante_id=? OR apoderado_id=? ORDER BY vigente_desde DESC",
      (rs,n) -> new Apoderamiento(rs.getObject("id",UUID.class),rs.getObject("estudiante_id",UUID.class),
        rs.getObject("apoderado_id",UUID.class),rs.getObject("sin_parentesco",Boolean.class),rs.getString("autorizador"),
        rs.getString("medio_verificacion"),instante(rs,"verificado_en"),
        instante(rs,"vigente_desde"),instante(rs,"vigente_hasta")), id,id);
    var relacionados = new java.util.LinkedHashSet<UUID>();
    parentescos.forEach(v -> { relacionados.add(v.estudianteId()); relacionados.add(v.familiarId()); });
    apoderamientos.forEach(v -> { relacionados.add(v.estudianteId()); relacionados.add(v.apoderadoId()); });
    var referencias = new java.util.HashMap<UUID, ReferenciaPersona>();
    if (!relacionados.isEmpty()) {
      String lugares = String.join(",", java.util.Collections.nCopies(relacionados.size(), "?"));
      var filasRelacionadas = jdbc.query("""
        SELECT p.id, p.nombres, p.apellidos, p.sexo, p.telefono, d.tipo_codigo, d.numero
        FROM per_personas p
        LEFT JOIN LATERAL (
          SELECT tipo_codigo, numero FROM per_documentos
          WHERE persona_id=p.id
          ORDER BY (vigente_hasta IS NULL) DESC, principal DESC, vigente_desde DESC LIMIT 1
        ) d ON true
        WHERE p.id IN (
        """ + lugares + ")", (rs,n) -> java.util.Map.entry(rs.getObject("id",UUID.class),
          new ReferenciaPersona(rs.getString("nombres"),rs.getString("apellidos"),
            rs.getString("tipo_codigo"),rs.getString("numero"),rs.getString("sexo"),rs.getString("telefono"))), relacionados.toArray());
      filasRelacionadas.forEach(v -> referencias.put(v.getKey(),v.getValue()));
    }
    return new Persona(id,(String)p[0],(String)p[1],(LocalDate)p[2],(String)p[3],(String)p[4],
      (String)p[5],(String)p[6],(String)p[7],docs,condiciones,
      provisionales.isEmpty()?null:provisionales.getFirst(),parentescos,apoderamientos,referencias);
  }

  public void crearPersona(UUID id, CrearPersona p) {
    jdbc.update("INSERT INTO per_personas(id,nombres,apellidos,fecha_nacimiento,sexo,nacionalidad,telefono,correo,direccion) VALUES(?,?,?,?,?,?,?,?,?)",
      id,p.nombres().trim(),p.apellidos().trim(),p.fechaNacimiento(),ReglasPersonas.opcional(p.sexo()),ReglasPersonas.opcional(p.nacionalidad()),
      ReglasPersonas.opcional(p.telefono()),ReglasPersonas.opcional(p.correo()),ReglasPersonas.opcional(p.direccion()));
  }

  public void editar(UUID id, EditarPersona p) {
    jdbc.update("UPDATE per_personas SET nombres=?,apellidos=?,fecha_nacimiento=?,sexo=?,nacionalidad=?,telefono=?,correo=?,direccion=?,actualizado_en=now() WHERE id=?",
      p.nombres(),p.apellidos(),p.fechaNacimiento(),ReglasPersonas.opcional(p.sexo()),ReglasPersonas.opcional(p.nacionalidad()),
      ReglasPersonas.opcional(p.telefono()),ReglasPersonas.opcional(p.correo()),ReglasPersonas.opcional(p.direccion()),id);
  }

  public void contacto(UUID id, Contacto p) {
    jdbc.update("UPDATE per_personas SET telefono=?,correo=?,actualizado_en=now() WHERE id=?",
      ReglasPersonas.opcional(p.telefono()),ReglasPersonas.opcional(p.correo()),id);
  }

  public void solicitarProvisionDocente(UUID persona) {
    solicitud(persona,"IDENTIDAD","PROVISION_DOCENTE","docente-provision:"+persona);
  }

  public void solicitarCorreccionLogin(UUID persona) {
    solicitud(persona,"IDENTIDAD","CORREGIR_LOGIN","persona-login:"+persona+":"+java.util.UUID.randomUUID());
  }

  public boolean tieneCuentaAcademica(UUID persona) {
    return Boolean.TRUE.equals(jdbc.queryForObject("""
      SELECT EXISTS(SELECT 1 FROM per_condiciones WHERE persona_id=? AND tipo='DOCENTE')
          OR EXISTS(SELECT 1 FROM mat_matriculas WHERE persona_id=? AND estado<>'BORRADOR')
      """, Boolean.class, persona, persona));
  }

  private void solicitud(UUID persona,String sistema,String accion,String clave) {
    jdbc.update("INSERT INTO erp_solicitudes_externas(id,clave_idempotencia,sistema,entidad_tipo,entidad_id,accion,motivo) VALUES(?,?,?,?,?,?,?) ON CONFLICT (clave_idempotencia) DO NOTHING",
      UUID.randomUUID(),clave,sistema,"PERSONA",persona,accion,"Contrato remoto de negocio aún no conectado");
  }

  public void documento(UUID persona, DocumentoEntrada d, String normalizado, Instant desde) {
    jdbc.update("INSERT INTO per_documentos(id,persona_id,tipo_codigo,pais_emisor,numero,numero_normalizado,principal,vigente_desde) VALUES(?,?,?,?,?,?,true,?)",
      UUID.randomUUID(),persona,d.tipo(),d.pais(),normalizado,normalizado,java.sql.Timestamp.from(desde));
  }

  public void cerrarDocumentoPrincipal(UUID persona, Instant hasta) {
    jdbc.update("UPDATE per_documentos SET vigente_hasta=? WHERE persona_id=? AND principal AND vigente_hasta IS NULL",
      java.sql.Timestamp.from(hasta),persona);
  }

  public void provisional(UUID persona, ProvisionalEntrada p) {
    jdbc.update("INSERT INTO per_identificaciones_provisionales(id,persona_id,motivo,sustento_tipo,sustento_referencia) VALUES(?,?,?,?,?)",
      UUID.randomUUID(),persona,p.motivo(),p.sustentoTipo(),p.sustentoReferencia());
  }

  public void regularizar(UUID persona, Instant instante) {
    jdbc.update("UPDATE per_identificaciones_provisionales SET regularizada_en=? WHERE persona_id=? AND regularizada_en IS NULL",
      java.sql.Timestamp.from(instante),persona);
  }

  public void condicion(UUID persona, String tipo, Instant desde) {
    condicion(persona,tipo,desde,false);
  }

  public void condicion(UUID persona,String tipo,Instant desde,boolean laboral) {
    jdbc.update("INSERT INTO per_condiciones(id,persona_id,tipo,vigente_desde,origen_laboral) VALUES(?,?,?,?,?)",
      UUID.randomUUID(),persona,tipo,java.sql.Timestamp.from(desde),laboral);
  }

  public boolean ultimaCondicionDocenteLaboral(UUID persona) {
    return jdbc.queryForList("""
      SELECT origen_laboral FROM per_condiciones WHERE persona_id=? AND tipo='DOCENTE'
      ORDER BY vigente_desde DESC LIMIT 1
      """,Boolean.class,persona).stream().findFirst().orElse(false);
  }

  public boolean condicionActiva(UUID persona, String tipo) {
    return Boolean.TRUE.equals(jdbc.queryForObject(
      "SELECT EXISTS(SELECT 1 FROM per_condiciones WHERE persona_id=? AND tipo=? AND periodo @> now())",
      Boolean.class,persona,tipo));
  }

  public Condicion condicion(UUID persona, UUID id) {
    var filas = jdbc.query("SELECT id,tipo,vigente_desde,vigente_hasta,motivo_desactivacion FROM per_condiciones WHERE id=? AND persona_id=?",
      (rs,n)-> new Condicion(rs.getObject(1,UUID.class),rs.getString(2),instante(rs,"vigente_desde"),
        instante(rs,"vigente_hasta"),rs.getString(5)),id,persona);
    return filas.isEmpty()?null:filas.getFirst();
  }

  public void cerrarCondicion(UUID id, String motivo, Instant hasta) {
    jdbc.update("UPDATE per_condiciones SET vigente_hasta=?,cierre_manual=true,motivo_desactivacion=? WHERE id=? AND vigente_hasta IS NULL",
      java.sql.Timestamp.from(hasta),motivo,id);
  }

  public Parentesco parentesco(UUID estudiante, UUID familiar, String tipo) {
    var filas=jdbc.query("SELECT * FROM per_parentescos WHERE estudiante_id=? AND familiar_id=? AND tipo=? AND vigente_hasta IS NULL",
      (rs,n)->new Parentesco(rs.getObject("id",UUID.class),estudiante,familiar,tipo,
        instante(rs,"vigente_desde"),instante(rs,"vigente_hasta")),estudiante,familiar,tipo);
    return filas.isEmpty()?null:filas.getFirst();
  }

  public void parentesco(UUID id, ParentescoEntrada p, Instant desde) {
    jdbc.update("INSERT INTO per_parentescos(id,estudiante_id,familiar_id,tipo,vigente_desde) VALUES(?,?,?,?,?)",
      id,p.estudianteId(),p.familiarId(),p.tipo(),java.sql.Timestamp.from(desde));
  }

  public void cerrarParentesco(UUID id, Instant hasta) {
    jdbc.update("UPDATE per_parentescos SET vigente_hasta=? WHERE id=? AND vigente_hasta IS NULL",java.sql.Timestamp.from(hasta),id);
  }

  public void crearApoderadoFamiliar(UUID id,String nombre,UUID solicitud) {
    jdbc.update("INSERT INTO per_personas(id,nombres,apellidos,origen_solicitud_familiar) VALUES(?,?,'',?)",
        id,nombre,solicitud);
  }

  public void apoderamientoFamiliar(UUID id,UUID estudiante,UUID adulto,UUID solicitud,String operador,Instant desde) {
    jdbc.update("""
        INSERT INTO per_apoderamientos(id,estudiante_id,apoderado_id,sin_parentesco,origen_solicitud_familiar,
          verificador_sub,vigente_desde) VALUES (?,?,?,NULL,?,?,?)
        """,id,estudiante,adulto,solicitud,operador,java.sql.Timestamp.from(desde));
  }

  public void apoderamiento(UUID id, ApoderamientoEntrada p, String verificador, Instant desde) {
    var a=p.autorizacion();
    jdbc.update("INSERT INTO per_apoderamientos(id,estudiante_id,apoderado_id,sin_parentesco,autorizador,verificador_sub,medio_verificacion,verificado_en,sustento_tipo,sustento_referencia,vigente_desde) VALUES(?,?,?,?,?,?,?,?,?,?,?)",
      id,p.estudianteId(),p.apoderadoId(),p.sinParentesco(),a==null?null:a.autorizador(),
      p.sinParentesco()?verificador:null,a==null?null:a.medio(),
      a==null||a.fecha()==null?null:java.sql.Timestamp.from(a.fecha()),
      p.sinParentesco()?(a.sustentoTipo()==null?"VERBAL":a.sustentoTipo().trim()):null,
      a==null?null:a.sustentoReferencia(),java.sql.Timestamp.from(desde));
  }

  public boolean apoderamientoActivo(UUID estudiante, UUID apoderado) {
    return Boolean.TRUE.equals(jdbc.queryForObject("SELECT EXISTS(SELECT 1 FROM per_apoderamientos WHERE estudiante_id=? AND apoderado_id=? AND vigente_hasta IS NULL)",Boolean.class,estudiante,apoderado));
  }

  public void cerrarApoderamiento(UUID id, UUID persona, String motivo, Instant hasta) {
    jdbc.update("UPDATE per_apoderamientos SET vigente_hasta=?,motivo_desactivacion=? WHERE id=? AND (estudiante_id=? OR apoderado_id=?) AND vigente_hasta IS NULL",
      java.sql.Timestamp.from(hasta),motivo,id,persona,persona);
  }

  public void evento(UUID persona, UUID recurso, String accion, String actor) {
    jdbc.update("INSERT INTO per_eventos(id,persona_id,recurso_id,accion,actor_sub) VALUES(?,?,?,?,?)",
      UUID.randomUUID(),persona,recurso,accion,actor);
  }
}
