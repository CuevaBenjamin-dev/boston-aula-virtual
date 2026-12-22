package pe.boston.erp.documentos.application;

import static pe.boston.erp.documentos.application.RegistroFirmas.*;
import static pe.boston.erp.documentos.application.TutorFirmaSiagie.LIBRETA;

import java.io.IOException;
import java.time.LocalDate;
import java.time.Month;
import java.util.List;
import java.util.Locale;
import java.util.UUID;
import java.util.regex.Pattern;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.http.HttpStatus;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.jdbc.core.RowMapper;
import org.springframework.stereotype.Service;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.transaction.support.TransactionSynchronization;
import org.springframework.transaction.support.TransactionSynchronizationManager;
import org.springframework.transaction.support.TransactionTemplate;
import org.springframework.web.server.ResponseStatusException;
import pe.boston.erp.documentos.domain.DiagnosticoPdf;
import pe.boston.erp.documentos.domain.DiagnosticoPdf.Datos;
import pe.boston.erp.documentos.domain.DiagnosticoPdf.Resultado;
import pe.boston.erp.documentos.domain.DiagnosticoPdf.Zona;
import pe.boston.erp.documentos.domain.FirmadoSiagiePdf;
import pe.boston.erp.documentos.domain.FirmadoSiagiePdf.Ajuste;
import pe.boston.erp.documentos.infrastructure.OriginalesSiagie;
import software.amazon.awssdk.core.exception.SdkException;
import tools.jackson.databind.ObjectMapper;

@Service
public class ProcesamientoLibretas {
  public record Avance(int posicion,String estado,String motivo,AmbitoSiagie grupo,Edicion edicion) {}
  public record Grupo(AmbitoSiagie ambito,Integer esperados,int recibidos,int firmados,int publicados) {}
  public record Edicion(UUID id,int numero,boolean publicada,boolean vigente,String fecha) {}
  public record ConfirmarTutor(UUID tutoriaId,UUID versionId,String sustento) {}
  public record Correccion(Ajuste tutor,Ajuste direccion) {}
  private record Clave(UUID lote,int posicion) {}
  private record Trabajo(Clave clave,String actor,String modo,UUID declarado,boolean correcciones,
      String estado,String hash,String huella,Resultado pdf) {}
  private record Firmas(List<UsoFirmas.Uso> tutor,List<UsoFirmas.Uso> direccion) {
    List<UUID> ids() {
      return java.util.stream.Stream.concat(tutor.stream(),direccion.stream()).map(UsoFirmas.Uso::versionId).toList();
    }
  }
  private record Revision(int numero,UUID id,String hashOriginal,Correccion ajustes) {}
  private record Objeto(String hash,int bytes) {}
  private static final Pattern EMISION=Pattern.compile("(\\d{1,2}) de ([a-z]+) de (\\d{4})");
  private static final List<String> MESES=List.of("enero","febrero","marzo","abril","mayo","junio","julio",
      "agosto","septiembre","octubre","noviembre","diciembre");
  private static final String TRABAJO="""
      SELECT p.lote_id,p.posicion,l.actor_sub,l.modo_publicacion,l.grupo_declarado,l.correcciones,p.estado,
        a.sha256,a.huella_documental,a.diagnostico->'pdf' AS pdf
      FROM doc_siagie_proceso p JOIN doc_lotes_siagie l ON l.id=p.lote_id
      JOIN doc_archivos_siagie a ON (a.lote_id,a.posicion)=(p.lote_id,p.posicion)
      """;
  private final JdbcTemplate db;
  private final TransactionTemplate tx;
  private final IncorporacionSiagie incorporacion;
  private final TutorFirmaSiagie tutores;
  private final UsoFirmas uso;
  private final RegistroFirmas firmas;
  private final OriginalesSiagie s3;
  private final ObjectMapper json;
  private final FirmadoSiagiePdf pdf=new FirmadoSiagiePdf();
  private final RowMapper<Trabajo> trabajo;

  ProcesamientoLibretas(JdbcTemplate db,PlatformTransactionManager manager,IncorporacionSiagie incorporacion,
      TutorFirmaSiagie tutores,UsoFirmas uso,RegistroFirmas firmas,OriginalesSiagie s3,ObjectMapper json) {
    this.db=db; this.tx=new TransactionTemplate(manager); this.incorporacion=incorporacion; this.tutores=tutores;
    this.uso=uso; this.firmas=firmas; this.s3=s3; this.json=json;
    this.trabajo=(r,n)->new Trabajo(new Clave(r.getObject(1,UUID.class),r.getInt(2)),r.getString(3),r.getString(4),
        r.getObject(5,UUID.class),r.getBoolean(6),r.getString(7),r.getString(8).strip(),
        r.getString(9)==null?null:r.getString(9).strip(),json.readValue(r.getString(10),Resultado.class));
  }

  public boolean procesarUno() {
    var actual=new java.util.concurrent.atomic.AtomicReference<Clave>();
    try {
      return Boolean.TRUE.equals(tx.execute(s -> {
        db.update("""
            INSERT INTO doc_siagie_proceso(lote_id,posicion)
            SELECT a.lote_id,a.posicion FROM doc_archivos_siagie a JOIN doc_lotes_siagie l ON l.id=a.lote_id
            WHERE l.modo_publicacion IS NOT NULL AND l.estado='TERMINADO'
              AND a.estado IN ('DIAGNOSTICADO','REVISION') AND NOT EXISTS (
                SELECT 1 FROM doc_siagie_proceso p WHERE (p.lote_id,p.posicion)=(a.lote_id,a.posicion)
              ) ON CONFLICT DO NOTHING
            """);
        var trabajos=db.query(TRABAJO+"""
            WHERE p.estado IN ('EN_COLA','CUENTAS') AND p.siguiente_en<=now()
            ORDER BY p.siguiente_en,p.lote_id,p.posicion LIMIT 1 FOR UPDATE OF p SKIP LOCKED
            """,trabajo);
        if (trabajos.isEmpty()) return false;
        Trabajo t=trabajos.getFirst();
        actual.set(t.clave());
        avanzar(t,null,t.actor());
        return true;
      }));
    } catch (TutorPorConfirmar e) {
      db.update("""
          UPDATE doc_siagie_proceso SET estado='TUTOR',motivo=?,grupo_id=?
          WHERE lote_id=? AND posicion=? AND estado IN ('EN_COLA','CUENTAS')
          """,e.getReason(),e.grupo,e.clave.lote(),e.clave.posicion());
    } catch (ResponseStatusException e) {
      if (actual.get()==null) throw e;
      resolverFallo(actual.get(),e.getStatusCode().is5xxServerError(),e.getReason());
    } catch (DataIntegrityViolationException e) {
      if (actual.get()==null) throw e;
      resolverFallo(actual.get(),false,"Los registros institucionales entraron en conflicto");
    }
    return true;
  }

  private void resolverFallo(Clave c,boolean reintentar,String motivo) {
    db.update("""
        UPDATE doc_siagie_proceso SET estado=CASE WHEN ? AND intentos<2 THEN 'EN_COLA'
            WHEN ? THEN 'ERROR' ELSE 'REVISION' END, motivo=?,intentos=intentos+1,
          siguiente_en=now()+interval '15 seconds'
        WHERE lote_id=? AND posicion=? AND estado IN ('EN_COLA','CUENTAS')
        """,reintentar,reintentar,motivo,c.lote(),c.posicion());
  }

  private void avanzar(Trabajo t,Correccion ajustes,String actor) {
    Datos datos=t.pdf().datos();
    AmbitoSiagie ambito=AmbitoSiagie.de(datos);
    if (!ambito.valido() || t.huella()==null || datos.codigoSiagie()==null || datos.estudiante()==null) {
      estado(t,"REVISION","El original no identifica con certeza al estudiante y su ámbito");
      return;
    }
    UUID grupo=ambito.registrar(db,null);
    if (t.declarado()!=null && !t.declarado().equals(grupo)) {
      estado(t,"REVISION","El año, nivel, grado o sección difiere del ámbito de carga");
      return;
    }
    db.update("UPDATE doc_siagie_proceso SET grupo_id=? WHERE lote_id=? AND posicion=?",
        grupo,t.clave().lote(),t.clave().posicion());
    if (ambito.anio()!=2026) {
      estado(t,"REVISION","La incorporación histórica está habilitada únicamente para SIAGIE 2026");
      return;
    }
    bloquearDocumento(t);
    Revision previa=ultima(t);
    if (ajustes!=null && previa!=null && !previa.hashOriginal().equals(t.hash()))
      throw conflicto("Una edición más reciente usa otro original. Abre el lote de esa edición");
    if (ajustes==null && previa!=null) {
      if (previa.hashOriginal().equals(t.hash())) {
        if (!tieneEdicion(t)) estado(t,"DUPLICADO","Este original ya tiene una edición");
        return;
      }
      if (!t.correcciones()) {
        estado(t,"DUPLICADO","Ya existe una edición para este estudiante y año. Usa la modalidad de corrección");
        return;
      }
    }
    if (previa==null && t.correcciones()) {
      estado(t,"REVISION","No existe una libreta anterior que corresponda a esta corrección");
      return;
    }
    if (TutorFirmaSiagie.clave(datos.tutor()).isEmpty()) {
      estado(t,"REVISION","El nombre del tutor en el PDF está incompleto");
      return;
    }
    LocalDate fecha=fechaDocumental(datos);
    if (tutores.contradice(datos,tutores.tutoria(datos,fecha))) {
      estado(t,"REVISION","El tutor del PDF difiere del registrado para el ámbito");
      return;
    }
    try {
      incorporar(t,false);
    } catch (ResponseStatusException e) {
      // El marcador se maneja fuera de esta transacción para revertir un alta parcial.
      if (e.getReason()!=null && e.getReason().startsWith("Verifica el tutor"))
        throw new TutorPorConfirmar(t.clave(),grupo);
      throw e;
    }
    bloquear(db);
    var tutor=tutores.tutor(t.clave().lote(),t.clave().posicion());
    var tutoria=tutores.tutoria(datos,fecha);
    if (tutoria==null) { estado(t,"FIRMAS","Falta una tutoría documental con firma para este ámbito"); return; }
    if (!tutores.confirmado(tutoria,tutor,datos)) {
      estado(t,"TUTOR","Confirma el tutor y su firma para el ámbito documental");
      return;
    }
    Firmas aplicables=resolver(t,fecha);
    if (aplicables==null) { estado(t,"FIRMAS","Faltan imágenes o autorizaciones históricas vigentes"); return; }
    if (!cuentas(t)) return;
    try {
      generar(t,actor,previa,aplicables,ajustes);
    } catch (FirmadoSiagiePdf.Geometria e) {
      if (ajustes!=null) throw conflicto(e.getMessage());
      estado(t,"GEOMETRIA",e.getMessage());
    } catch (IOException | SdkException e) {
      throw new ResponseStatusException(HttpStatus.SERVICE_UNAVAILABLE,"No se pudo leer el original o guardar la copia privada");
    }
  }

  private static class TutorPorConfirmar extends ResponseStatusException {
    final Clave clave;
    final UUID grupo;
    TutorPorConfirmar(Clave clave,UUID grupo) {
      super(HttpStatus.CONFLICT,"Verifica el tutor de igual nombre");
      this.clave=clave; this.grupo=grupo;
    }
  }

  private void incorporar(Trabajo t,boolean acepta) {
    if (tutores.tutor(t.clave().lote(),t.clave().posicion())==null) {
      var datos=t.pdf().datos();
      UUID confirmado=tutores.confirmacionAplicable(datos,fechaDocumental(datos));
      incorporacion.incorporar(t.actor(),t.clave().lote(),t.clave().posicion(),acepta,confirmado);
    }
  }

  private boolean cuentas(Trabajo t) {
    var registro=incorporacion.resultados(t.actor(),t.clave().lote()).stream()
        .filter(r -> r.posicion()==t.clave().posicion()).findFirst().orElseThrow();
    String estudiante=registro.cuentaEstudiante(),tutor=registro.cuentaTutor();
    if ("CONFIRMADA".equals(estudiante) && "CONFIRMADA".equals(tutor)) return true;
    if ("INTERVENCION".equals(estudiante) || "INTERVENCION".equals(tutor))
      estado(t,"REVISION","Identidad requiere revisar la cuenta del estudiante o tutor");
    else estado(t,"CUENTAS","Esperando confirmación de Identidad");
    return false;
  }

  static LocalDate fechaDocumental(Datos datos) {
    return fechaDocumental(datos.anio(),datos.emision());
  }

  static LocalDate fechaDocumental(int anio,String emision) {
    var fecha=EMISION.matcher(DiagnosticoPdf.normalizar(emision));
    if (fecha.find() && Integer.parseInt(fecha.group(3))==anio) {
      int mes=MESES.indexOf(fecha.group(2))+1;
      try { return LocalDate.of(anio,Month.of(mes),Integer.parseInt(fecha.group(1))); }
      catch (java.time.DateTimeException ignorada) { /* Se conserva el año declarado. */ }
    }
    return LocalDate.of(anio,12,31);
  }

  private Firmas resolver(Trabajo t,LocalDate fecha) {
    var d=AmbitoSiagie.de(t.pdf().datos());
    var tutor=uso.resolver(LIBRETA,"TUTORIA",fecha,d.nivel(),d.grado(),d.seccion());
    var direccion=uso.resolver(LIBRETA,"DIRECCION",fecha,d.nivel(),d.grado(),d.seccion());
    if (tutor.size()!=1 || "SELLO".equals(tutor.getFirst().tipo())) return null;
    var tipos=direccion.stream().map(UsoFirmas.Uso::tipo).toList();
    if (!tipos.equals(List.of("COMBINADA")) && !tipos.equals(List.of("FIRMA","SELLO"))) return null;
    return new Firmas(tutor,direccion);
  }

  private void generar(Trabajo t,String actor,Revision previa,Firmas aplicables,Correccion ajustes) throws IOException {
    var documento=t.pdf();
    if (documento.firmaDigital() || documento.tutor().size()!=1 || documento.direccion().size()!=1)
      throw new FirmadoSiagiePdf.Geometria("Se necesitan dos zonas de firma inequívocas en el original");
    Zona tutor=documento.tutor().getFirst(),direc=documento.direccion().getFirst();
    String estructuraTutor=estructura(documento,tutor),estructuraDir=estructura(documento,direc);
    var ajusteTutor=ajustes==null?patron(estructuraTutor,"TUTORIA"):ajustes.tutor();
    var ajusteDir=ajustes==null?patron(estructuraDir,"DIRECCION"):ajustes.direccion();
    if (ajustes!=null && previa!=null && previa.hashOriginal().equals(t.hash())) {
      if (ajusteTutor==null) ajusteTutor=previa.ajustes().tutor();
      if (ajusteDir==null) ajusteDir=previa.ajustes().direccion();
    }
    byte[] original=original(t);
    byte[] copia;
    var tutorPng=imagenes(actor,aplicables.tutor());
    var direccionPng=imagenes(actor,aplicables.direccion());
    try {
      copia=pdf.firmar(original,List.of(new FirmadoSiagiePdf.Bloque(tutor,tutorPng,ajusteTutor),
          new FirmadoSiagiePdf.Bloque(direc,direccionPng,ajusteDir)));
    } catch (FirmadoSiagiePdf.Geometria e) {
      if (ajustes!=null || ajusteTutor==null && ajusteDir==null) throw e;
      ajusteTutor=null;
      ajusteDir=null;
      copia=pdf.firmar(original,List.of(new FirmadoSiagiePdf.Bloque(tutor,tutorPng,null),
          new FirmadoSiagiePdf.Bloque(direc,direccionPng,null)));
    }
    UUID id=guardarEdicion(t,actor,previa,aplicables,new Correccion(ajusteTutor,ajusteDir),copia,null);
    if (ajustes!=null) {
      aprender(t,actor,estructuraTutor,"TUTORIA",ajustes.tutor());
      aprender(t,actor,estructuraDir,"DIRECCION",ajustes.direccion());
    }
    boolean automatico=ajustes==null && "AUTOMATICA".equals(t.modo());
    if (automatico) publicar(t,id,actor);
    else estado(t,"LISTA","Copia firmada, pendiente de confirmación");
  }

  private UUID guardarEdicion(Trabajo t,String actor,Revision previa,Firmas aplicables,Correccion ajustes,
      byte[] copia,UUID auditada) {
    UUID id=UUID.randomUUID();
    UUID estudiante=db.queryForObject("SELECT estudiante_id FROM doc_siagie_incorporaciones WHERE lote_id=? AND posicion=?",
        UUID.class,t.clave().lote(),t.clave().posicion());
    var metadatos=json.createObjectNode();
    metadatos.set("tutor",json.valueToTree(ajustes.tutor()));
    metadatos.set("direccion",json.valueToTree(ajustes.direccion()));
    metadatos.put("politicaGeometria",FirmadoSiagiePdf.POLITICA_GEOMETRIA);
    if (auditada!=null) metadatos.put("reparaEdicion",auditada.toString());
    db.update("""
        INSERT INTO doc_siagie_ediciones(id,huella_documental,numero,lote_id,posicion,estudiante_id,firmas,ajustes,sha256,bytes,creado_por)
        VALUES(?,?,?,?,?,?,?::uuid[],?::jsonb,?,?,?)
        """,id,t.huella(),previa==null?1:previa.numero()+1,t.clave().lote(),t.clave().posicion(),estudiante,
        arreglo(aplicables.ids()),json.writeValueAsString(metadatos),LotesSiagie.huella(copia),copia.length,actor);
    TransactionSynchronizationManager.registerSynchronization(new TransactionSynchronization() {
      @Override public void afterCompletion(int estado) {
        if (estado==STATUS_ROLLED_BACK) {
          try { s3.descartarEdicion(id); }
          catch (SdkException ignorada) {
            org.slf4j.LoggerFactory.getLogger(ProcesamientoLibretas.class).warn("No se retiró una copia SIAGIE incompleta");
          }
        }
      }
    });
    s3.guardar(claveEdicion(id),copia);
    evento(db,id,auditada==null?"LIBRETA_FIRMADA":"LIBRETA_REGENERADA",actor);
    return id;
  }

  private static String estructura(Resultado pdf,Zona zona) {
    return FirmadoSiagiePdf.estructura(pdf.datos().version(),pdf.paginas(),zona);
  }

  private Ajuste patron(String estructura,String funcion) {
    return db.query("""
        SELECT ajuste::text FROM doc_siagie_patrones_firma WHERE estructura=? AND funcion=? ORDER BY id DESC LIMIT 1
        """,(r,n)->json.readValue(r.getString(1),Ajuste.class),estructura,funcion).stream().findFirst().orElse(null);
  }

  private void aprender(Trabajo t,String actor,String estructura,String funcion,Ajuste ajuste) {
    if (ajuste==null || t.pdf().datos().version()==null) return;
    db.update("""
        INSERT INTO doc_siagie_patrones_firma(estructura,funcion,ajuste,lote_id,posicion,actor_sub)
        VALUES(?,?,?::jsonb,?,?,?)
        """,estructura,funcion,json.writeValueAsString(ajuste),t.clave().lote(),t.clave().posicion(),actor);
  }

  private List<byte[]> imagenes(String actor,List<UsoFirmas.Uso> autorizadas) {
    return autorizadas.stream().map(i -> firmas.imagen(actor,i.versionId())).toList();
  }

  private static String arreglo(List<UUID> ids) {
    return "{"+String.join(",",ids.stream().map(UUID::toString).toList())+"}";
  }

  private void bloquearDocumento(Trabajo t) {
    db.query("SELECT pg_advisory_xact_lock(hashtextextended(?,0))",r -> {},"libreta:"+t.huella());
  }

  private Revision ultima(Trabajo t) {
    return db.query("""
        SELECT e.numero,e.id,a.sha256,e.ajustes::text FROM doc_siagie_ediciones e
        JOIN doc_archivos_siagie a ON (a.lote_id,a.posicion)=(e.lote_id,e.posicion)
        WHERE e.huella_documental=? ORDER BY e.numero DESC LIMIT 1
        """,(r,n)->{
          var nodo=json.readTree(r.getString(4));
          boolean vigente=nodo.path("politicaGeometria").asInt()==FirmadoSiagiePdf.POLITICA_GEOMETRIA;
          return new Revision(r.getInt(1),r.getObject(2,UUID.class),r.getString(3).strip(),
              vigente?new Correccion(json.treeToValue(nodo.get("tutor"),Ajuste.class),
                  json.treeToValue(nodo.get("direccion"),Ajuste.class)):new Correccion(null,null));
        },
        t.huella()).stream().findFirst().orElse(null);
  }

  private boolean tieneEdicion(Trabajo t) {
    return Boolean.TRUE.equals(db.queryForObject(
        "SELECT EXISTS(SELECT 1 FROM doc_siagie_ediciones WHERE lote_id=? AND posicion=?)",
        Boolean.class,t.clave().lote(),t.clave().posicion()));
  }

  private void estado(Trabajo t,String estado,String motivo) {
    db.update("""
        UPDATE doc_siagie_proceso SET estado=?,motivo=?,siguiente_en=now()+interval '20 seconds',intentos=0
        WHERE lote_id=? AND posicion=?
        """,estado,motivo,t.clave().lote(),t.clave().posicion());
  }

  private static String claveEdicion(UUID id) { return OriginalesSiagie.claveEdicion(id); }

  private byte[] original(Trabajo t) throws IOException {
    byte[] bytes=s3.leer(LotesSiagie.clave(t.hash()),LotesSiagie.LIMITE_BYTES);
    if (!LotesSiagie.huella(bytes).equals(t.hash())) throw new IOException("Integridad del original");
    return bytes;
  }

  private Trabajo buscar(String actor,UUID lote,int posicion,boolean bloquear) {
    return uno(db.query(TRABAJO+" WHERE l.actor_sub=? AND p.lote_id=? AND p.posicion=?"
        +(bloquear?" FOR UPDATE OF p":""),trabajo,actor,lote,posicion),"PDF del lote");
  }

  public List<Avance> avances(String actor,UUID lote) {
    verificarLote(actor,lote);
    return db.query("""
        SELECT p.posicion,p.estado,CASE p.motivo
          WHEN 'Dirección debe confirmar el tutor y su firma para el ámbito' THEN 'Confirma el tutor y su firma para el ámbito documental'
          WHEN 'Dirección debe verificar el tutor de igual nombre' THEN 'Verifica el tutor de igual nombre'
          ELSE p.motivo END,g.anio,g.nivel,g.grado,g.seccion,e.id,e.numero,
          e.publicado_en IS NOT NULL,(SELECT 1 FROM doc_siagie_publicacion_vigente v WHERE v.id=e.id) IS NOT NULL,e.creado_en::text
        FROM doc_siagie_proceso p LEFT JOIN doc_siagie_grupos g ON p.grupo_id=g.id
        LEFT JOIN LATERAL (SELECT * FROM doc_siagie_ediciones v WHERE v.lote_id=p.lote_id AND v.posicion=p.posicion
          ORDER BY v.numero DESC LIMIT 1) e ON true
        WHERE p.lote_id=? ORDER BY p.posicion
        """,(r,n)->new Avance(r.getInt(1),r.getString(2),r.getString(3),r.getString(5)==null?null:
        new AmbitoSiagie(r.getInt(4),r.getString(5),r.getInt(6),r.getString(7)),r.getObject(8)==null?null:
        new Edicion(r.getObject(8,UUID.class),r.getInt(9),r.getBoolean(10),r.getBoolean(11),r.getString(12))),lote);
  }

  public List<Grupo> grupos(String actor,UUID lote) {
    verificarLote(actor,lote);
    return db.query("""
        SELECT g.anio,g.nivel,g.grado,g.seccion,g.esperados,count(DISTINCT a.huella_documental),
          count(DISTINCT e.huella_documental),count(DISTINCT v.huella_documental)
        FROM doc_siagie_grupos g
        LEFT JOIN doc_siagie_proceso p ON p.grupo_id=g.id
        LEFT JOIN doc_archivos_siagie a ON (a.lote_id,a.posicion)=(p.lote_id,p.posicion)
        LEFT JOIN doc_siagie_ediciones e ON (e.lote_id,e.posicion)=(p.lote_id,p.posicion)
        LEFT JOIN doc_siagie_publicacion_vigente v ON v.id=e.id
        WHERE g.id IN (SELECT grupo_id FROM doc_siagie_proceso WHERE lote_id=?
          UNION SELECT grupo_declarado FROM doc_lotes_siagie WHERE id=?)
        GROUP BY g.id ORDER BY g.anio,g.nivel,g.grado,g.seccion
        """,(r,n)->new Grupo(new AmbitoSiagie(r.getInt(1),r.getString(2),r.getInt(3),r.getString(4)),
        r.getObject(5,Integer.class),r.getInt(6),r.getInt(7),r.getInt(8)),lote,lote);
  }

  private void verificarLote(String actor,UUID lote) {
    if (!Boolean.TRUE.equals(db.queryForObject("SELECT EXISTS(SELECT 1 FROM doc_lotes_siagie WHERE id=? AND actor_sub=?)",
        Boolean.class,lote,actor))) throw falta("Lote");
  }

  public void reanudar(String actor,UUID lote) {
    verificarLote(actor,lote);
    db.update("""
        UPDATE doc_siagie_proceso SET estado='EN_COLA',siguiente_en=now(),intentos=0
        WHERE lote_id=? AND estado IN ('TUTOR','FIRMAS','CUENTAS','GEOMETRIA','REVISION','ERROR')
          AND NOT EXISTS(SELECT 1 FROM doc_siagie_ediciones e
            WHERE (e.lote_id,e.posicion)=(doc_siagie_proceso.lote_id,doc_siagie_proceso.posicion))
        """,lote);
  }

  public Object candidato(String actor,UUID lote,int posicion) {
    var t=buscar(actor,lote,posicion,false);
    if (!List.of("TUTOR","FIRMAS").contains(t.estado())) return null;
    Datos datos=t.pdf().datos();
    return tutores.candidato(datos,fechaDocumental(datos));
  }

  public List<?> tutoriasPendientes(String propietario,UUID lote) {
    verificarLote(propietario,lote);
    return tutores.pendientes(lote);
  }

  @Transactional
  public void confirmarTutor(String propietario,String actor,UUID lote,int posicion,ConfirmarTutor datos) {
    var t=buscar(propietario,lote,posicion,true);
    if (!List.of("TUTOR","FIRMAS").contains(t.estado())) throw conflicto("La libreta no requiere confirmar tutoría");
    texto(datos.sustento(),500,"Indica el sustento de la vinculación y autorización");
    var extraidos=t.pdf().datos();
    LocalDate fecha=fechaDocumental(extraidos);
    var candidato=tutores.candidato(extraidos,fecha);
    if (candidato==null || !candidato.tutoriaId().equals(datos.tutoriaId()))
      throw conflicto("Revisa la identidad y la asignación del tutor");
    bloquearDocumento(t);
    incorporar(t,true);
    tutores.confirmar(actor,extraidos,fecha,tutores.tutor(lote,posicion),datos.tutoriaId(),datos.versionId(),datos.sustento());
    String seccion=tutores.tutoria(extraidos,fecha).seccion();
    db.update("""
        WITH pendientes AS (
          SELECT p.lote_id,p.posicion FROM doc_siagie_proceso p JOIN doc_siagie_grupos g ON p.grupo_id=g.id
          WHERE p.lote_id=? AND p.estado IN ('TUTOR','FIRMAS') AND g.anio=? AND g.nivel=? AND g.grado=? AND (?='' OR g.seccion=?)
          FOR UPDATE OF p SKIP LOCKED
        )
        UPDATE doc_siagie_proceso p SET estado='EN_COLA',siguiente_en=now(),intentos=0
        FROM pendientes c WHERE (p.lote_id,p.posicion)=(c.lote_id,c.posicion)
        """,lote,extraidos.anio(),extraidos.nivel(),extraidos.grado(),seccion,seccion);
  }

  @Transactional
  public void corregir(String propietario,String actor,UUID lote,int posicion,Correccion ajustes) {
    var t=buscar(propietario,lote,posicion,true);
    if (!List.of("GEOMETRIA","LISTA","PUBLICADA").contains(t.estado())
        || ajustes.tutor()==null && ajustes.direccion()==null)
      throw conflicto("Se necesita una corrección verificada de la posición");
    avanzar(t,ajustes,actor);
  }

  @Transactional
  public UUID repararGeometria(String propietario,String actor,UUID lote,int posicion,UUID auditada) {
    var t=buscar(propietario,lote,posicion,true);
    if (t.huella()==null || !List.of("PUBLICADA","LISTA").contains(t.estado()))
      throw conflicto("Se requiere una edición auditada de esta libreta");
    bloquearDocumento(t);
    bloquear(db);
    var previa=ultima(t);
    if (previa==null) throw falta("Edición");
    var existente=db.query("""
        SELECT id FROM doc_siagie_ediciones WHERE id=? AND lote_id=? AND posicion=? AND ajustes->>'reparaEdicion'=?
        """,(r,n)->r.getObject(1,UUID.class),previa.id(),lote,posicion,auditada.toString());
    if (!existente.isEmpty()) return existente.getFirst();
    if (!previa.id().equals(auditada) || !previa.hashOriginal().equals(t.hash()) || !Boolean.TRUE.equals(
        db.queryForObject("""
            SELECT EXISTS(SELECT 1 FROM doc_siagie_ediciones WHERE id=? AND lote_id=? AND posicion=?
              AND COALESCE(ajustes->>'politicaGeometria','')<>?)
            """,Boolean.class,auditada,lote,posicion,Integer.toString(FirmadoSiagiePdf.POLITICA_GEOMETRIA))))
      throw conflicto("La edición auditada cambió o ya usa la geometría vigente");
    var documento=t.pdf();
    var datos=documento.datos();
    var fecha=fechaDocumental(datos);
    Firmas aplicables=resolver(t,fecha);
    if (aplicables==null || !tutores.confirmado(tutores.tutoria(datos,fecha),tutores.tutor(lote,posicion),datos))
      throw conflicto("Las firmas ya no se pueden identificar y autorizar para la fecha documental");
    if (documento.firmaDigital() || documento.tutor().size()!=1 || documento.direccion().size()!=1)
      throw conflicto("Se necesitan dos zonas de firma inequívocas en el original");
    try {
      var copia=pdf.firmar(original(t),List.of(
          new FirmadoSiagiePdf.Bloque(documento.tutor().getFirst(),imagenes(actor,aplicables.tutor()),null),
          new FirmadoSiagiePdf.Bloque(documento.direccion().getFirst(),imagenes(actor,aplicables.direccion()),null)));
      UUID id=guardarEdicion(t,actor,previa,aplicables,new Correccion(null,null),copia,auditada);
      estado(t,"LISTA","Edición regenerada. Revisa la copia antes de confirmar la publicación");
      return id;
    } catch (FirmadoSiagiePdf.Geometria e) {
      throw conflicto(e.getMessage());
    } catch (IOException | SdkException e) {
      throw new ResponseStatusException(HttpStatus.SERVICE_UNAVAILABLE,"No se pudo verificar el original o guardar la copia privada");
    }
  }

  public List<Edicion> ediciones(String actor,UUID lote,int posicion) {
    var t=buscar(actor,lote,posicion,false);
    return db.query("""
        SELECT e.id,e.numero,e.publicado_en IS NOT NULL,v.id IS NOT NULL,e.creado_en::text
        FROM doc_siagie_ediciones e LEFT JOIN doc_siagie_publicacion_vigente v ON e.id=v.id
        WHERE e.huella_documental=? AND e.lote_id IN (SELECT id FROM doc_lotes_siagie WHERE actor_sub=?)
        ORDER BY e.numero DESC
        """,(r,n)->new Edicion(r.getObject(1,UUID.class),r.getInt(2),r.getBoolean(3),r.getBoolean(4),r.getString(5)),t.huella(),actor);
  }

  @Transactional
  public void confirmarPublicacion(String propietario,String actor,UUID lote,int posicion,UUID edicion) {
    var t=buscar(propietario,lote,posicion,true);
    bloquearDocumento(t);
    bloquear(db);
    if (!"LISTA".equals(t.estado()) && !"PUBLICADA".equals(t.estado())) throw conflicto("La copia no está lista");
    Revision ultima=ultima(t);
    if (ultima==null || !ultima.id().equals(edicion)) throw conflicto("Ya existe una edición más reciente");
    boolean publicada=Boolean.TRUE.equals(db.queryForObject("""
        SELECT EXISTS(SELECT 1 FROM doc_siagie_ediciones WHERE id=? AND lote_id=? AND posicion=? AND publicado_en IS NOT NULL)
        """,Boolean.class,edicion,lote,posicion));
    if (publicada) return;
    if (!Boolean.TRUE.equals(db.queryForObject("""
        SELECT EXISTS(SELECT 1 FROM doc_siagie_ediciones WHERE id=? AND ajustes->>'politicaGeometria'=?)
        """,Boolean.class,edicion,Integer.toString(FirmadoSiagiePdf.POLITICA_GEOMETRIA))))
      throw conflicto("Esta copia requiere la validación de tamaño y posición vigente");
    var datos=t.pdf().datos();
    var fecha=fechaDocumental(datos);
    Firmas actuales=resolver(t,fecha);
    if (actuales==null || !tutores.confirmado(tutores.tutoria(datos,fecha),tutores.tutor(lote,posicion),datos)
        || !Boolean.TRUE.equals(db.queryForObject("""
            SELECT EXISTS(SELECT 1 FROM doc_siagie_ediciones WHERE id=? AND lote_id=? AND posicion=? AND firmas=?::uuid[])
            """,Boolean.class,edicion,lote,posicion,arreglo(actuales.ids()))))
      throw conflicto("Las autorizaciones cambiaron. Revisa y genera una nueva edición antes de publicar");
    if (!cuentas(t)) throw conflicto("Identidad no confirma ambas cuentas");
    copia(propietario,edicion);
    publicar(t,edicion,actor);
  }

  private void publicar(Trabajo t,UUID id,String actor) {
    db.update("UPDATE doc_siagie_ediciones SET publicado_en=now(),publicado_por=? WHERE id=? AND publicado_en IS NULL",actor,id);
    evento(db,id,"LIBRETA_PUBLICADA",actor);
    estado(t,"PUBLICADA","Publicación privada registrada");
  }

  public byte[] copia(String actor,UUID id) {
    Objeto objeto=uno(db.query("""
        SELECT e.sha256,e.bytes FROM doc_siagie_ediciones e JOIN doc_lotes_siagie l ON l.id=e.lote_id
        WHERE l.actor_sub=? AND e.id=?
        """,(r,n)->new Objeto(r.getString(1).strip(),r.getInt(2)),actor,id),"Edición");
    try {
      byte[] copia=s3.leer(claveEdicion(id),objeto.bytes());
      if (!LotesSiagie.huella(copia).equals(objeto.hash())) throw new IOException("Integridad de copia");
      return copia;
    } catch (IOException | SdkException e) {
      throw new ResponseStatusException(HttpStatus.SERVICE_UNAVAILABLE,"La copia privada no está disponible");
    }
  }

  public byte[] pagina(String actor,UUID lote,int posicion,int numero) {
    var t=buscar(actor,lote,posicion,false);
    try { return pdf.vista(original(t),numero); }
    catch (FirmadoSiagiePdf.Geometria e) { throw invalido(e.getMessage()); }
    catch (IOException | SdkException e) {
      throw new ResponseStatusException(HttpStatus.SERVICE_UNAVAILABLE,"La vista del original no está disponible");
    }
  }
}
