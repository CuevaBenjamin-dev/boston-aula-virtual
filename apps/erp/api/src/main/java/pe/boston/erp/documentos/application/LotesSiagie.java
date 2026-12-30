package pe.boston.erp.documentos.application;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.util.HexFormat;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import org.springframework.http.HttpStatus;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Service;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.transaction.support.TransactionTemplate;
import org.springframework.web.server.ResponseStatusException;
import pe.boston.erp.documentos.domain.DiagnosticoPdf;
import pe.boston.erp.documentos.infrastructure.ConciliacionSiagie;
import pe.boston.erp.documentos.infrastructure.OriginalesSiagie;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.ObjectMapper;

@Service
public class LotesSiagie {
  public static final int LIMITE_BYTES = 10_000_000;
  private static final List<String> TERMINALES = List.of("DIAGNOSTICADO", "REVISION", "DUPLICADO", "ERROR");
  private final JdbcTemplate db;
  private final TransactionTemplate tx;
  private final OriginalesSiagie s3;
  private final ConciliacionSiagie conciliacion;
  private final ObjectMapper json;
  private final DiagnosticoPdf pdf = new DiagnosticoPdf();

  public record Archivo(int posicion, String estado, Integer bytes, JsonNode diagnostico) {}
  public record Lote(UUID id, String estado, int cantidad, long terminados, List<Archivo> archivos, String modoPublicacion) {}
  public record Resumen(UUID id, String estado, int cantidad, java.time.OffsetDateTime creadoEn) {}
  private record Turno(UUID id, int posicion, String hash, UUID ejecucion, int intentos) {}

  public LotesSiagie(JdbcTemplate db, PlatformTransactionManager tm, OriginalesSiagie s3,
      ConciliacionSiagie conciliacion, ObjectMapper json) {
    this.db = db;
    this.tx = new TransactionTemplate(tm);
    this.s3 = s3;
    this.conciliacion = conciliacion;
    this.json = json;
  }

  @Transactional
  public Lote crear(String actor, int cantidad) {
    return crear(actor,cantidad,null,null,null,false);
  }

  @Transactional
  public Lote crear(String actor,int cantidad,String modo,AmbitoSiagie grupo,Integer esperados,boolean correcciones) {
    if (cantidad < 1 || cantidad > 50) throw error(HttpStatus.BAD_REQUEST, "El lote admite entre 1 y 50 archivos");
    if (modo!=null && !List.of("AUTOMATICA","CONFIRMADA").contains(modo)
        || grupo!=null && !grupo.valido() || esperados!=null && (esperados<=0 || grupo==null)
        || modo==null && (grupo!=null || correcciones) || correcciones && !"CONFIRMADA".equals(modo))
      throw error(HttpStatus.BAD_REQUEST,"Revisa el ámbito, la cantidad esperada y la modalidad de publicación");
    vencerRecepciones();
    UUID id = UUID.randomUUID();
    UUID grupoId=grupo==null?null:grupo.registrar(db,esperados);
    int filas = db.update("""
        INSERT INTO doc_lotes_siagie(id,actor_sub,estado,cantidad,modo_publicacion,grupo_declarado,correcciones)
        VALUES(?,?,'RECIBIENDO',?,?,?,?) ON CONFLICT DO NOTHING
        """, id, actor, cantidad,modo,grupoId,correcciones);
    if (filas == 0) throw error(HttpStatus.CONFLICT, "Ya existe un lote en recepción o procesamiento");
    db.update("INSERT INTO doc_archivos_siagie(lote_id,posicion) SELECT ?,n FROM generate_series(1,?) n", id, cantidad);
    return consultar(actor, id);
  }

  public Lote activo(String actor) {
    var ids = db.query("""
        SELECT id FROM doc_lotes_siagie
        WHERE actor_sub=? AND estado IN ('RECIBIENDO','PROCESANDO')
        """, (r,n) -> r.getObject(1,UUID.class), actor);
    return ids.isEmpty() ? null : consultar(actor, ids.getFirst());
  }

  public List<Resumen> recientes(String actor) {
    return db.query("""
        SELECT id,estado,cantidad,creado_en FROM doc_lotes_siagie WHERE actor_sub=? OR modo_publicacion IS NOT NULL
        ORDER BY creado_en DESC,id DESC LIMIT 20
        """, (r,n) -> new Resumen(r.getObject(1,UUID.class),r.getString(2),r.getInt(3),
        r.getObject(4,java.time.OffsetDateTime.class)), actor);
  }

  public String propietarioVisible(String actor,UUID id) {
    var resultados=db.queryForList("""
        SELECT actor_sub FROM doc_lotes_siagie WHERE id=? AND (actor_sub=? OR modo_publicacion IS NOT NULL)
        """,String.class,id,actor);
    if (resultados.isEmpty()) throw error(HttpStatus.NOT_FOUND,"Lote no encontrado");
    return resultados.getFirst();
  }

  @Transactional(readOnly = true, isolation = org.springframework.transaction.annotation.Isolation.REPEATABLE_READ)
  public Lote consultar(String actor, UUID id) {
    String estado = estado(actor, id, false);
    var archivos = db.query("""
        SELECT posicion,estado,bytes,diagnostico::text FROM doc_archivos_siagie
        WHERE lote_id=? ORDER BY posicion
        """, (r,n) -> new Archivo(r.getInt(1), r.getString(2), r.getObject(3,Integer.class),
        r.getString(4) == null ? null : json.readTree(r.getString(4))), id);
    String modo=db.queryForObject("SELECT modo_publicacion FROM doc_lotes_siagie WHERE id=?",String.class,id);
    return new Lote(id, estado, archivos.size(), archivos.stream().filter(a -> TERMINALES.contains(a.estado())).count(), archivos,modo);
  }

  @Transactional
  public void recibir(String actor, UUID id, int posicion, byte[] bytes) {
    String estado = estado(actor, id, true);
    var filas = db.query("""
        SELECT estado,coalesce(sha256,'') FROM doc_archivos_siagie WHERE lote_id=? AND posicion=? FOR UPDATE
        """, (r,n) -> new String[]{r.getString(1),r.getString(2).strip()}, id, posicion);
    if (filas.isEmpty()) throw error(HttpStatus.NOT_FOUND, "Archivo fuera del lote");
    boolean acotado = bytes.length > 0 && bytes.length <= LIMITE_BYTES;
    String hash = acotado ? huella(bytes) : null;
    var previo = filas.getFirst();
    if (!"ESPERANDO".equals(previo[0])) {
      if (hash != null && hash.equals(previo[1])) return;
      throw error(HttpStatus.CONFLICT, "La posición ya fue recibida con otro contenido");
    }
    if (!"RECIBIENDO".equals(estado)) throw error(HttpStatus.CONFLICT, "El lote ya no recibe archivos");
    if (!acotado || !cabeceraPdf(bytes)) {
      String codigo = acotado ? "FORMATO_INVALIDO" : "TAMANO_INVALIDO";
      db.update("""
          UPDATE doc_archivos_siagie SET estado='ERROR',sha256=?,bytes=?,diagnostico=CAST(? AS jsonb)
          WHERE lote_id=? AND posicion=?
          """, hash, acotado ? bytes.length : null, json.writeValueAsString(Map.of("codigo",codigo)), id, posicion);
    } else {
      try { s3.guardar(clave(hash), bytes); }
      catch (software.amazon.awssdk.core.exception.SdkException e) {
        throw error(HttpStatus.SERVICE_UNAVAILABLE,"Almacenamiento privado no disponible. Reintenta el archivo.");
      }
      db.update("""
          UPDATE doc_archivos_siagie SET estado='PENDIENTE',sha256=?,bytes=?,actualizado_en=now()
          WHERE lote_id=? AND posicion=?
          """, hash, bytes.length, id, posicion);
    }
    db.update("UPDATE doc_lotes_siagie SET actualizado_en=now() WHERE id=?", id);
  }

  @Transactional
  public Lote iniciar(String actor, UUID id) {
    String estado = estado(actor, id, true);
    if ("RECIBIENDO".equals(estado)) {
      if (Boolean.TRUE.equals(db.queryForObject("""
          SELECT EXISTS(SELECT 1 FROM doc_archivos_siagie WHERE lote_id=? AND estado='ESPERANDO')
          """,Boolean.class,id)))
        throw error(HttpStatus.CONFLICT, "Aún faltan archivos por recibir");
      db.update("UPDATE doc_lotes_siagie SET estado='PROCESANDO',actualizado_en=now() WHERE id=?", id);
      cerrarSiListo(id);
    } else if ("VENCIDO".equals(estado)) {
      throw error(HttpStatus.CONFLICT, "La recepción venció");
    }
    return consultar(actor,id);
  }

  public boolean procesarUno() {
    Turno t = tx.execute(s -> tomar());
    if (t == null) return false;
    try {
      if (duplicado(t)) {
        finalizar(t,"DUPLICADO",null,Map.of("codigo","HASH_REPETIDO"));
        return true;
      }
      var bytes = s3.leer(clave(t.hash()), LIMITE_BYTES);
      if (bytes.length > LIMITE_BYTES || !huella(bytes).equals(t.hash())) {
        finalizar(t,"ERROR",null,Map.of("codigo","INTEGRIDAD_ORIGINAL"));
        return true;
      }
      DiagnosticoPdf.Resultado resultado;
      try { resultado = pdf.leer(bytes); }
      catch (IOException | RuntimeException | StackOverflowError e) {
        finalizar(t,"ERROR",null,Map.of("codigo","PDF_NO_PROCESABLE"));
        return true;
      }
      var datos = resultado.datos();
      var coincidencias = conciliacion.consultar(datos);
      String huellaDoc=huellaDocumental(datos.anio(),datos.codigoModular(),datos.dni(),datos.codigoSiagie());
      boolean repetida = huellaDoc != null && Boolean.TRUE.equals(db.queryForObject("""
          SELECT EXISTS(SELECT 1 FROM doc_archivos_siagie WHERE huella_documental=?
            AND estado IN ('DIAGNOSTICADO','REVISION'))
          """,Boolean.class,huellaDoc));
      boolean incompleto = huellaDoc == null;
      boolean revisar = coincidencias.requiereRevision() || !resultado.firmasLocalizadas() || repetida || incompleto;
      finalizar(t,revisar ? "REVISION" : "DIAGNOSTICADO",huellaDoc,
          Map.of("pdf",resultado,"conciliacion",coincidencias,"posibleDuplicadoDocumental",repetida,
              "metadatosIncompletos",incompleto,"versionDiagnostico",1));
    } catch (IOException | software.amazon.awssdk.core.exception.SdkException e) {
      if (t.intentos() >= 3) finalizar(t,"ERROR",null,Map.of("codigo","ALMACENAMIENTO_NO_DISPONIBLE"));
      else db.update("""
          UPDATE doc_archivos_siagie SET estado='PENDIENTE',actualizado_en=now()+interval '15 seconds'
          WHERE lote_id=? AND posicion=? AND ejecucion=?
          """, t.id(), t.posicion(), t.ejecucion());
    }
    return true;
  }

  static String huellaDocumental(Integer anio,String codigoModular,String dni,String codigoSiagie) {
    String identificador=dni!=null?dni:codigoSiagie==null?null:"SIAGIE:"+codigoSiagie;
    return identificador==null || anio==null || codigoModular==null
        ? null : huella((anio+"|"+codigoModular+"|"+identificador).getBytes(StandardCharsets.UTF_8));
  }

  private Turno tomar() {
    vencerRecepciones();
    var lotes = db.query("SELECT id FROM doc_lotes_siagie WHERE estado='PROCESANDO' FOR UPDATE SKIP LOCKED",
        (r,n) -> r.getObject(1,UUID.class));
    if (lotes.isEmpty()) return null;
    UUID id = lotes.getFirst();
    db.update("""
        UPDATE doc_archivos_siagie SET estado=CASE WHEN intentos>=3 THEN 'ERROR' ELSE 'PENDIENTE' END,
          diagnostico=CASE WHEN intentos>=3 THEN '{"codigo":"INTERRUMPIDO"}'::jsonb ELSE NULL END,
          ejecucion=NULL,actualizado_en=now()
        WHERE lote_id=? AND estado='PROCESANDO' AND actualizado_en<now()-interval '10 minutes'
        """, id);
    if (Boolean.TRUE.equals(db.queryForObject("""
        SELECT EXISTS(SELECT 1 FROM doc_archivos_siagie WHERE lote_id=? AND estado='PROCESANDO')
        """, Boolean.class,id))) return null;
    UUID ejecucion = UUID.randomUUID();
    var turnos = db.query("""
        UPDATE doc_archivos_siagie SET estado='PROCESANDO',ejecucion=?,actualizado_en=now(),intentos=intentos+1
        WHERE lote_id=? AND posicion=(SELECT min(posicion) FROM doc_archivos_siagie
          WHERE lote_id=? AND estado='PENDIENTE' AND actualizado_en<=now())
        RETURNING posicion,sha256,intentos
        """, (r,n) -> new Turno(id,r.getInt(1),r.getString(2).strip(),ejecucion,r.getInt(3)), ejecucion,id,id);
    if (turnos.isEmpty()) cerrarSiListo(id);
    return turnos.isEmpty() ? null : turnos.getFirst();
  }

  private boolean duplicado(Turno turno) {
    return Boolean.TRUE.equals(db.queryForObject("""
        SELECT EXISTS(SELECT 1 FROM doc_archivos_siagie a JOIN doc_lotes_siagie previo ON previo.id=a.lote_id
          JOIN doc_lotes_siagie actual ON actual.id=?
          LEFT JOIN doc_siagie_grupos g ON g.id=previo.grupo_declarado
          WHERE a.sha256=? AND a.estado IN ('DIAGNOSTICADO','REVISION')
            AND (actual.modo_publicacion IS NULL OR (previo.modo_publicacion IS NOT NULL AND
              (a.lote_id=actual.id OR EXISTS (SELECT 1 FROM doc_siagie_proceso p
                WHERE (p.lote_id,p.posicion)=(a.lote_id,a.posicion) AND p.estado NOT IN ('DUPLICADO','ERROR','REVISION'))) AND
              (g.id IS NULL OR (g.anio::text,g.nivel,g.grado::text,g.seccion)=
              (a.diagnostico #>> '{pdf,datos,anio}',a.diagnostico #>> '{pdf,datos,nivel}',
               a.diagnostico #>> '{pdf,datos,grado}',upper(a.diagnostico #>> '{pdf,datos,seccion}'))))))
        """, Boolean.class, turno.id(),turno.hash()));
  }

  private void finalizar(Turno t, String estado, String huellaDoc, Map<String,?> diagnostico) {
    tx.executeWithoutResult(s -> {
      db.queryForObject("SELECT id FROM doc_lotes_siagie WHERE id=? FOR UPDATE",UUID.class,t.id());
      db.update("""
          UPDATE doc_archivos_siagie SET estado=?,huella_documental=?,diagnostico=CAST(? AS jsonb),actualizado_en=now()
          WHERE lote_id=? AND posicion=? AND estado='PROCESANDO' AND ejecucion=?
          """, estado, huellaDoc, json.writeValueAsString(diagnostico), t.id(), t.posicion(), t.ejecucion());
      cerrarSiListo(t.id());
    });
  }

  private void cerrarSiListo(UUID id) {
    db.update("""
        UPDATE doc_lotes_siagie SET estado='TERMINADO',actualizado_en=now()
        WHERE id=? AND estado='PROCESANDO' AND NOT EXISTS (
          SELECT 1 FROM doc_archivos_siagie WHERE lote_id=? AND estado IN ('ESPERANDO','PENDIENTE','PROCESANDO'))
        """, id, id);
  }

  private void vencerRecepciones() {
    db.update("""
        UPDATE doc_lotes_siagie SET estado='VENCIDO',actualizado_en=now()
        WHERE estado='RECIBIENDO' AND actualizado_en<now()-interval '1 hour'
        """);
  }

  private String estado(String actor, UUID id, boolean bloquear) {
    var filas = db.query("SELECT estado FROM doc_lotes_siagie WHERE id=? AND actor_sub=?"+(bloquear ? " FOR UPDATE" : ""),
        (r,n) -> r.getString(1), id, actor);
    if (filas.isEmpty()) throw error(HttpStatus.NOT_FOUND, "Lote no encontrado");
    return filas.getFirst();
  }

  private static boolean cabeceraPdf(byte[] bytes) {
    return bytes.length >= 8 && new String(bytes,0,5, StandardCharsets.US_ASCII).equals("%PDF-");
  }

  static String clave(String hash) { return "siagie/recepcion/"+hash; }

  static String huella(byte[] bytes) {
    try { return HexFormat.of().formatHex(MessageDigest.getInstance("SHA-256").digest(bytes)); }
    catch (NoSuchAlgorithmException e) { throw new IllegalStateException(e); }
  }

  private static ResponseStatusException error(HttpStatus codigo, String mensaje) {
    return new ResponseStatusException(codigo,mensaje);
  }
}
