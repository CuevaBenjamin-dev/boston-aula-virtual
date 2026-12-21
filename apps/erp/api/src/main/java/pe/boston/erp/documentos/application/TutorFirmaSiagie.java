package pe.boston.erp.documentos.application;

import static pe.boston.erp.documentos.application.RegistroFirmas.*;

import java.time.LocalDate;
import java.util.Arrays;
import java.util.List;
import java.util.UUID;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Service;
import pe.boston.erp.documentos.domain.DiagnosticoPdf;
import pe.boston.erp.documentos.domain.DiagnosticoPdf.Datos;

@Service
class TutorFirmaSiagie {
  static final String LIBRETA="LIBRETA_SIAGIE";
  record Tutor(UUID id,UUID persona,String clave,String nombre) {}
  record Opcion(UUID id,String etiqueta,int numero,LocalDate desde,LocalDate hasta) {}
  public record Candidato(UUID tutoriaId,String titular,String nombrePdf,LocalDate fecha,List<Opcion> versiones) {}
  private record Confirmado(UUID tutor,String clave) {}
  private final JdbcTemplate db;
  private final UsoFirmas uso;
  private final RegistroFirmas firmas;

  TutorFirmaSiagie(JdbcTemplate db,UsoFirmas uso,RegistroFirmas firmas) {
    this.db=db; this.uso=uso; this.firmas=firmas;
  }

  UsoFirmas.Tutoria tutoria(Datos datos,LocalDate fecha) {
    AmbitoSiagie ambito=AmbitoSiagie.de(datos);
    return ambito.valido()?uso.aplicable(fecha,ambito.nivel(),ambito.grado(),ambito.seccion()):null;
  }

  Tutor tutor(UUID lote,int posicion) {
    return db.query("""
        SELECT t.id,t.persona_id,t.clave_nombre,t.nombres||' '||t.apellidos
        FROM doc_siagie_incorporaciones i JOIN doc_siagie_tutores t ON i.tutor_id=t.id
        WHERE i.lote_id=? AND i.posicion=?
        """,(r,n)->new Tutor(r.getObject(1,UUID.class),r.getObject(2,UUID.class),r.getString(3),r.getString(4)),
        lote,posicion).stream().findFirst().orElse(null);
  }

  boolean confirmado(UsoFirmas.Tutoria tutoria,Tutor tutor,Datos datos) {
    if (tutoria==null || tutor==null || !tutor.clave().equals(clave(datos.tutor()))) return false;
    Titular actual=firmas.titular(tutoria.titularId());
    return representa(actual,tutor) && db.query("""
        SELECT tutor_id,clave_nombre FROM doc_siagie_tutores_confirmados WHERE tutoria_id=?
        """,(r,n)->new Confirmado(r.getObject(1,UUID.class),r.getString(2)),tutoria.id())
        .contains(new Confirmado(tutor.id(),tutor.clave()));
  }

  UUID confirmacionAplicable(Datos datos,LocalDate fecha) {
    var tutoria=tutoria(datos,fecha);
    if (tutoria==null) return null;
    var titulares=db.query("""
        SELECT t.id,t.persona_id,t.clave_nombre,t.nombres||' '||t.apellidos
        FROM doc_siagie_tutores_confirmados c JOIN doc_siagie_tutores t ON t.id=c.tutor_id
        WHERE c.tutoria_id=? AND c.clave_nombre=? AND t.clave_nombre=c.clave_nombre
        """,(r,n)->new Tutor(r.getObject(1,UUID.class),r.getObject(2,UUID.class),r.getString(3),r.getString(4)),
        tutoria.id(),clave(datos.tutor()));
    return titulares.stream().filter(t -> confirmado(tutoria,t,datos)).map(Tutor::id).findFirst().orElse(null);
  }

  boolean contradice(Datos datos,UsoFirmas.Tutoria tutoria) {
    if (tutoria==null) return false;
    String clave=clave(datos.tutor());
    if (Boolean.TRUE.equals(db.queryForObject("""
        SELECT EXISTS(SELECT 1 FROM doc_siagie_tutores_confirmados WHERE tutoria_id=? AND clave_nombre<>?)
        """,Boolean.class,tutoria.id(),clave))) return true;
    Titular titular=firmas.titular(tutoria.titularId());
    return titular.pendiente() && !compatible(titular.nombre(),nombreCompleto(datos.tutor()));
  }

  Candidato candidato(Datos datos,LocalDate fecha) {
    UsoFirmas.Tutoria tutoria=tutoria(datos,fecha);
    if (tutoria==null || clave(datos.tutor()).isEmpty()) return null;
    Titular actual=firmas.titular(tutoria.titularId());
    if (actual.pendiente() && !compatible(actual.nombre(),nombreCompleto(datos.tutor()))) return null;
    return new Candidato(tutoria.id(),actual.nombre(),datos.tutor(),fecha,opciones(actual.id(),fecha));
  }

  void confirmar(String actor,Datos datos,LocalDate fecha,Tutor tutor,UUID tutoriaId,UUID versionId,String sustento) {
    bloquear(db);
    UsoFirmas.Tutoria tutoria=tutoria(datos,fecha);
    if (tutoria==null || !tutoria.id().equals(tutoriaId) || tutor==null || !tutor.clave().equals(clave(datos.tutor())))
      throw conflicto("La identidad o la tutoría no corresponde a este PDF");
    Titular actual=firmas.titular(tutoria.titularId());
    var opcion=opciones(actual.id(),fecha).stream().filter(o -> o.id().equals(versionId)).findFirst()
        .orElseThrow(() -> conflicto("Elige una versión de firma vigente para esta tutoría"));
    if (actual.pendiente()) {
      if (!compatible(actual.nombre(),tutor.nombre())) throw conflicto("El nombre de la firma no es compatible con el PDF");
      Identidad destino=tutor.persona()==null?new Identidad("PROVISIONAL",tutor.id(),null)
          :new Identidad("PERSONA",tutor.persona(),null);
      actual=firmas.conciliar(actor,actual.id(),destino);
    }
    if (!representa(actual,tutor)) throw conflicto("El titular de la firma es distinto del tutor del PDF");
    var autorizadas=uso.resolver(LIBRETA,"TUTORIA",fecha,tutoria.nivel(),tutoria.grado(),datos.seccion());
    if (autorizadas.isEmpty()) {
      LocalDate desde=opcion.desde().isAfter(tutoria.desde())?opcion.desde():tutoria.desde();
      LocalDate hasta=opcion.hasta()!=null && opcion.hasta().isBefore(tutoria.hasta())?opcion.hasta():tutoria.hasta();
      uso.autorizar(actor,versionId,new UsoFirmas.Autorizar(LIBRETA,"TUTORIA",tutoriaId,tutoria.anio(),desde,hasta,sustento));
    } else if (autorizadas.stream().noneMatch(a -> a.versionId().equals(versionId)))
      throw conflicto("Ya existe otra versión autorizada para este ámbito");
    int filas=db.update("""
        INSERT INTO doc_siagie_tutores_confirmados(tutoria_id,tutor_id,clave_nombre,actor_sub) VALUES(?,?,?,?)
        ON CONFLICT(tutoria_id) DO NOTHING
        """,tutoriaId,tutor.id(),tutor.clave(),actor);
    if (filas==1) evento(db,tutoriaId,"TUTORIA_SIAGIE_CONFIRMADA",actor);
    if (!confirmado(tutoria(datos,fecha),tutor,datos))
      throw conflicto("Ya existe un tutor distinto confirmado para el ámbito");
  }

  private List<Opcion> opciones(UUID titular,LocalDate fecha) {
    return db.query("""
        SELECT v.id,f.etiqueta,v.numero,v.desde,v.hasta
        FROM doc_firmas f JOIN doc_firma_versiones v ON f.id=v.firma_id
        WHERE f.firmante_id=? AND f.tipo IN ('FIRMA','COMBINADA') AND v.desde<=?
          AND (v.hasta IS NULL OR v.hasta>=?)
        ORDER BY f.etiqueta,v.numero DESC
        """,(r,n)->new Opcion(r.getObject(1,UUID.class),r.getString(2),r.getInt(3),
        r.getObject(4,LocalDate.class),r.getObject(5,LocalDate.class)),titular,fecha,fecha);
  }

  private static boolean representa(Titular titular,Tutor tutor) {
    return "PROVISIONAL".equals(titular.origen()) && tutor.persona()==null && tutor.id().equals(titular.referencia())
        || "PERSONA".equals(titular.origen()) && tutor.persona()!=null && tutor.persona().equals(titular.referencia());
  }

  static String clave(String nombre) {
    var partes=(nombre==null?"":nombre).split(",",-1);
    if (partes.length!=2 || partes[0].isBlank() || partes[1].isBlank()) return "";
    return DiagnosticoPdf.normalizar(partes[0])+","+DiagnosticoPdf.normalizar(partes[1]);
  }

  private static String nombreCompleto(String nombre) {
    var partes=nombre.split(",",2);
    return partes[1].strip()+" "+partes[0].strip();
  }

  static boolean compatible(String abreviado,String completo) {
    List<String> a=Arrays.asList(DiagnosticoPdf.normalizar(abreviado).split(" "));
    List<String> b=Arrays.asList(DiagnosticoPdf.normalizar(completo).split(" "));
    int i=0;
    for (String palabra:b) if (i<a.size() && palabra.equals(a.get(i))) i++;
    return a.size()>=2 && i==a.size() && a.getFirst().equals(b.getFirst());
  }
}
