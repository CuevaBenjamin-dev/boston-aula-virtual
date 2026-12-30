
package pe.boston.erp.documentos.application;

import java.io.IOException;
import java.io.InputStream;
import java.time.OffsetDateTime;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import org.springframework.http.HttpStatus;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.jdbc.core.RowMapper;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Isolation;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.transaction.support.TransactionSynchronization;
import org.springframework.transaction.support.TransactionSynchronizationManager;
import org.springframework.web.server.ResponseStatusException;
import pe.boston.erp.documentos.domain.CertificadoTallerPdf;
import pe.boston.erp.documentos.domain.ImportacionTalleres;
import pe.boston.erp.documentos.domain.PngDocumental;
import pe.boston.erp.documentos.infrastructure.AlmacenDocumentosPrivados;
import pe.boston.erp.plataforma.BusquedaTexto;
import software.amazon.awssdk.core.exception.SdkException;

@Service
public class CertificadosTaller {
  public record Taller(UUID id,String nombre,List<String> niveles) {}
  public record Matricula(UUID id,UUID estudiante,String nombres,String apellidos,String documento,String nivel,int grado,String seccion) {
    public String nombre() { return nombres+" "+apellidos; }
  }
  public record Evidencia(UUID matricula,List<String> motivos) {}
  public record RevisionFila(int fila,String nombre,String nivel,Integer grado,String seccion,String taller,
      Matricula matricula,List<Matricula> candidatos,UUID tallerId,String error,boolean porRevisar,List<Evidencia> evidencias) {}
  public record Certificado(UUID id,UUID matricula,UUID tallerId,String estudiante,String taller,String nivel,int grado,
      String seccion,int anio,int revision,String estado,UUID edicion,UUID publicada,String motivo) {}
  public record Edicion(UUID id,int numero,String estudiante,String taller,OffsetDateTime emitidaEn,
      OffsetDateTime publicadaEn,String motivo) {}
  public record Propio(UUID id,String taller,int anio,int numero,OffsetDateTime publicadaEn) {}
  public record Resumen(long certificados,long pendientes,long entregados) {}
  public record Filtros(UUID taller,String nivel,Integer grado,String seccion) {}
  public record Pagina(List<Certificado> filas,long total,long pagina,int limite) {}
  public record Seccion(String nivel,int grado,String seccion) {}
  public record OpcionTaller(UUID id,String nombre) {}
  public static final class CertificadoDuplicado extends ResponseStatusException {
    public CertificadoDuplicado() {
      super(HttpStatus.CONFLICT,"Ya existe un certificado para ese estudiante, taller y periodo.");
    }
  }
  private record Plantilla(UUID id,int modeloBytes,String modeloHuella,int firmaBytes,String firmaHuella) {}
  private record Objeto(UUID id,int bytes,String huella) {}
  private record Clave(UUID estudiante,UUID taller) {}

  private static final String BUCKET="bbs-talleres-privado";
  private static final String MATRICULAS="""
      SELECT m.id,p.id persona,p.nombres,p.apellidos,coalesce(d.numero_normalizado,'') documento,
        s.nivel,s.grado,s.nombre seccion
      FROM mat_matriculas m JOIN per_personas p ON p.id=m.persona_id JOIN ofe_secciones s ON s.id=m.seccion_id
      LEFT JOIN LATERAL (SELECT numero_normalizado FROM per_documentos
          WHERE persona_id=p.id AND vigente_hasta IS NULL AND principal LIMIT 1) d ON true
      WHERE m.anio=? AND m.estado IN ('VIGENTE','FINALIZADA')
      """;
  private static final RowMapper<Matricula> MATRICULA=(r,n)->new Matricula(
      r.getObject("id",UUID.class),r.getObject("persona",UUID.class),r.getString("nombres"),r.getString("apellidos"),
      r.getString("documento"),r.getString("nivel"),r.getInt("grado"),r.getString("seccion"));
  private static final String CERTIFICADOS="""
      SELECT c.id,c.matricula_id,c.taller_id,c.anio,c.revision,c.edicion_publicada,c.motivo_revision,
        p.nombres||' '||p.apellidos estudiante,t.nombre taller,s.nivel,s.grado,s.nombre seccion,e.id edicion,
        CASE WHEN e.id IS NULL THEN 'BORRADOR' WHEN e.id=c.edicion_publicada THEN 'PUBLICADO' ELSE 'EMITIDO' END estado
      FROM doc_certificados_taller c JOIN doc_talleres t ON t.id=c.taller_id JOIN per_personas p ON p.id=c.estudiante_id
      JOIN mat_matriculas m ON m.id=c.matricula_id JOIN ofe_secciones s ON s.id=m.seccion_id
      LEFT JOIN doc_certificado_ediciones e ON e.certificado_id=c.id AND e.numero=c.revision
      """;
  private static final RowMapper<Certificado> CERTIFICADO=(r,n)->new Certificado(r.getObject("id",UUID.class),
      r.getObject("matricula_id",UUID.class),r.getObject("taller_id",UUID.class),r.getString("estudiante"),
      r.getString("taller"),r.getString("nivel"),r.getInt("grado"),r.getString("seccion"),r.getInt("anio"),
      r.getInt("revision"),r.getString("estado"),r.getObject("edicion",UUID.class),r.getObject("edicion_publicada",UUID.class),
      r.getString("motivo_revision"));
  private static final int LIMITE_PAGINA=15;
  private static final String VISIBLES=" WHERE c.anio=? AND c.retirado_en IS NULL AND (e.id IS NOT NULL OR c.edicion_publicada IS NOT NULL)";
  private final JdbcTemplate db;
  private final AlmacenDocumentosPrivados almacen;

  public CertificadosTaller(JdbcTemplate db,AlmacenDocumentosPrivados almacen) {
    this.db=db;
    this.almacen=almacen;
  }

  public List<Integer> periodos() {
    return db.queryForList("SELECT anio FROM ofe_anios ORDER BY anio DESC",Integer.class);
  }

  public List<Taller> talleres(int anio) {
    return db.query("""
        SELECT t.id,t.nombre,array_agg(a.nivel ORDER BY a.nivel)
        FROM doc_talleres t JOIN doc_talleres_ambitos a ON a.taller_id=t.id
        WHERE a.anio=? GROUP BY t.id ORDER BY t.clave
        """,(r,n)->new Taller(r.getObject(1,UUID.class),r.getString(2),List.of((String[])r.getArray(3).getArray())),anio);
  }

  public List<Matricula> buscar(int anio,String texto,String nivel) {
    if (nivel!=null && !List.of("PRIMARIA","SECUNDARIA").contains(nivel))
      throw invalido("Selecciona un nivel válido.");
    return consultarMatriculas(anio,nivel,null,null,texto);
  }

  public List<Matricula> matriculasAula(int anio,String nivel,int grado,String seccion,String texto) {
    if (!List.of("PRIMARIA","SECUNDARIA").contains(nivel) || grado<1
        || grado>("PRIMARIA".equals(nivel)?6:5) || (seccion!=null && !seccion.matches("[A-Z0-9]{1,6}")))
      throw invalido("Selecciona filtros académicos válidos.");
    return consultarMatriculas(anio,nivel,grado,seccion,texto);
  }

  private List<Matricula> consultarMatriculas(int anio,String nivel,Integer grado,String seccion,String texto) {
    var sql=new StringBuilder(MATRICULAS);
    var args=new ArrayList<Object>(List.of(anio));
    agregarFiltro(sql,args,"s.nivel",nivel);
    agregarFiltro(sql,args,"s.grado",grado);
    agregarFiltro(sql,args,"s.nombre",seccion);
    if (texto!=null) {
      String clave=ImportacionTalleres.clave(texto);
      if (clave.length()<2 || clave.length()>150) return List.of();
      String nombre=BusquedaTexto.sql("p.nombres||' '||p.apellidos");
      sql.append(" AND (strpos(coalesce(d.numero_normalizado,''),?)>0 OR p.id::text=? OR m.id::text=?"
          +" OR EXISTS(SELECT 1 FROM doc_siagie_estudiantes h WHERE h.persona_id=p.id AND h.codigo_siagie=?) OR (true");
      args.addAll(List.of(clave,clave,clave,clave));
      for (String termino:clave.split(" ")) {
        sql.append(" AND strpos(").append(nombre).append(",?)>0");
        args.add(termino);
      }
      sql.append("))");
    }
    sql.append(" ORDER BY p.apellidos,p.nombres,m.id");
    if (grado==null) sql.append(" LIMIT 25");
    return db.query(sql.toString(),MATRICULA,args.toArray());
  }

  @Transactional(readOnly=true,isolation=Isolation.REPEATABLE_READ)
  public List<RevisionFila> revisar(int anio,InputStream archivo) {
    var filas=ImportacionTalleres.leer(archivo);
    var matriculas=new java.util.LinkedHashMap<List<String>,List<Matricula>>();
    for (var matricula:db.query(MATRICULAS+" ORDER BY p.apellidos,p.nombres,m.id",MATRICULA,anio)) {
      var palabras=ImportacionTalleres.palabrasNombre(matricula.nombre());
      matriculas.computeIfAbsent(palabras,k->new ArrayList<>()).add(matricula);
    }
    var sinExacta=new HashSet<List<String>>();
    for (var fila:filas) {
      if (fila.error()!=null) continue;
      var palabras=ImportacionTalleres.palabrasNombre(fila.nombre());
      if (!matriculas.containsKey(palabras)) sinExacta.add(palabras);
    }
    var conocidos=sinExacta.isEmpty()?java.util.Set.<List<String>>of():nombresDeEstudiantes(sinExacta);
    var sugerencias=new HashMap<String,List<Sugerencia>>();
    var revision=new RevisionImportacion(anio);
    var resultado=new ArrayList<RevisionFila>();
    for (var fila:filas) {
      var palabras=ImportacionTalleres.palabrasNombre(fila.nombre());
      var exactas=matriculas.getOrDefault(palabras,List.of());
      Matricula elegida=fila.error()==null && exactas.size()==1?exactas.getFirst():null;
      List<Matricula> candidatos=exactas;
      String error=fila.error();
      if (error==null && exactas.isEmpty()) {
        if (conocidos.contains(palabras)) error="El estudiante no tiene una matrícula elegible en el periodo seleccionado.";
        else {
          candidatos=sugerencias.computeIfAbsent(fila.nombre(),nombre->sugerirMatriculas(nombre,matriculas))
              .stream().map(Sugerencia::matricula).toList();
          error=candidatos.isEmpty()?"Estudiante no encontrado.":"Estudiante no encontrado. Revisa las sugerencias.";
        }
      } else if (error==null && exactas.size()>1) {
        error="Coincidencia ambigua: hay varias matrículas con ese nombre en el periodo.";
      }
      var talleresFila=fila.talleres().isEmpty()?List.of(""):fila.talleres();
      boolean porRevisar=fila.error()==null && elegida==null;
      var evidencias=porRevisar?candidatos.stream().map(m->new Evidencia(m.id(),
          ImportacionTalleres.comparar(fila.nombre(),m.nombres(),m.apellidos()).evidencias())).toList():List.<Evidencia>of();
      resultado.addAll(revision.validar(fila.numero(),fila.nombre(),talleresFila,elegida,candidatos,error,porRevisar,evidencias));
    }
    return resultado;
  }

  @Transactional(readOnly=true,isolation=Isolation.REPEATABLE_READ)
  public List<RevisionFila> corregirImportacion(int anio,int fila,UUID idMatricula,List<String> talleresFila) {
    if (fila<2 || fila>501 || idMatricula==null || talleresFila==null || talleresFila.isEmpty()
        || talleresFila.size()>1000 || talleresFila.stream().anyMatch(t->t==null || t.length()>1500))
      throw invalido("La fila de importación no es válida.");
    var candidatas=db.query(MATRICULAS+" AND m.id=?",MATRICULA,anio,idMatricula);
    if (candidatas.isEmpty())
      throw invalido("La matrícula elegida no es elegible en el periodo seleccionado.");
    var matricula=candidatas.getFirst();
    return new RevisionImportacion(anio).validar(fila,matricula.nombre(),talleresFila,matricula,List.of(matricula),null,false,List.of());
  }

  private record Sugerencia(Matricula matricula,int puntuacion) {}

  private static List<Sugerencia> sugerirMatriculas(String nombre,Map<List<String>,List<Matricula>> matriculas) {
    return matriculas.values().stream().flatMap(List::stream)
        .map(m->new Sugerencia(m,ImportacionTalleres.comparar(nombre,m.nombres(),m.apellidos()).puntuacion()))
        .filter(s->s.puntuacion()>0)
        .sorted(java.util.Comparator.comparingInt(Sugerencia::puntuacion).reversed())
        .limit(8).toList();
  }

  private java.util.Set<List<String>> nombresDeEstudiantes(java.util.Set<List<String>> buscados) {
    var nombres=new HashSet<List<String>>();
    db.query("""
        SELECT p.nombres,p.apellidos FROM per_personas p
        WHERE EXISTS(SELECT 1 FROM per_condiciones c WHERE c.persona_id=p.id AND c.tipo='ESTUDIANTE')
           OR EXISTS(SELECT 1 FROM mat_matriculas m WHERE m.persona_id=p.id)
        """,r->{
          var palabras=ImportacionTalleres.palabrasNombre(r.getString(1)+" "+r.getString(2));
          if (buscados.contains(palabras)) nombres.add(palabras);
        });
    return nombres;
  }

  private final class RevisionImportacion {
    private final Map<String,Taller> catalogo=new HashMap<>();
    private final java.util.Set<String> talleresRegistrados;
    private final java.util.Set<Clave> existentes;
    private final java.util.Set<Clave> vistos=new HashSet<>();

    private RevisionImportacion(int anio) {
      talleres(anio).forEach(t->catalogo.put(ImportacionTalleres.clave(t.nombre()),t));
      talleresRegistrados=new HashSet<>(db.queryForList("SELECT nombre FROM doc_talleres",String.class)
          .stream().map(ImportacionTalleres::clave).toList());
      existentes=new HashSet<>(db.query("""
          SELECT estudiante_id,taller_id FROM doc_certificados_taller WHERE anio=? AND retirado_en IS NULL
          """,(r,n)->new Clave(r.getObject(1,UUID.class),r.getObject(2,UUID.class)),anio));
    }

    private List<RevisionFila> validar(int fila,String nombre,List<String> talleresFila,Matricula matricula,
        List<Matricula> candidatos,String diagnostico,boolean porRevisar,List<Evidencia> evidencias) {
      var resultado=new ArrayList<RevisionFila>();
      for (String nombreTaller:talleresFila) {
        String claveTaller=ImportacionTalleres.clave(nombreTaller);
        var taller=catalogo.get(claveTaller);
        boolean compatible=taller!=null && (matricula==null || taller.niveles().contains(matricula.nivel()));
        String error=diagnostico;
        if (error==null && claveTaller.isEmpty()) error="Indica un taller.";
        if (error==null && taller==null) error=talleresRegistrados.contains(claveTaller)
            ? "El taller no está autorizado para el periodo seleccionado." : "Taller inexistente.";
        if (error==null && !compatible) error="El taller no está autorizado para el nivel de la matrícula.";
        if (error==null) {
          var clave=new Clave(matricula.estudiante(),taller.id());
          if (existentes.contains(clave)) error="Ya existe un certificado para el estudiante, taller y periodo.";
          else if (!vistos.add(clave)) error="Esta inscripción se repite en el Excel.";
        }
        resultado.add(new RevisionFila(fila,nombre,matricula==null?null:matricula.nivel(),
            matricula==null?null:matricula.grado(),matricula==null?null:matricula.seccion(),
            nombreTaller,matricula,candidatos,compatible?taller.id():null,error,porRevisar,evidencias));
      }
      return resultado;
    }
  }

  public List<Seccion> secciones(int anio) {
    return db.query("SELECT nivel,grado,nombre FROM ofe_secciones WHERE anio=? ORDER BY nivel,grado,nombre",
        (r,n)->new Seccion(r.getString(1),r.getInt(2),r.getString(3)),anio);
  }

  public List<OpcionTaller> talleresConsulta(int anio) {
    return db.query("""
        SELECT t.id,t.nombre FROM doc_talleres t
        WHERE EXISTS(SELECT 1 FROM doc_talleres_ambitos a WHERE a.taller_id=t.id AND a.anio=?)
           OR EXISTS(SELECT 1 FROM doc_certificados_taller c WHERE c.taller_id=t.id AND c.anio=? AND c.retirado_en IS NULL
              AND EXISTS(SELECT 1 FROM doc_certificado_ediciones e WHERE e.certificado_id=c.id))
        ORDER BY t.clave
        """,(r,n)->new OpcionTaller(r.getObject(1,UUID.class),r.getString(2)),anio,anio);
  }

  public Resumen resumen(int anio) {
    return db.queryForObject("""
        SELECT count(*),count(*) FILTER(WHERE c.edicion_publicada IS NULL),count(c.edicion_publicada)
        FROM doc_certificados_taller c
        LEFT JOIN doc_certificado_ediciones e ON e.certificado_id=c.id AND e.numero=c.revision
        """+VISIBLES,(r,n)->new Resumen(r.getLong(1),r.getLong(2),r.getLong(3)),anio);
  }

  @Transactional(readOnly=true,isolation=Isolation.REPEATABLE_READ)
  public Pagina certificados(int anio,Filtros filtros,int pagina) {
    if (pagina<1) throw invalido("La página solicitada no es válida.");
    var parametros=new ArrayList<Object>(List.of(anio));
    var condiciones=new StringBuilder(VISIBLES);
    agregarFiltro(condiciones,parametros,"c.taller_id",filtros.taller());
    agregarFiltro(condiciones,parametros,"s.nivel",filtros.nivel());
    agregarFiltro(condiciones,parametros,"s.grado",filtros.grado());
    agregarFiltro(condiciones,parametros,"s.nombre",filtros.seccion());
    if (parametros.size()==1) throw invalido("Selecciona al menos un filtro.");
    long total=db.queryForObject("SELECT count(*) FROM ("+CERTIFICADOS+condiciones+") coincidencias",Long.class,parametros.toArray());
    long visible=Math.min(pagina,Math.max(1,(total+LIMITE_PAGINA-1)/LIMITE_PAGINA));
    parametros.add((visible-1)*LIMITE_PAGINA);
    var filas=db.query(CERTIFICADOS+condiciones+" ORDER BY p.apellidos,p.nombres,c.id LIMIT 15 OFFSET ?",
        CERTIFICADO,parametros.toArray());
    return new Pagina(filas,total,visible,LIMITE_PAGINA);
  }

  private static void agregarFiltro(StringBuilder sql,List<Object> parametros,String columna,Object valor) {
    if (valor==null || valor instanceof String texto && texto.isBlank()) return;
    sql.append(" AND ").append(columna).append("=?");
    parametros.add(valor);
  }

  @Transactional
  public UUID crear(int anio,UUID matricula,UUID taller,String actor) {
    return registrar(anio,matricula,taller,actor,false).id();
  }

  @Transactional
  public Certificado crearListo(int anio,UUID matricula,UUID taller,String actor) {
    var registro=registrar(anio,matricula,taller,actor,true);
    emitir(registro.id(),registro.revision(),actor);
    return bloquear(registro.id());
  }

  private Certificado registrar(int anio,UUID matricula,UUID taller,String actor,boolean recuperar) {
    if (matricula==null || taller==null) throw new IllegalArgumentException("Selecciona matrícula y taller.");
    var encontrada=db.query(MATRICULAS+" AND m.id=?",MATRICULA,anio,matricula);
    if (encontrada.isEmpty()) throw invalido("La matrícula no corresponde a ese periodo.");
    exigirTaller(anio,encontrada.getFirst().nivel(),taller);
    var id=UUID.randomUUID();
    if (db.update("""
        INSERT INTO doc_certificados_taller(id,estudiante_id,matricula_id,taller_id,anio,creado_por)
        VALUES (?,?,?,?,?,?) ON CONFLICT(estudiante_id,taller_id,anio) WHERE retirado_en IS NULL DO NOTHING
        """,id,encontrada.getFirst().estudiante(),matricula,taller,anio,actor)>0) return bloquear(id);
    if (recuperar) {
      var previo=db.query(CERTIFICADOS+"""
          WHERE c.estudiante_id=? AND c.taller_id=? AND c.anio=? AND c.matricula_id=? AND c.retirado_en IS NULL
            AND NOT EXISTS(SELECT 1 FROM doc_certificado_ediciones usada WHERE usada.certificado_id=c.id)
          FOR UPDATE OF c
          """,CERTIFICADO,encontrada.getFirst().estudiante(),taller,anio,matricula);
      if (!previo.isEmpty()) return previo.getFirst();
    }
    throw new CertificadoDuplicado();
  }

  @Transactional
  public void eliminar(UUID id,String actor) {
    bloquear(id);
    db.update("UPDATE doc_certificados_taller SET retirado_en=now(),retirado_por=? WHERE id=?",actor,id);
  }

  public boolean plantillaDisponible(int anio) {
    return !plantillas(anio).isEmpty();
  }

  private void exigirTaller(int anio,String nivel,UUID taller) {
    if (!Boolean.TRUE.equals(db.queryForObject("""
        SELECT EXISTS(SELECT 1 FROM doc_talleres_ambitos WHERE anio=? AND nivel=? AND taller_id=?)
        """,Boolean.class,anio,nivel,taller)))
      throw invalido("El taller no está autorizado para ese nivel y periodo.");
  }

  @Transactional
  public void configurar(byte[] modelo,byte[] firma,String actor) {
    CertificadoTallerPdf.validarModelo(modelo);
    byte[] png=PngDocumental.preparar(firma);
    db.query("SELECT pg_advisory_xact_lock(hashtext('doc-certificados-taller-modelo'))",rs->{});
    UUID id=UUID.randomUUID();
    guardar("modelos/"+id+".pdf","application/pdf",modelo);
    guardar("firmas/"+id+".png","image/png",png);
    db.update("UPDATE doc_certificado_plantillas SET activa=false WHERE anio=? AND activa",CertificadoTallerPdf.ANIO_MODELO);
    db.update("""
        INSERT INTO doc_certificado_plantillas(id,anio,modelo_sha256,modelo_bytes,firma_sha256,firma_bytes,registrada_por,geometria)
        VALUES(?,?,?,?,?,?,?,2)
        """,id,CertificadoTallerPdf.ANIO_MODELO,CertificadoTallerPdf.huella(modelo),modelo.length,
        CertificadoTallerPdf.huella(png),png.length,actor);
  }

  @Transactional
  public UUID emitir(UUID id,int revision,String actor) {
    var c=bloquear(id);
    verificarRevision(c,revision);
    if (c.edicion()!=null) return c.edicion();
    var matricula=db.query(MATRICULAS+"""
        AND m.id=? AND m.persona_id=(SELECT estudiante_id FROM doc_certificados_taller WHERE id=?)
        """,MATRICULA,c.anio(),c.matricula(),id);
    if (matricula.isEmpty()) throw conflicto("La matrícula seleccionada ya no está disponible para emitir.");
    var vigente=matricula.getFirst();
    exigirTaller(c.anio(),vigente.nivel(),c.tallerId());
    var original=plantillas(c.anio());
    if (original.isEmpty()) throw conflicto("La emisión no está disponible para este periodo. Contacta con Dirección.");
    var p=original.getFirst();
    verificado("modelos/"+p.id()+".pdf",p.modeloBytes(),p.modeloHuella());
    byte[] firma=verificado("firmas/"+p.id()+".png",p.firmaBytes(),p.firmaHuella());
    byte[] bytes;
    try { bytes=CertificadoTallerPdf.generar(firma,vigente.nombre(),vigente.nivel(),vigente.grado(),vigente.seccion(),c.taller()); }
    catch (IOException error) { throw indisponible("No se pudo generar el PDF."); }
    var edicion=UUID.randomUUID();
    guardar(claveEdicion(edicion),"application/pdf",bytes);
    db.update("""
        INSERT INTO doc_certificado_ediciones(id,certificado_id,numero,plantilla_id,estudiante_nombre,taller_nombre,
          nivel,grado,seccion,bytes,sha256,emitida_por,motivo_revision,revisado_por,revision_en)
        SELECT ?,c.id,c.revision,?,?,?,?,?,?,?,?,?,c.motivo_revision,c.revisado_por,c.revision_en
        FROM doc_certificados_taller c WHERE c.id=?
        """,edicion,p.id(),vigente.nombre(),c.taller(),vigente.nivel(),vigente.grado(),vigente.seccion(),bytes.length,
        CertificadoTallerPdf.huella(bytes),actor,id);
    return edicion;
  }

  @Transactional
  public void publicar(UUID id,UUID edicion,String actor) {
    var c=bloquear(id);
    if (edicion==null || !edicion.equals(c.edicion())) throw conflicto("La edición ya no es la vigente para revisión.");
    if (edicion.equals(c.publicada())) return;
    pdfErp(id,edicion);
    db.update("UPDATE doc_certificado_ediciones SET publicada_por=?,publicada_en=now() WHERE id=?",actor,edicion);
    db.update("UPDATE doc_certificados_taller SET edicion_publicada=? WHERE id=?",edicion,id);
  }

  @Transactional
  public void corregir(UUID id,int revision,String motivo,String actor) {
    var c=bloquear(id);
    verificarRevision(c,revision);
    if (c.edicion()==null) throw conflicto("La revisión ya está preparada.");
    if (motivo==null || motivo.strip().isEmpty() || motivo.length()>500)
      throw invalido("Indica el motivo de la corrección (hasta 500 caracteres).");
    db.update("""
        UPDATE doc_certificados_taller SET revision=revision+1,motivo_revision=?,revisado_por=?,revision_en=now()
        WHERE id=?
        """,motivo.strip(),actor,id);
  }

  public List<Edicion> historial(UUID id) {
    return db.query("""
        SELECT id,numero,estudiante_nombre,taller_nombre,emitida_en,publicada_en,motivo_revision
        FROM doc_certificado_ediciones WHERE certificado_id=? ORDER BY numero DESC
        """,(r,n)->new Edicion(r.getObject(1,UUID.class),r.getInt(2),r.getString(3),r.getString(4),
        r.getObject(5,OffsetDateTime.class),r.getObject(6,OffsetDateTime.class),r.getString(7)),id);
  }

  public byte[] pdfErp(UUID id,UUID edicion) {
    return pdf("e.certificado_id=?",edicion,id);
  }

  public List<Propio> propios(UUID estudiante) {
    return db.query("""
        SELECT e.id,e.taller_nombre,c.anio,e.numero,e.publicada_en
        FROM doc_certificados_taller c JOIN doc_certificado_ediciones e ON e.id=c.edicion_publicada
        WHERE c.estudiante_id=? AND c.retirado_en IS NULL AND e.publicada_en IS NOT NULL ORDER BY e.publicada_en DESC,e.id
        """,(r,n)->new Propio(r.getObject(1,UUID.class),r.getString(2),r.getInt(3),r.getInt(4),
        r.getObject(5,OffsetDateTime.class)),estudiante);
  }

  public byte[] pdfPropio(UUID estudiante,UUID edicion) {
    return pdf("c.estudiante_id=? AND c.edicion_publicada=e.id AND e.publicada_en IS NOT NULL",edicion,estudiante);
  }

  private byte[] pdf(String filtro,UUID edicion,UUID referencia) {
    var datos=db.query("""
        SELECT e.id,e.bytes,e.sha256 FROM doc_certificado_ediciones e
        JOIN doc_certificados_taller c ON c.id=e.certificado_id WHERE e.id=? AND c.retirado_en IS NULL AND
        """+" ("+filtro+")",(r,n)->new Objeto(r.getObject(1,UUID.class),r.getInt(2),r.getString(3).strip()),edicion,referencia);
    if (datos.isEmpty()) throw new ResponseStatusException(HttpStatus.NOT_FOUND,"Certificado no disponible.");
    var o=datos.getFirst();
    return verificado(claveEdicion(o.id()),o.bytes(),o.huella());
  }

  private List<Plantilla> plantillas(int anio) {
    return db.query("SELECT id,modelo_bytes,modelo_sha256,firma_bytes,firma_sha256 FROM doc_certificado_plantillas WHERE anio=? AND activa AND geometria=2",
        (r,n)->new Plantilla(r.getObject(1,UUID.class),r.getInt(2),r.getString(3).strip(),r.getInt(4),r.getString(5).strip()),anio);
  }

  private Certificado bloquear(UUID id) {
    var datos=db.query(CERTIFICADOS+" WHERE c.id=? AND c.retirado_en IS NULL FOR UPDATE OF c",CERTIFICADO,id);
    if (datos.isEmpty()) throw new ResponseStatusException(HttpStatus.NOT_FOUND,"Certificado no disponible.");
    return datos.getFirst();
  }

  private static void verificarRevision(Certificado c,int revision) {
    if (c.revision()!=revision) throw conflicto("El certificado cambió. Actualiza y revisa la versión.");
  }

  private byte[] verificado(String clave,int longitud,String huella) {
    byte[] bytes=leerObjeto(clave,longitud);
    if (bytes.length!=longitud || !CertificadoTallerPdf.huella(bytes).equals(huella))
      throw indisponible("El archivo no coincide con la edición guardada.");
    return bytes;
  }

  private byte[] leerObjeto(String clave,int longitud) {
    try { return almacen.leer(BUCKET,clave,longitud); }
    catch (IOException | SdkException error) { throw indisponible("Almacenamiento privado temporalmente no disponible."); }
  }

  private void guardar(String clave,String tipo,byte[] bytes) {
    TransactionSynchronizationManager.registerSynchronization(new TransactionSynchronization() {
      @Override public void afterCompletion(int estado) {
        if (estado==STATUS_ROLLED_BACK) {
          try { almacen.descartarCarga(BUCKET,clave); }
          catch (SdkException ignored) { /* El objeto no tiene referencia consultable. */ }
        }
      }
    });
    try { almacen.guardar(BUCKET,clave,tipo,bytes); }
    catch (SdkException error) { throw indisponible("Almacenamiento privado temporalmente no disponible."); }
  }

  private static String claveEdicion(UUID edicion) { return "ediciones/"+edicion+".pdf"; }
  private static ResponseStatusException conflicto(String motivo) { return new ResponseStatusException(HttpStatus.CONFLICT,motivo); }
  private static ResponseStatusException invalido(String motivo) { return new ResponseStatusException(HttpStatus.BAD_REQUEST,motivo); }
  private static ResponseStatusException indisponible(String motivo) { return new ResponseStatusException(HttpStatus.SERVICE_UNAVAILABLE,motivo); }
}
