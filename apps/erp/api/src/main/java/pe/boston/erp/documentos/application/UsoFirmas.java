package pe.boston.erp.documentos.application;

import static pe.boston.erp.documentos.application.RegistroFirmas.*;

import java.time.LocalDate;
import java.util.List;
import java.util.Locale;
import java.util.UUID;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.jdbc.core.RowMapper;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Isolation;
import org.springframework.transaction.annotation.Transactional;

@Service
public class UsoFirmas {
  public record Tutoria(UUID id,UUID titularId,int anio,String nivel,int grado,String seccion,LocalDate desde,LocalDate hasta) {}
  public record TutoriaExistente(UUID tutorId,String nombre,int anio,String nivel,int grado,String seccion) {}
  public record NuevaTutoria(UUID titularId,int anio,String nivel,int grado,String seccion,LocalDate desde,LocalDate hasta) {}
  public record Relevo(UUID titularId,LocalDate desde) {}
  public record Autorizar(String tipoDocumental,String funcion,UUID tutoriaId,int anio,LocalDate desde,LocalDate hasta,String sustento) {}
  public record Autorizacion(UUID id,UUID versionId,String tipoDocumental,String funcion,UUID tutoriaId,
      int anio,LocalDate desde,LocalDate hasta,String sustento,String autorizadoEn,String revocadoEn,String motivoRevocacion,
      String nivel,Integer grado,String seccion) {}
  public record Uso(UUID versionId,String tipo) {}
  private record VigenciaVersion(UUID titular,String tipo,LocalDate desde,LocalDate hasta) {}

  private static final String TUTORIAS="""
    SELECT id,firmante_id,anio,nivel,grado,seccion,desde,hasta FROM doc_tutorias_documentales
    """;
  private static final RowMapper<Tutoria> TUTORIA=(r,n)->new Tutoria(r.getObject(1,UUID.class),r.getObject(2,UUID.class),
      r.getInt(3),r.getString(4),r.getInt(5),r.getString(6),r.getObject(7,LocalDate.class),r.getObject(8,LocalDate.class));
  private static final String AUTORIZACIONES="""
    SELECT a.id,a.version_id,a.tipo_documental,a.funcion,a.tutoria_id,a.anio,a.desde,a.hasta,a.sustento,a.autorizado_en::text,
      a.revocado_en::text,a.motivo_revocacion,t.nivel,t.grado,t.seccion FROM doc_firma_autorizaciones a
    LEFT JOIN doc_tutorias_documentales t ON t.id=a.tutoria_id
    """;
  private static final RowMapper<Autorizacion> AUTORIZACION=(r,n)->new Autorizacion(r.getObject(1,UUID.class),
      r.getObject(2,UUID.class),r.getString(3),r.getString(4),r.getObject(5,UUID.class),r.getInt(6),
      r.getObject(7,LocalDate.class),r.getObject(8,LocalDate.class),r.getString(9),r.getString(10),r.getString(11),r.getString(12),
      r.getString(13),r.getObject(14,Integer.class),r.getString(15));

  private final JdbcTemplate db;
  private final RegistroFirmas registro;
  public UsoFirmas(JdbcTemplate db,RegistroFirmas registro) { this.db=db; this.registro=registro; }

  public List<Tutoria> tutorias(int anio) {
    validarAnio(anio);
    return db.query(TUTORIAS+" WHERE anio=? ORDER BY nivel,grado,seccion,desde DESC",TUTORIA,anio);
  }

  public List<TutoriaExistente> referenciaSiagie(int anio) {
    validarAnio(anio);
    return db.query("""
      SELECT t.id,t.nombres||' '||t.apellidos,s.anio,s.nivel,s.grado,s.nombre
      FROM doc_siagie_tutorias a JOIN doc_siagie_tutores t ON a.tutor_id=t.id
      JOIN ofe_secciones s ON a.seccion_id=s.id WHERE s.anio=? ORDER BY s.nivel,s.grado,s.nombre
      """,(r,n)->new TutoriaExistente(r.getObject(1,UUID.class),r.getString(2),r.getInt(3),r.getString(4),
      r.getInt(5),r.getString(6)),anio);
  }

  @Transactional
  public Tutoria asignar(String actor,NuevaTutoria datos) {
    validarPeriodo(datos.anio(),datos.desde(),datos.hasta());
    String seccion=validarAmbito(datos.nivel(),datos.grado(),datos.seccion());
    bloquear(db);
    return asignar(actor,datos.titularId(),datos.anio(),datos.nivel(),datos.grado(),seccion,datos.desde(),datos.hasta());
  }

  private Tutoria asignar(String actor,UUID titular,int anio,String nivel,int grado,String seccion,LocalDate desde,LocalDate hasta) {
    if (registro.titular(titular).institucional())
      throw invalido("Dirección institucional no puede asumir una tutoría.");
    UUID id=UUID.randomUUID();
    db.update("""
      INSERT INTO doc_tutorias_documentales(id,firmante_id,anio,nivel,grado,seccion,desde,hasta)
      VALUES(?,?,?,?,?,?,?,?)
      """,id,titular,anio,nivel,grado,seccion,desde,hasta);
    evento(db,id,"TUTORIA_ASIGNADA",actor);
    return tutoria(id);
  }

  @Transactional
  public Tutoria relevar(String actor,UUID id,Relevo datos) {
    bloquear(db);
    Tutoria anterior=tutoria(id);
    if (anterior.titularId().equals(datos.titularId()) || datos.desde()==null
        || !datos.desde().isAfter(anterior.desde()) || datos.desde().isAfter(anterior.hasta()))
      throw invalido("Elige otro titular y una fecha posterior al inicio dentro de la tutoría.");
    db.update("UPDATE doc_tutorias_documentales SET hasta=? WHERE id=?",datos.desde().minusDays(1),id);
    evento(db,id,"TUTORIA_CERRADA_POR_RELEVO",actor);
    return asignar(actor,datos.titularId(),anterior.anio(),anterior.nivel(),anterior.grado(),anterior.seccion(),
        datos.desde(),anterior.hasta());
  }

  public List<Autorizacion> autorizaciones(UUID version) {
    vigencia(version);
    return db.query(AUTORIZACIONES+" WHERE a.version_id=? ORDER BY a.autorizado_en DESC,a.id",AUTORIZACION,version);
  }

  /** El consumidor usa esta decisión, incluidas las fechas de la tutoría y la precedencia por sección. */
  @Transactional(readOnly=true,isolation=Isolation.REPEATABLE_READ)
  public List<Uso> resolver(String tipoDocumental,String funcion,LocalDate fecha,String nivel,int grado,String seccion) {
    validarTipo(tipoDocumental);
    validarFuncion(funcion);
    if (fecha==null) throw invalido("Indica la fecha del documento.");
    validarAnio(fecha.getYear());
    UUID tutor=null;
    if ("TUTORIA".equals(funcion)) {
      Tutoria asignada=aplicable(fecha,nivel,grado,seccion);
      if (asignada==null) return List.of();
      tutor=asignada.id();
    }
    return db.query("""
      SELECT v.id,f.tipo FROM doc_firma_autorizaciones a JOIN doc_firma_versiones v ON a.version_id=v.id
      JOIN doc_firmas f ON v.firma_id=f.id JOIN doc_firmantes p ON p.id=f.firmante_id
      WHERE a.tipo_documental=? AND a.funcion=? AND a.anio=? AND a.tutoria_id IS NOT DISTINCT FROM ?::uuid
        AND a.revocado_en IS NULL AND ? BETWEEN a.desde AND a.hasta AND ?>=v.desde
        AND (v.hasta IS NULL OR ?<=v.hasta) AND p.nombre_pendiente IS NULL
        AND (p.funcion_institucional IS NULL OR p.funcion_institucional=a.funcion)
      ORDER BY f.tipo,v.id
      """,(r,n)->new Uso(r.getObject(1,UUID.class),r.getString(2)),
      tipoDocumental,funcion,fecha.getYear(),tutor,fecha,fecha,fecha);
  }

  Tutoria aplicable(LocalDate fecha,String nivel,int grado,String seccion) {
    String grupo=validarAmbito(nivel,grado,seccion);
    return db.query(TUTORIAS+"""
      WHERE anio=? AND nivel=? AND grado=? AND seccion IN ('',?) AND ? BETWEEN desde AND hasta
      ORDER BY (seccion<>'') DESC LIMIT 1
      """,TUTORIA,fecha.getYear(),nivel,grado,grupo,fecha).stream().findFirst().orElse(null);
  }

  @Transactional
  public Autorizacion autorizar(String actor,UUID version,Autorizar datos) {
    validarTipo(datos.tipoDocumental());
    validarFuncion(datos.funcion());
    validarPeriodo(datos.anio(),datos.desde(),datos.hasta());
    String sustento=texto(datos.sustento(),500,"Registra el sustento de autorización.");
    bloquear(db);
    VigenciaVersion imagen=vigencia(version);
    Titular titular=registro.titular(imagen.titular());
    if (titular.pendiente())
      throw conflicto("Concilia al titular antes de autorizar el uso.");
    if (titular.institucional() && !"DIRECCION".equals(datos.funcion()))
      throw invalido("La imagen institucional corresponde a la función Dirección.");
    if (datos.desde().isBefore(imagen.desde()) || imagen.hasta()!=null && datos.hasta().isAfter(imagen.hasta()))
      throw invalido("La autorización debe quedar dentro de la vigencia de la versión.");
    if ("TUTORIA".equals(datos.funcion())) {
      if (datos.tutoriaId()==null) throw invalido("Selecciona una tutoría.");
      Tutoria tutoria=tutoria(datos.tutoriaId());
      if (!tutoria.titularId().equals(imagen.titular()) || tutoria.anio()!=datos.anio()
          || datos.desde().isBefore(tutoria.desde()) || datos.hasta().isAfter(tutoria.hasta()))
        throw conflicto("La autorización debe corresponder al tutor, año y vigencia de la tutoría.");
    } else if (datos.tutoriaId()!=null) throw invalido("La función Dirección tiene alcance anual.");
    boolean duplicada=Boolean.TRUE.equals(db.queryForObject("""
      SELECT EXISTS(SELECT 1 FROM doc_firma_autorizaciones a JOIN doc_firma_versiones v ON a.version_id=v.id
        JOIN doc_firmas f ON v.firma_id=f.id
        WHERE a.tipo_documental=? AND a.funcion=? AND a.anio=? AND a.tutoria_id IS NOT DISTINCT FROM ?::uuid
          AND a.revocado_en IS NULL AND daterange(a.desde,a.hasta,'[]') && daterange(?,?,'[]')
          AND (f.tipo=? OR f.tipo='COMBINADA' OR ?='COMBINADA'))
      """,Boolean.class,datos.tipoDocumental(),datos.funcion(),datos.anio(),datos.tutoriaId(),
      datos.desde(),datos.hasta(),imagen.tipo(),imagen.tipo()));
    if (duplicada) throw conflicto("Ya existe una autorización que se superpone para ese uso y tipo de imagen.");
    UUID id=UUID.randomUUID();
    db.update("""
      INSERT INTO doc_firma_autorizaciones(id,version_id,tipo_documental,funcion,tutoria_id,anio,desde,hasta,sustento,autorizado_por)
      VALUES(?,?,?,?,?,?,?,?,?,?)
      """,id,version,datos.tipoDocumental(),datos.funcion(),datos.tutoriaId(),datos.anio(),datos.desde(),datos.hasta(),sustento,actor);
    evento(db,id,"USO_AUTORIZADO",actor);
    return uno(db.query(AUTORIZACIONES+" WHERE a.id=?",AUTORIZACION,id),"Autorización");
  }

  @Transactional
  public void revocar(String actor,UUID id,String motivo) {
    bloquear(db);
    int filas=db.update("""
      UPDATE doc_firma_autorizaciones SET revocado_por=?,revocado_en=now(),motivo_revocacion=?
      WHERE id=? AND revocado_en IS NULL
      """,actor,texto(motivo,500,"Indica el motivo de revocación."),id);
    if (filas==0) throw conflicto("La autorización ya está revocada o no existe.");
    evento(db,id,"USO_REVOCADO",actor);
  }

  private Tutoria tutoria(UUID id) { return uno(db.query(TUTORIAS+" WHERE id=?",TUTORIA,id),"Tutoría"); }
  private VigenciaVersion vigencia(UUID version) {
    return uno(db.query("""
      SELECT f.firmante_id,f.tipo,v.desde,v.hasta FROM doc_firma_versiones v JOIN doc_firmas f ON v.firma_id=f.id
      WHERE v.id=?
      """,(r,n)->new VigenciaVersion(r.getObject(1,UUID.class),r.getString(2),r.getObject(3,LocalDate.class),
      r.getObject(4,LocalDate.class)),version),"Versión");
  }

  private static String validarAmbito(String nivel,int grado,String seccion) {
    if (!"PRIMARIA".equals(nivel) && !"SECUNDARIA".equals(nivel) || grado<1 || grado>("PRIMARIA".equals(nivel)?6:5))
      throw invalido("Selecciona el nivel y grado de la tutoría.");
    String grupo=seccion==null?"":seccion.strip().toUpperCase(Locale.ROOT);
    if (!grupo.matches("[A-Z0-9]{0,6}")) throw invalido("La sección debe tener hasta seis letras o números.");
    return grupo;
  }
  private static void validarAnio(int anio) {
    if (anio<2000 || anio>2100) throw invalido("Indica un año escolar válido.");
  }
  private static void validarPeriodo(int anio,LocalDate desde,LocalDate hasta) {
    validarAnio(anio);
    validarVigencia(desde,hasta);
    if (hasta==null || desde.getYear()!=anio || hasta.getYear()!=anio)
      throw invalido("Las fechas deben pertenecer al año escolar seleccionado.");
  }
  private static void validarTipo(String tipo) {
    if (tipo==null || !tipo.matches("[A-Z][A-Z0-9_]{1,49}")) throw invalido("Indica un código de tipo documental válido.");
  }
  private static void validarFuncion(String funcion) {
    if (!"DIRECCION".equals(funcion) && !"TUTORIA".equals(funcion)) throw invalido("Selecciona Dirección o Tutoría.");
  }
}
