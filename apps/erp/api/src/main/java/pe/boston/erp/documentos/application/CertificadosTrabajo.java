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
                        UUID personaId) {}
  public record Identidad(UUID personaId,String nombres,String apellidos) {}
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
        .filter(f -> coincide(e,f) || (e.personaId()!=null && Boolean.TRUE.equals(db.queryForObject("""
            SELECT EXISTS (SELECT 1 FROM doc_certificado_trabajo WHERE id=? AND persona_id=?)
            """,Boolean.class,f.id(),e.personaId()))));
    if (previo.isPresent()) return previo.get();
    if (Boolean.TRUE.equals(db.queryForObject("SELECT EXISTS(SELECT 1 FROM doc_certificado_trabajo WHERE id=?)",
        Boolean.class,e.id()))) throw new ResponseStatusException(HttpStatus.CONFLICT,"El identificador de emisión ya está en uso");
    bloquear("dni:"+e.dni());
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

  @Transactional(readOnly=true)
  public Identidad consultarIdentidad(String dni) {
    validarDni(dni);
    Persona persona=buscarPorDni(dni,false);
    if (persona==null) return new Identidad(null,null,null);
    Persona oficial=nombreParaCertificado(persona);
    return new Identidad(oficial.id(),oficial.nombres(),oficial.apellidos());
  }

  private Persona buscarPorDni(String dni,boolean bloquearFicha) {
    var vigentes=db.query("""
      SELECT p.id,p.nombres,p.apellidos FROM per_documentos d JOIN per_personas p ON p.id=d.persona_id
      WHERE d.tipo_codigo='DNI' AND d.pais_emisor='PE' AND d.numero_normalizado=? AND d.periodo @> now()
      """+(bloquearFicha?" FOR UPDATE OF d,p":""),PERSONA,dni);
    if (vigentes.size()>1) throw conflicto("Hay más de una ficha para el DNI. Revisa Personas.");
    if (!vigentes.isEmpty()) return vigentes.getFirst();
    if (Boolean.TRUE.equals(db.queryForObject("""
      SELECT EXISTS (SELECT 1 FROM per_documentos WHERE tipo_codigo='DNI'
        AND pais_emisor='PE' AND numero_normalizado=?)
      """,Boolean.class,dni)))
      throw conflicto("El DNI está en el historial. Regularízalo en Personas.");
    return null;
  }

  private Persona persona(Entrada e,String actor) {
    Persona persona=buscarPorDni(e.dni(),true);
    if (e.personaId()!=null && (persona==null || !e.personaId().equals(persona.id())))
      throw conflicto("La ficha vinculada al DNI cambió. Vuelve a consultar el DNI.");
    if (persona==null) {
      if (!nombreValido(e.nombres()) || !nombreValido(e.apellidos()))
        throw new IllegalArgumentException("Completa los nombres y apellidos de la nueva persona.");
      var nombre=palabras(e.nombres()+" "+e.apellidos());
      bloquear("nombre:"+nombre);
      boolean sugerida=db.query("SELECT id,nombres,apellidos FROM per_personas",PERSONA).stream()
          .anyMatch(p -> nombre.equals(palabras(p.nombres()+" "+p.apellidos()))
              || ImportacionTalleres.comparar(e.nombres()+" "+e.apellidos(),p.nombres(),p.apellidos()).puntuacion()>0);
      if (sugerida) throw conflicto("Hay una ficha con nombre coincidente o similar. Comprueba el DNI en Personas.");
      persona=new Persona(UUID.randomUUID(),e.nombres().strip(),e.apellidos().strip());
      db.update("INSERT INTO per_personas(id,nombres,apellidos) VALUES (?,?,?)",persona.id(),persona.nombres(),persona.apellidos());
      db.update("""
        INSERT INTO per_documentos(id,persona_id,tipo_codigo,pais_emisor,numero,numero_normalizado,principal)
        VALUES (?,?,'DNI','PE',?,?,true)
        """,UUID.randomUUID(),persona.id(),e.dni(),e.dni());
    } else {
      persona=nombreParaCertificado(persona);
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

  private static final java.util.Set<String> PARTICULAS_APELLIDO=java.util.Set.of(
      "de","del","la","las","los","y","da","das","do","dos","van","von");

  private Persona nombreParaCertificado(Persona persona) {
    if (!persona.apellidos().isBlank()) return persona;
    var partes=persona.nombres().strip().split("(?U)\\s+");
    if (partes.length<2) throw conflicto("La ficha no contiene nombres y apellidos completos. Revisa Personas.");
    var anteriores=db.query("""
      SELECT DISTINCT persona_id,nombres,apellidos FROM doc_certificado_trabajo
      WHERE persona_id=? AND descartado_en IS NULL
      """,PERSONA,persona.id()).stream()
        .filter(p -> ImportacionTalleres.clave(p.nombres()+" "+p.apellidos())
            .equals(ImportacionTalleres.clave(persona.nombres())))
        .map(p -> p.nombres().strip().split("(?U)\\s+").length)
        .filter(inicio -> inicio<partes.length).distinct()
        .toList();
    if (anteriores.size()>1) throw conflicto("La ficha contiene separaciones distintas del nombre. Revisa Personas.");
    int inicio=partes.length-1;
    if (!anteriores.isEmpty()) {
      inicio=anteriores.getFirst();
    } else {
      while (inicio>1 && esParticula(partes[inicio-1])) inicio--;
      if (inicio>1) {
        inicio--;
        while (inicio>1 && esParticula(partes[inicio-1])) inicio--;
      }
    }
    return new Persona(persona.id(),
        String.join(" ",java.util.Arrays.copyOfRange(partes,0,inicio)),
        String.join(" ",java.util.Arrays.copyOfRange(partes,inicio,partes.length)));
  }

  private static boolean esParticula(String palabra) {
    return PARTICULAS_APELLIDO.contains(ImportacionTalleres.clave(palabra));
  }

  private static boolean coincide(Entrada e,Fila fila) {
    return palabras(fila.nombres()).equals(palabras(e.nombres()))
        && palabras(fila.apellidos()).equals(palabras(e.apellidos()));
  }

  private static List<String> palabras(String texto) { return ImportacionTalleres.palabrasNombre(texto); }
  private static ResponseStatusException conflicto(String mensaje) {
    return new ResponseStatusException(HttpStatus.CONFLICT,mensaje);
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
    if (e==null || e.id()==null || e.genero()==null || e.cargo()==null || !CARGOS.contains(e.cargo())
        || e.inicio()==null || e.fin()==null || e.fin().isBefore(e.inicio()) || e.emision()==null
        || e.inicio().getYear()<1900 || e.fin().getYear()>9998 || e.emision().getYear()<1900
        || e.emision().getYear()>9998 || e.firmante()==null || e.tieneCuenta()==null)
      throw new IllegalArgumentException("Completa los datos del certificado y revisa el periodo laboral");
    validarDni(e.dni());
  }
  private static void validarDni(String dni) {
    if (dni==null || !dni.matches("[0-9]{8}")) throw new IllegalArgumentException("El DNI debe tener ocho dígitos.");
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
