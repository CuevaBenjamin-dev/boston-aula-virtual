package pe.boston.erp.documentos.application;

import java.io.IOException;
import java.time.LocalDate;
import java.util.HexFormat;
import java.util.List;
import java.util.Objects;
import java.util.UUID;
import org.springframework.http.HttpStatus;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.jdbc.core.RowMapper;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.transaction.support.TransactionSynchronization;
import org.springframework.transaction.support.TransactionSynchronizationManager;
import org.springframework.web.server.ResponseStatusException;
import pe.boston.erp.documentos.domain.PngDocumental;
import pe.boston.erp.documentos.infrastructure.AlmacenDocumentosPrivados;
import pe.boston.erp.plataforma.BusquedaTexto;
import software.amazon.awssdk.core.exception.SdkException;

@Service
public class RegistroFirmas {
  private static final String BUCKET="erp-firmas-privadas";
  public record Identidad(String origen, UUID referencia, String nombre) {}
  public record Titular(UUID id, String origen, UUID referencia, String nombre) {
    public boolean pendiente() { return "PENDIENTE".equals(origen); }
    public boolean institucional() { return "INSTITUCIONAL".equals(origen); }
  }
  public record Firma(UUID id, String tipo, String etiqueta) {}
  public record Version(UUID id, int numero, LocalDate desde, LocalDate hasta, String registradaEn) {}
  public record Imagen(UUID firmaId, Version version) {}
  private record Integridad(int bytes, String hash) {}
  private static final String TITULARES="""
    SELECT f.id,CASE WHEN f.persona_id IS NOT NULL THEN 'PERSONA'
      WHEN f.tutor_provisional_id IS NOT NULL THEN 'PROVISIONAL'
      WHEN f.funcion_institucional IS NOT NULL THEN 'INSTITUCIONAL' ELSE 'PENDIENTE' END origen,
      coalesce(f.persona_id,f.tutor_provisional_id) referencia,
      CASE WHEN f.funcion_institucional='DIRECCION' THEN 'Dirección institucional'
        ELSE coalesce(p.nombres||' '||p.apellidos,t.nombres||' '||t.apellidos,f.nombre_pendiente) END nombre
    FROM doc_firmantes f LEFT JOIN per_personas p ON f.persona_id=p.id
    LEFT JOIN doc_siagie_tutores t ON f.tutor_provisional_id=t.id
    WHERE f.conciliado_a IS NULL
    """;
  private static final RowMapper<Titular> TITULAR=(r,n)->new Titular(
      r.getObject(1,UUID.class),r.getString(2),r.getObject(3,UUID.class),r.getString(4));
  private static final RowMapper<Version> VERSION=(r,n)->new Version(r.getObject(1,UUID.class),r.getInt(2),
      r.getObject(3,LocalDate.class),r.getObject(4,LocalDate.class),r.getString(5));
  private final JdbcTemplate db;
  private final AlmacenDocumentosPrivados almacen;

  public RegistroFirmas(JdbcTemplate db,AlmacenDocumentosPrivados almacen) {
    this.db=db; this.almacen=almacen;
  }

  public List<Identidad> buscarIdentidades(String buscar) {
    String termino=buscar==null?"":buscar.strip();
    if (termino.length()<2) return List.of();
    if (termino.length()>120) throw invalido("La búsqueda es demasiado larga.");
    String coincide="position("+BusquedaTexto.sql("?")+" in "+BusquedaTexto.sql("nombres||' '||apellidos")+")>0 OR "
      +"position("+BusquedaTexto.sql("?")+" in "+BusquedaTexto.sql("apellidos||' '||nombres")+")>0";
    return db.query("""
      SELECT origen,id,nombres||' '||apellidos FROM (
        SELECT 'PERSONA' AS origen,id,nombres,apellidos FROM per_personas
        UNION ALL SELECT 'PROVISIONAL',id,nombres,apellidos FROM doc_siagie_tutores WHERE persona_id IS NULL
      ) fuentes WHERE (%s) ORDER BY apellidos,nombres,id LIMIT 20
      """.formatted(coincide),(r,n)->new Identidad(r.getString(1),r.getObject(2,UUID.class),r.getString(3)),
      termino,termino);
  }

  public List<Titular> titulares() { return db.query(TITULARES+" ORDER BY nombre,f.id",TITULAR); }
  public Titular titular(UUID id) { return uno(db.query(TITULARES+" AND f.id=?",TITULAR,id),"Titular documental"); }

  @Transactional
  public Titular registrarDireccion(String actor) {
    bloquear(db);
    UUID id=UUID.randomUUID();
    if (db.update("""
        INSERT INTO doc_firmantes(id,funcion_institucional) VALUES(?,'DIRECCION')
        ON CONFLICT (funcion_institucional) DO NOTHING
        """,id)==1)
      evento(db,id,"TITULAR_INSTITUCIONAL_REGISTRADO",actor);
    return uno(db.query(TITULARES+" AND f.funcion_institucional='DIRECCION'",TITULAR),"Titular documental");
  }

  @Transactional
  public Titular registrar(String actor,Identidad entrada) {
    bloquear(db);
    if (entrada.origen()==null) throw invalido("Selecciona el tipo de titular.");
    if ("PENDIENTE".equals(entrada.origen())) {
      String nombre=texto(entrada.nombre(),160,"Indica el nombre pendiente de conciliación.");
      UUID id=UUID.randomUUID();
      int filas=db.update("""
        INSERT INTO doc_firmantes(id,nombre_pendiente,clave_pendiente) VALUES(?,?,?)
        ON CONFLICT DO NOTHING
        """,id,nombre,pe.boston.erp.documentos.domain.DiagnosticoPdf.normalizar(nombre));
      if (filas==0) throw conflicto("Ya existe un registro pendiente con ese nombre. Revisa el titular existente.");
      evento(db,id,"TITULAR_PENDIENTE",actor);
      return titular(id);
    }
    return registrarIdentidad(actor,entrada);
  }

  private Titular registrarIdentidad(String actor,Identidad entrada) {
    UUID referencia=entrada.referencia();
    if (referencia==null) throw invalido("Selecciona una ficha existente.");
    boolean provisional;
    if ("PROVISIONAL".equals(entrada.origen())) {
      var candidatos=db.query("SELECT persona_id FROM doc_siagie_tutores WHERE id=?",
          (r,n)->r.getObject(1,UUID.class),referencia);
      if (candidatos.isEmpty()) throw falta("Tutor provisional");
      UUID canonico=candidatos.getFirst();
      provisional=canonico==null;
      if (!provisional) referencia=canonico;
    } else if ("PERSONA".equals(entrada.origen())) {
      provisional=false;
      if (!Boolean.TRUE.equals(db.queryForObject("SELECT EXISTS(SELECT 1 FROM per_personas WHERE id=?)",
          Boolean.class,referencia))) throw falta("Persona");
    } else throw invalido("Selecciona una persona o un tutor provisional.");
    String columna=provisional?"tutor_provisional_id":"persona_id";
    UUID id=UUID.randomUUID();
    if (db.update("INSERT INTO doc_firmantes(id,"+columna+") VALUES(?,?) ON CONFLICT DO NOTHING",id,referencia)==1)
      evento(db,id,"TITULAR_REGISTRADO",actor);
    return uno(db.query(TITULARES+" AND f."+columna+"=?",TITULAR,referencia),"Titular documental");
  }

  @Transactional
  public Titular conciliar(String actor,UUID pendienteId,Identidad destino) {
    bloquear(db);
    Titular pendiente=titular(pendienteId);
    if (!pendiente.pendiente()) throw conflicto("Solo se pueden conciliar registros pendientes.");
    Titular destinoReal=registrarIdentidad(actor,destino);
    // Las series duplicadas conservan sus versiones y requieren un nombre de serie distinto.
    boolean repetida=Boolean.TRUE.equals(db.queryForObject("""
      SELECT EXISTS (SELECT 1 FROM doc_firmas origen JOIN doc_firmas destino
        ON destino.tipo=origen.tipo AND destino.etiqueta=origen.etiqueta
        WHERE origen.firmante_id=? AND destino.firmante_id=?)
      """,Boolean.class,pendienteId,destinoReal.id()));
    if (repetida) throw conflicto("El titular ya tiene una serie con ese tipo y etiqueta. Renombra la serie pendiente antes de conciliar.");
    db.update("UPDATE doc_firmas SET firmante_id=? WHERE firmante_id=?",destinoReal.id(),pendienteId);
    db.update("UPDATE doc_tutorias_documentales SET firmante_id=? WHERE firmante_id=?",destinoReal.id(),pendienteId);
    db.update("UPDATE doc_firmantes SET conciliado_a=? WHERE id=?",destinoReal.id(),pendienteId);
    evento(db,pendienteId,"TITULAR_CONCILIADO",actor);
    return destinoReal;
  }

  public List<Firma> firmas(UUID titularId) {
    titular(titularId);
    return db.query("SELECT id,tipo,etiqueta FROM doc_firmas WHERE firmante_id=? ORDER BY tipo,etiqueta,id",
        (r,n)->new Firma(r.getObject(1,UUID.class),r.getString(2),r.getString(3)),titularId);
  }

  public List<Version> versiones(UUID firmaId) {
    verificarFirma(firmaId);
    return db.query("""
        SELECT id,numero,desde,hasta,creado_en::text FROM doc_firma_versiones WHERE firma_id=? ORDER BY numero DESC
        """,VERSION,firmaId);
  }

  @Transactional
  public Imagen registrarImagen(String actor,UUID titularId,String tipo,String etiqueta,LocalDate desde,LocalDate hasta,byte[] entrada) {
    validarVigencia(desde,hasta);
    String nombre=texto(etiqueta,100,"Indica una etiqueta para la imagen.");
    if (tipo==null || !List.of("FIRMA","SELLO","COMBINADA").contains(tipo))
      throw invalido("Indica si corresponde a firma, sello o imagen combinada.");
    byte[] png=PngDocumental.preparar(entrada);
    bloquear(db);
    titular(titularId);
    UUID firma=UUID.randomUUID();
    if (db.update("INSERT INTO doc_firmas(id,firmante_id,tipo,etiqueta) VALUES(?,?,?,?) ON CONFLICT DO NOTHING",
        firma,titularId,tipo,nombre)==0)
      throw conflicto("La serie ya existe. Agrega una versión desde su ficha.");
    evento(db,firma,"SERIE_CREADA",actor);
    return new Imagen(firma,guardarVersion(actor,firma,desde,hasta,png,hash(png)));
  }

  @Transactional
  public void renombrar(String actor,UUID firma,String etiqueta) {
    bloquear(db);
    verificarFirma(firma);
    db.update("UPDATE doc_firmas SET etiqueta=? WHERE id=?",texto(etiqueta,100,"Indica una etiqueta para la imagen."),firma);
    evento(db,firma,"SERIE_RENOMBRADA",actor);
  }

  @Transactional
  public Version guardarVersion(String actor,UUID firma,LocalDate desde,LocalDate hasta,byte[] entrada) {
    validarVigencia(desde,hasta);
    byte[] png=PngDocumental.preparar(entrada);
    bloquear(db);
    verificarFirma(firma);
    return guardarVersion(actor,firma,desde,hasta,png,hash(png));
  }

  private Version guardarVersion(String actor,UUID firma,LocalDate desde,LocalDate hasta,byte[] png,String hash) {
    var existentes=db.query("""
        SELECT id,numero,desde,hasta,creado_en::text FROM doc_firma_versiones
        WHERE firma_id=? AND sha256=? AND desde=? AND hasta IS NOT DISTINCT FROM ?::date
        """,VERSION,firma,hash,desde,hasta);
    if (!existentes.isEmpty()) return existentes.getFirst();
    UUID id=UUID.randomUUID();
    db.update("""
        INSERT INTO doc_firma_versiones(id,firma_id,numero,desde,hasta,sha256,bytes,creado_por)
        SELECT ?,?,coalesce(max(numero),0)+1,?,?,?,?,? FROM doc_firma_versiones WHERE firma_id=?
        """,id,firma,desde,hasta,hash,png.length,actor,firma);
    TransactionSynchronizationManager.registerSynchronization(new TransactionSynchronization() {
      @Override public void afterCompletion(int estado) {
        if (estado==STATUS_ROLLED_BACK) {
          try { almacen.descartarCarga(BUCKET,clave(id)); }
          catch (SdkException error) {
            org.slf4j.LoggerFactory.getLogger(RegistroFirmas.class).warn("No se pudo retirar una carga documental incompleta");
          }
        }
      }
    });
    try { almacen.guardar(BUCKET,clave(id),"image/png",png); }
    catch (SdkException error) { throw new ResponseStatusException(HttpStatus.SERVICE_UNAVAILABLE,"El almacenamiento privado no está disponible."); }
    evento(db,id,"VERSION_REGISTRADA",actor);
    return uno(db.query("SELECT id,numero,desde,hasta,creado_en::text FROM doc_firma_versiones WHERE id=?",VERSION,id),
        "Versión");
  }

  @Transactional
  public byte[] imagen(String actor,UUID id) {
    var integridad=uno(db.query("SELECT bytes,sha256 FROM doc_firma_versiones WHERE id=?",
        (r,n)->new Integridad(r.getInt(1),r.getString(2)),id),"Versión");
    try {
      byte[] png=almacen.leer(BUCKET,clave(id),integridad.bytes());
      if (png.length!=integridad.bytes() || !Objects.equals(hash(png),integridad.hash()))
        throw new ResponseStatusException(HttpStatus.SERVICE_UNAVAILABLE,"La imagen no está disponible para consulta.");
      evento(db,id,"IMAGEN_CONSULTADA",actor);
      return png;
    } catch (IOException | SdkException error) {
      throw new ResponseStatusException(HttpStatus.SERVICE_UNAVAILABLE,"La imagen no está disponible para consulta.");
    }
  }

  private void verificarFirma(UUID id) {
    if (!Boolean.TRUE.equals(db.queryForObject("SELECT EXISTS(SELECT 1 FROM doc_firmas WHERE id=?)",Boolean.class,id)))
      throw falta("Serie");
  }

  static void bloquear(JdbcTemplate db) { db.query("SELECT pg_advisory_xact_lock(31515,1)",r -> {}); }
  static void evento(JdbcTemplate db,UUID id,String accion,String actor) {
    db.update("INSERT INTO doc_firmas_eventos(id,recurso_id,accion,actor_sub) VALUES(?,?,?,?)",
      UUID.randomUUID(),id,accion,actor);
  }
  static String texto(String valor,int max,String mensaje) {
    if (valor==null || valor.isBlank() || valor.strip().length()>max) throw invalido(mensaje);
    return valor.strip();
  }
  static void validarVigencia(LocalDate desde,LocalDate hasta) {
    if (desde==null || (hasta!=null && hasta.isBefore(desde)))
      throw invalido("Indica una vigencia válida.");
  }
  static <T> T uno(List<T> filas,String recurso) {
    if (filas.isEmpty()) throw falta(recurso);
    return filas.getFirst();
  }
  static ResponseStatusException invalido(String mensaje) { return new ResponseStatusException(HttpStatus.BAD_REQUEST,mensaje); }
  static ResponseStatusException falta(String recurso) { return new ResponseStatusException(HttpStatus.NOT_FOUND,recurso+" no encontrado."); }
  static ResponseStatusException conflicto(String mensaje) { return new ResponseStatusException(HttpStatus.CONFLICT,mensaje); }
  private static String clave(UUID id) { return "versiones/"+id+".png"; }
  private static String hash(byte[] bytes) {
    try { return HexFormat.of().formatHex(java.security.MessageDigest.getInstance("SHA-256").digest(bytes)); }
    catch (java.security.NoSuchAlgorithmException error) { throw new IllegalStateException(error); }
  }
}
