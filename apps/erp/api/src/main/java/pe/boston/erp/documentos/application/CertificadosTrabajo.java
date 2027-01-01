package pe.boston.erp.documentos.application;

import java.io.IOException;
import java.time.LocalDate;
import java.time.YearMonth;
import java.util.ArrayList;
import java.util.List;
import java.util.UUID;
import org.springframework.http.HttpStatus;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.jdbc.core.RowMapper;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.transaction.support.TransactionSynchronization;
import org.springframework.transaction.support.TransactionSynchronizationManager;
import org.springframework.web.server.ResponseStatusException;
import pe.boston.erp.documentos.domain.CertificadoTallerPdf;
import pe.boston.erp.documentos.domain.CertificadoTrabajoPdf;
import pe.boston.erp.documentos.domain.ImportacionTalleres;
import pe.boston.erp.documentos.infrastructure.AlmacenDocumentosPrivados;
import pe.boston.erp.plataforma.IntegracionInstitucional;
import software.amazon.awssdk.core.exception.SdkException;

@Service
public class CertificadosTrabajo {
  private static final String BUCKET="bbs-documentos-trabajo-privado";
  private static final int MAX_PDF=5_000_000, MAX_RECURSO=3_000_000;
  private static final List<String> CARGOS=List.of("Docente");

  public enum Firmante {
    YAELI("Yaelí Capellán Rodríguez"), ELIAS("Elías Capellán Rodríguez");
    public final String nombre;
    Firmante(String nombre) { this.nombre=nombre; }
  }
  public enum Genero { MASCULINO, FEMENINO }
  public record Entrada(UUID id,String nombres,String apellidos,String dni,Genero genero,String cargo,
                        YearMonth inicio,YearMonth fin,LocalDate emision,Firmante firmante,Boolean tieneCuenta,
                        Confirmacion confirmacion) {}
  public record Confirmacion(UUID id,String nombres,String apellidos) {}
  public record Candidata(UUID id,String nombres,String apellidos,String documento,String motivo,boolean confirmable) {}
  public static final class RevisarIdentidad extends RuntimeException {
    public final List<Candidata> candidatas;
    RevisarIdentidad(String mensaje,List<Candidata> candidatas) { super(mensaje); this.candidatas=candidatas; }
  }
  public record Fila(UUID id,String nombres,String apellidos,String dni,String cargo,LocalDate emision,
                     Firmante firmante,String publicadoEn) {}
  public record Documento(UUID id,String tipo,String titulo,LocalDate emision) {}
  private record Persona(UUID id,String nombres,String apellidos) {}
  private record Archivo(String huella,int bytes) {}
  private record SolicitudCuenta(UUID persona,String dni,String nombres,String apellidos,boolean crear) {}

  private static final RowMapper<Persona> PERSONA=(r,n)->new Persona(r.getObject(1,UUID.class),r.getString(2),r.getString(3));
  private static final RowMapper<Fila> FILA=(r,n)->new Fila(r.getObject("id",UUID.class),
      r.getString("nombres"),r.getString("apellidos"),r.getString("dni"),r.getString("cargo"),
      r.getObject("emision",LocalDate.class),Firmante.valueOf(r.getString("firmante")),r.getString("publicado_en"));
  private final JdbcTemplate db;
  private final AlmacenDocumentosPrivados almacen;
  private final IntegracionInstitucional integracion;

  public CertificadosTrabajo(JdbcTemplate db,AlmacenDocumentosPrivados almacen,IntegracionInstitucional integracion) {
    this.db=db; this.almacen=almacen; this.integracion=integracion;
  }

  public List<String> cargos() { return CARGOS; }

  @Transactional
  public Fila emitir(Entrada e,String actor) {
    validar(e);
    bloquear("certificado:"+e.id());
    var previo=db.query("""
        SELECT * FROM doc_certificado_trabajo WHERE id=? AND emitido_por=? AND dni=? AND descartado_en IS NULL
          AND genero=? AND cargo=? AND inicio=? AND fin=? AND emision=? AND firmante=? AND solicitar_cuenta=?
        """,FILA,e.id(),actor,e.dni(),e.genero().name(),e.cargo(),e.inicio().atDay(1),e.fin().atDay(1),
        e.emision(),e.firmante().name(),!e.tieneCuenta()).stream().findFirst()
        .filter(f -> coincide(e,new Persona(null,f.nombres(),f.apellidos()))
            || (e.confirmacion()!=null && Boolean.TRUE.equals(db.queryForObject("""
                SELECT EXISTS (SELECT 1 FROM doc_certificado_trabajo c JOIN per_personas p ON p.id=c.persona_id
                  WHERE c.id=? AND p.id=? AND p.nombres=? AND p.apellidos=?)
                """,Boolean.class,f.id(),e.confirmacion().id(),e.confirmacion().nombres(),e.confirmacion().apellidos()))));
    if (previo.isPresent()) return previo.get();
    if (Boolean.TRUE.equals(db.queryForObject("SELECT EXISTS(SELECT 1 FROM doc_certificado_trabajo WHERE id=?)",
        Boolean.class,e.id()))) throw new ResponseStatusException(HttpStatus.CONFLICT,"El identificador de emisión ya está en uso");
    bloquear("dni:"+e.dni());
    bloquear("nombre:"+ImportacionTalleres.palabrasNombre(e.nombres()+" "+e.apellidos()));
    Persona persona=persona(e,actor);
    byte[] pdf=generar(e,persona);
    String clave=clave(e.id());
    try { almacen.guardar(BUCKET,clave,"application/pdf",pdf); }
    catch (SdkException error) { throw new ResponseStatusException(HttpStatus.SERVICE_UNAVAILABLE,"El almacenamiento privado no está disponible"); }
    TransactionSynchronizationManager.registerSynchronization(new TransactionSynchronization() {
      @Override public void afterCompletion(int estado) {
        if (estado==STATUS_ROLLED_BACK) {
          try { almacen.descartarCarga(BUCKET,clave); }
          catch (SdkException error) { /* El objeto queda privado y sin referencia. */ }
        }
      }
    });
    db.update("""
      INSERT INTO doc_certificado_trabajo(id,persona_id,dni,nombres,apellidos,genero,cargo,inicio,fin,emision,
        firmante,solicitar_cuenta,huella_pdf,bytes_pdf,emitido_por)
      VALUES (?,?,?,?,?,?,?,?,?,?,?,?,?,?,?)
      """,e.id(),persona.id(),e.dni(),persona.nombres(),persona.apellidos(),e.genero().name(),e.cargo(),
        e.inicio().atDay(1),e.fin().atDay(1),e.emision(),e.firmante().name(),!e.tieneCuenta(),
        CertificadoTallerPdf.huella(pdf),pdf.length,actor);
    return fila(e.id());
  }

  @Transactional
  public IntegracionInstitucional.AccesoLaboral cuenta(UUID id) {
    var solicitud=db.query("""
      SELECT c.persona_id,c.dni,c.nombres,c.apellidos,c.solicitar_cuenta FROM doc_certificado_trabajo c
      JOIN per_personas p ON p.id=c.persona_id WHERE c.id=? FOR SHARE OF c FOR KEY SHARE OF p
      """,(r,n)->new SolicitudCuenta(r.getObject(1,UUID.class),r.getString(2),r.getString(3),r.getString(4),r.getBoolean(5)),id)
      .stream().findFirst().orElseThrow(CertificadosTrabajo::ausente);
    return integracion.cuentaLaboral(solicitud.persona(),solicitud.dni(),solicitud.nombres(),solicitud.apellidos(),solicitud.crear());
  }

  public List<Fila> listar(Integer anio,String dni,String nombres,String apellidos,Firmante firmante,int pagina) {
    if (pagina<0 || (anio!=null && (anio<1900 || anio>9998))) throw new IllegalArgumentException("Filtros inválidos");
    StringBuilder sql=new StringBuilder("SELECT * FROM doc_certificado_trabajo WHERE descartado_en IS NULL");
    List<Object> args=new ArrayList<>();
    if(anio!=null) {
      sql.append(" AND emision>=? AND emision<?");
      args.add(LocalDate.of(anio,1,1)); args.add(LocalDate.of(anio+1,1,1));
    }
    if (dni!=null && !dni.isBlank()) { sql.append(" AND strpos(dni,?)>0"); args.add(dni.strip()); }
    filtrarNombre(sql,args,"nombres",nombres);
    filtrarNombre(sql,args,"apellidos",apellidos);
    if (firmante!=null) { sql.append(" AND firmante=?"); args.add(firmante.name()); }
    sql.append(" ORDER BY emision DESC,emitido_en DESC,id LIMIT 16 OFFSET ?");
    args.add(15L*pagina);
    return db.query(sql.toString(),FILA,args.toArray());
  }

  private static void filtrarNombre(StringBuilder sql,List<Object> args,String campo,String filtro) {
    if (filtro==null || filtro.isBlank()) return;
    sql.append(" AND strpos(translate(lower(").append(campo)
        .append("),'áéíóúüñ','aeiouun'),?)>0");
    args.add(ImportacionTalleres.clave(filtro));
  }

  @Transactional
  public Fila publicar(UUID id,String actor) {
    pdf(id,null);
    db.update("""
        UPDATE doc_certificado_trabajo SET publicado_en=now(),publicado_por=?
        WHERE id=? AND publicado_en IS NULL AND descartado_en IS NULL
        """,actor,id);
    return fila(id);
  }

  @Transactional
  public void descartar(UUID id,String actor) {
    if (db.update("""
        UPDATE doc_certificado_trabajo SET persona_id=NULL,descartado_en=now(),descartado_por=?
        WHERE id=? AND publicado_en IS NULL AND descartado_en IS NULL
        """,actor,id)==1) return;
    fila(id);
    throw new ResponseStatusException(HttpStatus.CONFLICT,"Los certificados publicados se conservan y bloquean la eliminación");
  }

  public List<Documento> propios(UUID persona) {
    return db.query("""
      SELECT id,emision FROM doc_certificado_trabajo WHERE persona_id=? AND publicado_en IS NOT NULL
      ORDER BY emision DESC,publicado_en DESC,id
      """,(r,n)->new Documento(r.getObject(1,UUID.class),"CERTIFICADO_TRABAJO","Certificado de trabajo",
          r.getObject(2,LocalDate.class)),persona);
  }

  public byte[] pdf(UUID id,UUID titular) {
    var dato=db.query("""
        SELECT huella_pdf,bytes_pdf FROM doc_certificado_trabajo
        WHERE id=? AND descartado_en IS NULL AND (CAST(? AS UUID) IS NULL OR (persona_id=? AND publicado_en IS NOT NULL))
        """,(r,n)->new Archivo(r.getString(1),r.getInt(2)),id,titular,titular)
        .stream().findFirst().orElseThrow(CertificadosTrabajo::ausente);
    byte[] bytes=leer(clave(id),MAX_PDF);
    if (bytes.length!=dato.bytes() || !CertificadoTallerPdf.huella(bytes).equals(dato.huella()))
      throw new ResponseStatusException(HttpStatus.SERVICE_UNAVAILABLE,"El PDF no supera la comprobación de integridad");
    return bytes;
  }

  private Persona persona(Entrada e,String actor) {
    var coincidencias=db.query("""
      SELECT p.id,p.nombres,p.apellidos FROM per_documentos d JOIN per_personas p ON p.id=d.persona_id
      WHERE d.tipo_codigo='DNI' AND d.pais_emisor='PE' AND d.numero_normalizado=? AND d.periodo @> now()
      FOR UPDATE OF p
      """,PERSONA,e.dni());
    if (coincidencias.size()>1) throw new RevisarIdentidad("Hay más de una ficha para el DNI. Revisa Personas.",
        coincidencias.stream().map(p -> candidata(p,e.dni(),"DNI ambiguo",false)).toList());
    Persona persona;
    if (coincidencias.isEmpty()) {
      var historicas=db.query("""
          SELECT DISTINCT p.id,p.nombres,p.apellidos FROM per_personas p JOIN per_documentos d ON d.persona_id=p.id
          WHERE d.tipo_codigo='DNI' AND d.pais_emisor='PE' AND d.numero_normalizado=?
          """,PERSONA,e.dni());
      if (!historicas.isEmpty()) throw new RevisarIdentidad("El DNI está en el historial. Regularízalo en Personas.",
          historicas.stream().map(p -> candidata(p,e.dni(),"DNI sin vigencia",false)).toList());
      var sugeridas=db.query("""
          SELECT p.id,p.nombres,p.apellidos, (SELECT d.numero_normalizado FROM per_documentos d
            WHERE d.persona_id=p.id AND d.principal AND d.periodo @> now() LIMIT 1) AS documento
          FROM per_personas p ORDER BY p.id
          """,(r,n)->candidata(PERSONA.mapRow(r,n),r.getString("documento"),"Nombre coincidente o similar",false))
          .stream().filter(p -> nombreCompleto(e).equals(palabras(p.nombres()+" "+p.apellidos()))
              || ImportacionTalleres.comparar(e.nombres()+" "+e.apellidos(),p.nombres(),p.apellidos()).puntuacion()>0)
          .limit(8).toList();
      if (!sugeridas.isEmpty()) throw new RevisarIdentidad(
          "Hay fichas por nombre. Comprueba el DNI en Personas antes de emitir.",sugeridas);
      if (e.confirmacion()!=null) throw new RevisarIdentidad("La ficha dejó de coincidir con el DNI. Revisa los datos.",List.of());
      persona=new Persona(UUID.randomUUID(),e.nombres().strip(),e.apellidos().strip());
      db.update("INSERT INTO per_personas(id,nombres,apellidos) VALUES (?,?,?)",persona.id(),persona.nombres(),persona.apellidos());
      db.update("""
        INSERT INTO per_documentos(id,persona_id,tipo_codigo,pais_emisor,numero,numero_normalizado,principal)
        VALUES (?,?,'DNI','PE',?,?,true)
        """,UUID.randomUUID(),persona.id(),e.dni(),e.dni());
    } else {
      persona=coincidencias.getFirst();
      var confirmada=e.confirmacion();
      boolean mismaFicha=confirmada!=null && persona.id().equals(confirmada.id())
          && persona.nombres().equals(confirmada.nombres()) && persona.apellidos().equals(confirmada.apellidos());
      if ((!coincide(e,persona) && !mismaFicha) || (confirmada!=null && !mismaFicha))
        throw new RevisarIdentidad("Confirma la identidad de la ficha vinculada al DNI.",
            List.of(candidata(persona,e.dni(),"DNI vigente",true)));
      if (persona.apellidos().isBlank()) persona=separarNombreDeclarado(e,persona);
    }
    if (db.update("""
        INSERT INTO per_condiciones(id,persona_id,tipo,origen_laboral)
        SELECT ?,?,'DOCENTE',true WHERE NOT EXISTS
          (SELECT 1 FROM per_condiciones WHERE persona_id=? AND tipo='DOCENTE' AND periodo @> now())
        """,UUID.randomUUID(),persona.id(),persona.id())==1) {
      db.update("INSERT INTO per_eventos(id,persona_id,recurso_id,accion,actor_sub) VALUES (?,?,?,'DOCENTE_POR_CERTIFICADO_TRABAJO',?)",
          UUID.randomUUID(),persona.id(),e.id(),actor);
    }
    return persona;
  }

  private static boolean coincide(Entrada e,Persona p) {
    if (p.apellidos().isBlank()) return ImportacionTalleres.clave(p.nombres())
        .equals(ImportacionTalleres.clave(e.nombres()+" "+e.apellidos()));
    return palabras(p.nombres()).equals(palabras(e.nombres())) && palabras(p.apellidos()).equals(palabras(e.apellidos()));
  }

  private static Persona separarNombreDeclarado(Entrada e,Persona p) {
    var partes=p.nombres().strip().split("(?U)\\s+");
    for (int i=1;i<partes.length;i++) {
      String nombres=String.join(" ",java.util.Arrays.copyOfRange(partes,0,i));
      String apellidos=String.join(" ",java.util.Arrays.copyOfRange(partes,i,partes.length));
      if (ImportacionTalleres.varianteMinima(e.nombres(),nombres)
          && ImportacionTalleres.varianteMinima(e.apellidos(),apellidos))
        return new Persona(p.id(),nombres,apellidos);
    }
    throw new RevisarIdentidad("Introduce el nombre declarado de la ficha, separado en nombres y apellidos.",
        List.of(candidata(p,e.dni(),"Nombre completo sin separación en Personas",false)));
  }
  private static List<String> nombreCompleto(Entrada e) { return palabras(e.nombres()+" "+e.apellidos()); }
  private static List<String> palabras(String texto) { return ImportacionTalleres.palabrasNombre(texto); }
  private static Candidata candidata(Persona p,String documento,String motivo,boolean confirmable) {
    return new Candidata(p.id(),p.nombres(),p.apellidos(),documento,motivo,confirmable);
  }

  private void bloquear(String valor) {
    db.query("SELECT pg_advisory_xact_lock(hashtext(?))",r -> {}, "certificado-trabajo:"+valor);
  }

  private byte[] generar(Entrada e,Persona p) {
    var datos=new CertificadoTrabajoPdf.Datos(p.nombres(),p.apellidos(),e.dni(),e.genero()==Genero.FEMENINO,
        e.cargo(),e.inicio().atDay(1),e.fin().atDay(1),e.emision(),e.firmante().nombre);
    try {
      var recursos=new CertificadoTrabajoPdf.Modelo(leer("recursos/"+e.firmante().name()+".png",MAX_RECURSO),
          leer("recursos/timesbd.ttf",MAX_RECURSO),leer("recursos/arial.ttf",MAX_RECURSO),
          leer("recursos/arialbd.ttf",MAX_RECURSO),leer("recursos/ariali.ttf",MAX_RECURSO));
      byte[] bytes=CertificadoTrabajoPdf.generar(datos,recursos);
      if (bytes.length>MAX_PDF) throw new IOException();
      return bytes;
    } catch (IOException error) {
      throw new ResponseStatusException(HttpStatus.UNPROCESSABLE_ENTITY,"No se pudo componer el certificado con los recursos configurados");
    }
  }

  private byte[] leer(String clave,int maximo) {
    try {
      byte[] bytes=almacen.leer(BUCKET,clave,maximo);
      if (bytes.length>0 && bytes.length<=maximo) return bytes;
    } catch (IOException | SdkException error) {
      // El recurso permanece privado.
    }
    throw new ResponseStatusException(HttpStatus.SERVICE_UNAVAILABLE,"No se pudo leer el recurso privado del certificado");
  }

  private static void validar(Entrada e) {
    if (e==null || e.id()==null || !nombreValido(e.nombres()) || !nombreValido(e.apellidos())
        || e.dni()==null || !e.dni().matches("[0-9]{8}") || e.genero()==null || e.cargo()==null || !CARGOS.contains(e.cargo())
        || e.inicio()==null || e.fin()==null || e.fin().isBefore(e.inicio()) || e.emision()==null
        || e.inicio().getYear()<1900 || e.fin().getYear()>9998 || e.emision().getYear()<1900
        || e.emision().getYear()>9998 || e.firmante()==null || e.tieneCuenta()==null)
      throw new IllegalArgumentException("Completa los datos del certificado y revisa el periodo laboral");
  }
  private static boolean nombreValido(String texto) {
    return texto!=null && texto.length()<=200 && texto.codePoints().anyMatch(Character::isLetter)
        && texto.codePoints().noneMatch(Character::isISOControl);
  }
  private Fila fila(UUID id) {
    return db.query("SELECT * FROM doc_certificado_trabajo WHERE id=? AND descartado_en IS NULL",FILA,id)
        .stream().findFirst().orElseThrow(CertificadosTrabajo::ausente);
  }
  private static String clave(UUID id) { return "emitidos/"+id+".pdf"; }
  private static ResponseStatusException ausente() { return new ResponseStatusException(HttpStatus.NOT_FOUND); }
}
