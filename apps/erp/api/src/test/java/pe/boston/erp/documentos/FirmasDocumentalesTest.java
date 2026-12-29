package pe.boston.erp.documentos;

import static org.junit.jupiter.api.Assertions.*;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.*;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.*;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.*;

import java.awt.image.BufferedImage;
import java.io.ByteArrayOutputStream;
import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.time.Instant;
import java.time.LocalDate;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import javax.imageio.ImageIO;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.http.MediaType;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.mock.web.MockMultipartFile;
import org.springframework.security.core.authority.SimpleGrantedAuthority;
import org.springframework.security.oauth2.client.authentication.OAuth2AuthenticationToken;
import org.springframework.security.oauth2.core.oidc.OidcIdToken;
import org.springframework.security.oauth2.core.oidc.user.DefaultOidcUser;
import org.springframework.test.context.DynamicPropertyRegistry;
import org.springframework.test.context.DynamicPropertySource;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.ResultActions;
import org.testcontainers.containers.GenericContainer;
import org.testcontainers.containers.wait.strategy.Wait;
import org.testcontainers.postgresql.PostgreSQLContainer;
import org.testcontainers.utility.DockerImageName;
import pe.boston.erp.documentos.application.UsoFirmas;
import pe.boston.erp.documentos.application.LotesSiagie;
import pe.boston.erp.documentos.application.ProcesamientoLibretas;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.ObjectMapper;

@SpringBootTest(properties="bbs.documentos.siagie.worker=false")
@AutoConfigureMockMvc
class FirmasDocumentalesTest {
  private static final String API="/api/erp/v1/documentos/firmas";
  private static final PostgreSQLContainer DB=new PostgreSQLContainer("postgres:18.6-alpine");
  private static final GenericContainer<?> S3=new GenericContainer<>(DockerImageName.parse("chrislusf/seaweedfs:4.06"))
      .withCommand("server","-s3","-s3.port=8333","-dir=/data")
      .withEnv("AWS_ACCESS_KEY_ID","prueba-s3").withEnv("AWS_SECRET_ACCESS_KEY","prueba-local-s3")
      .withExposedPorts(8333).waitingFor(Wait.forListeningPort());
  @DynamicPropertySource static void entorno(DynamicPropertyRegistry r) {
    DB.start();
    S3.start();
    r.add("spring.datasource.url",DB::getJdbcUrl);
    r.add("spring.datasource.username",DB::getUsername);
    r.add("spring.datasource.password",DB::getPassword);
    r.add("BOSTON_S3_ENDPOINT",FirmasDocumentalesTest::s3);
    r.add("BOSTON_S3_ACCESS_KEY",() -> "prueba-s3");
    r.add("BOSTON_S3_SECRET_KEY",() -> "prueba-local-s3");
    r.add("spring.security.oauth2.client.registration.boston-erp.client-secret",() -> "prueba-local");
  }
  static String s3() { return "http://"+S3.getHost()+":"+S3.getMappedPort(8333); }
  @Autowired MockMvc mvc;
  @Autowired JdbcTemplate db;
  @Autowired ObjectMapper json;
  @Autowired UsoFirmas uso;
  @Autowired LotesSiagie lotes;
  @Autowired ProcesamientoLibretas libretas;

  @Test void preservaVersionesYProtegeLosPngEnErpYSeaweedFs() throws Exception {
    UUID titular=pendiente("Docente Sintética de Versiones");
    mvc.perform(post(API+"/titulares").with(authentication(actor("COORDINACION")))
      .contentType(MediaType.APPLICATION_JSON).content("{\"origen\":\"PENDIENTE\",\"nombre\":\"Otra persona\"}"))
      .andExpect(status().isForbidden());
    imagen(titular,"FIRMA","Serie de ensayo",new byte[]{1,2,3}).andExpect(status().isBadRequest());
    imagen(titular,"FIRMA","Serie de ensayo",png(5,false)).andExpect(status().isBadRequest());
    imagen(titular,"FIRMA","Serie de ensayo",png(2049,true)).andExpect(status().isBadRequest());
    JsonNode registro=respuesta(imagen(titular,"FIRMA","Serie de ensayo",png(5,true)));
    UUID firma=id(registro,"firmaId"), version1=id(registro.path("version"),"id");
    String ruta=API+"/versiones/"+version1+"/imagen";
    mvc.perform(get(ruta)).andExpect(status().isUnauthorized());
    mvc.perform(get(ruta).with(authentication(actor("ESTUDIANTE")))).andExpect(status().isForbidden());
    byte[] original=mvc.perform(get(ruta).with(authentication(actor("COORDINACION"))))
      .andExpect(status().isOk()).andExpect(content().contentType(MediaType.IMAGE_PNG))
      .andExpect(header().string("Cache-Control","no-store"))
      .andExpect(header().string("Cross-Origin-Resource-Policy","same-origin"))
      .andReturn().getResponse().getContentAsByteArray();

    UUID version2=id(respuesta(version(firma,png(8,true))),"id");
    assertNotEquals(version1,version2);
    assertEquals(version2,id(respuesta(version(firma,png(8,true))),"id"));
    mvc.perform(get(API+"/imagenes/"+firma+"/versiones").with(authentication(actor("DIRECCION"))))
      .andExpect(status().isOk()).andExpect(jsonPath("$.length()").value(2))
      .andExpect(jsonPath("$[0].numero").value(2)).andExpect(jsonPath("$[1].id").value(version1.toString()))
      .andExpect(jsonPath("$[0].sha256").doesNotExist());
    mvc.perform(get(ruta).with(authentication(actor("DIRECCION")))).andExpect(content().bytes(original));
    var directa=HttpClient.newHttpClient().send(HttpRequest.newBuilder(
        URI.create(s3()+"/erp-firmas-privadas/versiones/"+version1+".png")).GET().build(),HttpResponse.BodyHandlers.discarding());
    assertTrue(List.of(401,403).contains(directa.statusCode()),"Acceso anónimo S3: "+directa.statusCode());
    assertEquals(2L,db.queryForObject("SELECT count(*) FROM doc_firmas_eventos WHERE recurso_id=? AND accion='IMAGEN_CONSULTADA'",
        Long.class,version1));
  }

  @Test void conciliaSinAltasAcademicasYResuelveAlcancesYRelevos() throws Exception {
    long personas=conteo("per_personas"), matriculas=conteo("mat_matriculas"), solicitudes=conteo("erp_solicitudes_externas");
    UUID pendiente=pendiente("Tutora Sintética Pendiente");
    UUID firma=id(respuesta(imagen(pendiente,"COMBINADA","Serie de tutoría",png(5,true))).path("version"),"id");
    UUID previo=id(respuesta(asignar(pendiente,2031,"", "01-01","12-31")),"id");
    autorizar(firma,"DIRECCION","TUTORIA",previo,2031,"01-01","12-31").andExpect(status().isConflict());
    UUID provisional=provisional("Pendiente"), reemplazo=provisional("Relevo");
    UUID titular=id(respuesta(postJson("/titulares/"+pendiente+"/conciliar",Map.of("origen","PROVISIONAL","referencia",provisional),"COORDINACION")),"id");
    UUID titularRelevo=id(respuesta(postJson("/titulares",Map.of("origen","PROVISIONAL","referencia",reemplazo),"COORDINACION")),"id");
    assertEquals(titular,id(respuesta(postJson("/titulares",Map.of("origen","PROVISIONAL","referencia",provisional),"COORDINACION")),"id"));
    autorizar(firma,"DIRECCION","TUTORIA",previo,2032,"01-01","12-31").andExpect(status().isConflict());
    UUID autorizada=id(respuesta(autorizar(firma,"COORDINACION","TUTORIA",previo,2031,"01-01","12-31")),"id");
    assertEquals("prueba-COORDINACION",db.queryForObject(
        "SELECT actor_sub FROM doc_firmas_eventos WHERE recurso_id=? AND accion='USO_AUTORIZADO'",String.class,autorizada));
    assertEquals(List.of(new UsoFirmas.Uso(firma,"COMBINADA")),resolver(2031,"02-05","A"));
    assertTrue(resolver(2032,"02-05","A").isEmpty());

    asignar(titular,2031,"","02-01","06-30").andExpect(status().isConflict());
    UUID seccion=id(respuesta(asignar(titularRelevo,2031,"A","04-01","10-31")),"id");
    assertTrue(resolver(2031,"05-01","A").isEmpty());
    assertEquals(1,resolver(2031,"05-01","B").size());
    UUID firmaRelevo=id(respuesta(imagen(titularRelevo,"FIRMA","Serie de relevo",png(7,true))).path("version"),"id");
    UUID autorizacion=id(respuesta(autorizar(firmaRelevo,"DIRECCION","TUTORIA",seccion,2031,"04-01","10-31")),"id");
    assertEquals(List.of(new UsoFirmas.Uso(firmaRelevo,"FIRMA")),resolver(2031,"05-01","A"));
    respuesta(postJson("/tutorias/"+seccion+"/relevo",Map.of("titularId",titular,"desde","2031-07-01"),"COORDINACION"));
    assertEquals(1,resolver(2031,"06-30","A").size());
    assertTrue(resolver(2031,"07-01","A").isEmpty());
    assertEquals(1,resolver(2031,"07-01","B").size());
    postJson("/autorizaciones/"+autorizacion+"/revocar",Map.of("motivo","Fin del ensayo"),"DIRECCION")
      .andExpect(status().isNoContent());
    assertTrue(resolver(2031,"06-30","A").isEmpty());
    assertEquals(personas,conteo("per_personas"));
    assertEquals(matriculas,conteo("mat_matriculas"));
    assertEquals(solicitudes,conteo("erp_solicitudes_externas"));
  }

  @Test void direccionAutorizaFirmaYSelloSeparadosConAlcanceDocumentalYAnual() throws Exception {
    UUID titular=id(respuesta(postJson("/titulares",Map.of("origen","PROVISIONAL","referencia",provisional("PruebaDirección")),
        "DIRECCION")),"id");
    UUID firma=id(respuesta(imagen(titular,"FIRMA","Firma",png(6,true))).path("version"),"id");
    UUID sello=id(respuesta(imagen(titular,"SELLO","Sello",png(7,true))).path("version"),"id");
    UUID combinada=id(respuesta(imagen(titular,"COMBINADA","Firma y sello",png(8,true))).path("version"),"id");
    respuesta(autorizar(firma,"DIRECCION","DIRECCION",null,2030,"03-01","12-31"));
    respuesta(autorizar(sello,"DIRECCION","DIRECCION",null,2030,"03-01","12-31"));
    autorizar(combinada,"DIRECCION","DIRECCION",null,2030,"03-01","12-31").andExpect(status().isConflict());
    respuesta(autorizar(combinada,"DIRECCION","DIRECCION",null,2031,"03-01","12-31"));
    assertEquals(2,uso.resolver("LIBRETA_SIAGIE","DIRECCION",LocalDate.parse("2030-03-01"),null,0,null).size());
    assertEquals(List.of(new UsoFirmas.Uso(combinada,"COMBINADA")),
        uso.resolver("LIBRETA_SIAGIE","DIRECCION",LocalDate.parse("2031-03-01"),null,0,null));
    assertTrue(uso.resolver("CONSTANCIA","DIRECCION",LocalDate.parse("2031-03-01"),null,0,null).isEmpty());
  }

  @Test void direccionInstitucionalSeRegistraUnaVezSinFichaYConservaAutorizacionPorVersion() throws Exception {
    long personas=conteo("per_personas"), matriculas=conteo("mat_matriculas"), provisionales=conteo("doc_siagie_tutores");
    var datos=Map.of("origen","INSTITUCIONAL");
    postJson("/titulares",datos,"ADMINISTRADOR").andExpect(status().isForbidden());
    postJson("/titulares",Map.of("origen","INSTITUCIONAL","nombre","Nombre ficticio"),"DIRECCION")
      .andExpect(status().isBadRequest());
    JsonNode titular=respuesta(postJson("/titulares",datos,"COORDINACION"));
    UUID direccion=id(titular,"id");
    assertEquals("Dirección institucional",titular.path("nombre").asText());
    assertTrue(titular.path("referencia").isNull());
    assertEquals(direccion,id(respuesta(postJson("/titulares",datos,"DIRECCION")),"id"));
    assertEquals(1L,db.queryForObject("""
        SELECT count(*) FROM doc_firmas_eventos WHERE recurso_id=? AND accion='TITULAR_INSTITUCIONAL_REGISTRADO'
        """,Long.class,direccion));
    asignar(direccion,2034,"","01-01","12-31").andExpect(status().isBadRequest());
    UUID tutoria=id(respuesta(asignar(pendiente("Tutor de ensayo institucional"),2034,"","01-01","12-31")),"id");
    postJson("/tutorias/"+tutoria+"/relevo",Map.of("titularId",direccion,"desde","2034-06-01"),"COORDINACION")
      .andExpect(status().isBadRequest());
    JsonNode imagen=respuesta(imagen(direccion,"COMBINADA","Imagen institucional",png(8,true)));
    UUID primera=id(imagen.path("version"),"id");
    autorizar(primera,"DIRECCION","TUTORIA",tutoria,2034,"01-01","12-31").andExpect(status().isBadRequest());
    var autorizacion=respuesta(autorizar(primera,"COORDINACION","DIRECCION",null,2034,"01-01","12-31"));
    assertEquals("prueba-COORDINACION",db.queryForObject("""
        SELECT actor_sub FROM doc_firmas_eventos WHERE recurso_id=? AND accion='USO_AUTORIZADO'
        """,String.class,id(autorizacion,"id")));
    assertNotEquals(primera,id(respuesta(version(id(imagen,"firmaId"),png(9,true))),"id"));
    assertEquals(List.of(new UsoFirmas.Uso(primera,"COMBINADA")),
        uso.resolver("LIBRETA_SIAGIE","DIRECCION",LocalDate.parse("2034-12-31"),"SECUNDARIA",1,"A"));
    assertTrue(uso.resolver("LIBRETA_SIAGIE","DIRECCION",LocalDate.parse("2035-01-01"),null,0,null).isEmpty());
    assertTrue(uso.resolver("CONSTANCIA","DIRECCION",LocalDate.parse("2034-12-31"),null,0,null).isEmpty());
    assertEquals(personas,conteo("per_personas"));
    assertEquals(matriculas,conteo("mat_matriculas"));
    assertEquals(provisionales,conteo("doc_siagie_tutores"));
  }

  @Test void cargaMixtaRetomaFirmasYPublicaSoloLaUltimaEdicionConfirmada() throws Exception {
    byte[] a=libreta("91020001","301","PRIMERO","A","PRADO PEREZ, DOLORES ANA");
    byte[] b=libreta("91020002","302","PRIMERO","B","PRADO PEREZ, DOLORES ANA");
    byte[] c=libreta("91020003","303","SEGUNDO","A","ROJAS, ELSA");
    var declarado=new pe.boston.erp.documentos.application.AmbitoSiagie(2026,"PRIMARIA",1,"A");
    UUID errado=loteProcesado("CONFIRMADA",declarado,28,false,b);
    assertEquals(List.of("REVISION"),avance(errado));
    assertEquals(0L,db.queryForObject("SELECT count(*) FROM doc_siagie_incorporaciones WHERE lote_id=?",Long.class,errado));
    assertEquals(28,libretas.grupos("prueba-COORDINACION",errado).getFirst().esperados());

    UUID dir=id(respuesta(postJson("/titulares",Map.of("origen","INSTITUCIONAL"),"DIRECCION")),"id");
    UUID dirVersion=imagen2026(dir,"COMBINADA","Dirección histórica");
    respuesta(autorizar(dirVersion,"DIRECCION","DIRECCION",null,2026,"01-01","12-31"));
    UUID tutora=pendiente("Dolores Prado");
    UUID version=imagen2026(tutora,"FIRMA","Firma original");
    UUID ambito=id(respuesta(asignar(tutora,2026,"","01-01","12-31")),"id");
    UUID lote=loteProcesado("AUTOMATICA",null,null,false,a,b,c,a);
    assertEquals(List.of("TUTOR","TUTOR","FIRMAS"),avance(lote));
    assertEquals("DUPLICADO",lotes.consultar("prueba-COORDINACION",lote).archivos().getLast().estado());
    String flujo="/api/erp/v1/documentos/siagie/lotes/"+lote+"/libretas";
    var coordinacion=authentication(actor("COORDINACION"));
    var direccion=authentication(actor("DIRECCION"));
    mvc.perform(get(flujo+"/tutorias-pendientes").with(authentication(actor("ESTUDIANTE"))))
        .andExpect(status().isForbidden());
    mvc.perform(get(flujo+"/tutorias-pendientes").with(coordinacion)).andExpect(status().isOk())
        .andExpect(jsonPath("$.length()").value(1))
        .andExpect(jsonPath("$[0].posiciones[0]").value(1))
        .andExpect(jsonPath("$[0].provisional").value(true))
        .andExpect(jsonPath("$[0].firma.versiones[0].id").value(version.toString()));
    mvc.perform(get(flujo+"/1/tutor").with(direccion)).andExpect(status().isOk())
        .andExpect(jsonPath("$.versiones[0].id").value(version.toString()));
    var confirmar=Map.of("tutoriaId",ambito,"versionId",version,"sustento","Validación sintética del ámbito");
    mvc.perform(post(flujo+"/1/tutor").with(authentication(actor("ESTUDIANTE"))).with(csrf()).contentType(MediaType.APPLICATION_JSON)
        .content(json.writeValueAsBytes(confirmar))).andExpect(status().isForbidden());
    mvc.perform(post(flujo+"/1/tutor").with(coordinacion).with(csrf()).contentType(MediaType.APPLICATION_JSON)
        .content(json.writeValueAsBytes(confirmar))).andExpect(status().isNoContent());
    assertEquals("prueba-COORDINACION",db.queryForObject(
        "SELECT actor_sub FROM doc_siagie_tutores_confirmados WHERE tutoria_id=?",String.class,ambito));
    procesarPendientes();
    assertEquals(List.of("CUENTAS","CUENTAS","FIRMAS"),avance(lote));
    confirmarIdentidadSimulada(lote);
    mvc.perform(post(flujo+"/reanudar").with(coordinacion).with(csrf())).andExpect(status().isNoContent());
    procesarPendientes();
    assertEquals(List.of("PUBLICADA","PUBLICADA","FIRMAS"),avance(lote));
    assertEquals(1L,conteo("doc_siagie_tutores_confirmados"));
    mvc.perform(get(flujo+"/tutorias-pendientes").with(direccion)).andExpect(status().isOk())
        .andExpect(jsonPath("$.length()").value(0));
    assertEquals(2L,conteo("doc_siagie_publicacion_vigente"));
    assertEquals(0L,db.queryForObject("SELECT count(*) FROM erp_solicitudes_externas WHERE sistema='AULA'",Long.class));
    assertEquals(0L,conteo("mat_tramos_asistencia"));
    UUID tutorDistinto=loteProcesado("AUTOMATICA",null,null,false,
        libreta("91020004","304","PRIMERO","C","NUNEZ, ALICIA"));
    assertEquals(List.of("REVISION"),avance(tutorDistinto));
    assertEquals(0L,db.queryForObject("SELECT count(*) FROM doc_siagie_incorporaciones WHERE lote_id=?",Long.class,tutorDistinto));

    UUID anterior=libretas.ediciones("prueba-COORDINACION",lote,1).getFirst().id();
    mvc.perform(get(flujo+"/ediciones/"+anterior+"/pdf")).andExpect(status().isUnauthorized());
    mvc.perform(get(flujo+"/ediciones/"+anterior+"/pdf").with(coordinacion)).andExpect(status().isOk())
        .andExpect(header().string("Cache-Control","no-store")).andExpect(content().contentType(MediaType.APPLICATION_PDF));
    mvc.perform(post(flujo+"/1/correccion").with(coordinacion).with(csrf()).contentType(MediaType.APPLICATION_JSON)
        .content("{\"tutor\":{\"x\":0.05,\"y\":0.05,\"ancho\":0.9,\"alto\":0.9}}")).andExpect(status().isNoContent());
    var ediciones=libretas.ediciones("prueba-COORDINACION",lote,1);
    assertEquals(2,ediciones.size());
    assertTrue(ediciones.getLast().vigente());
    assertFalse(ediciones.getFirst().publicada());
    mvc.perform(post(flujo+"/1/publicar/"+anterior).with(coordinacion).with(csrf())).andExpect(status().isConflict());
    mvc.perform(post(flujo+"/1/publicar/"+ediciones.getFirst().id()).with(coordinacion).with(csrf())).andExpect(status().isNoContent());
    assertTrue(libretas.ediciones("prueba-COORDINACION",lote,1).getFirst().vigente());
    assertEquals(1L,conteo("doc_siagie_patrones_firma"));

    UUID nueva=pendiente("Elsa Rojas");
    UUID versionFaltante=imagen2026(nueva,"FIRMA","Firma incorporada después");
    UUID tutoriaFaltante=id(respuesta(postJson("/tutorias",Map.of("titularId",nueva,"anio",2026,"nivel","PRIMARIA",
        "grado",2,"seccion","A","desde","2026-01-01","hasta","2026-12-31"),"COORDINACION")),"id");
    libretas.confirmarTutor("prueba-COORDINACION","prueba-DIRECCION",lote,3,
        new ProcesamientoLibretas.ConfirmarTutor(tutoriaFaltante,versionFaltante,"Validación después de la carga"));
    procesarPendientes();
    assertEquals(List.of("PUBLICADA","PUBLICADA","PUBLICADA"),avance(lote));
    assertEquals(3L,conteo("doc_siagie_publicacion_vigente"));
    assertEquals("0.9",db.queryForObject("""
        SELECT ajustes #>> '{tutor,ancho}' FROM doc_siagie_ediciones WHERE lote_id=? AND posicion=3
        """,String.class,lote));

    byte[] reemplazo;
    try (var pdf=org.apache.pdfbox.Loader.loadPDF(a); var salida=new ByteArrayOutputStream()) {
      pdf.getDocumentInformation().setTitle("Corrección ficticia");
      pdf.save(salida);
      reemplazo=salida.toByteArray();
    }
    UUID reimpresa=loteProcesado("CONFIRMADA",declarado,null,false,reemplazo);
    assertEquals(List.of("DUPLICADO"),avance(reimpresa));
    UUID corregida=loteProcesado("CONFIRMADA",declarado,null,true,reemplazo);
    assertEquals(List.of("LISTA"),avance(corregida));
    var actual=libretas.ediciones("prueba-COORDINACION",corregida,1).getFirst();
    assertEquals(3,actual.numero());
    assertFalse(actual.vigente());
    libretas.confirmarPublicacion("prueba-COORDINACION","prueba-COORDINACION",corregida,1,actual.id());
    assertTrue(libretas.ediciones("prueba-COORDINACION",corregida,1).getFirst().vigente());
    assertEquals(3L,conteo("doc_siagie_publicacion_vigente"));
  }

  private UUID loteProcesado(String modo,pe.boston.erp.documentos.application.AmbitoSiagie grupo,Integer esperados,
      boolean correccion,byte[]... archivos) {
    String actor="prueba-COORDINACION";
    UUID lote=lotes.crear(actor,archivos.length,modo,grupo,esperados,correccion).id();
    for (int i=0;i<archivos.length;i++) lotes.recibir(actor,lote,i+1,archivos[i]);
    lotes.iniciar(actor,lote);
    for (int i=0;i<archivos.length;i++) assertTrue(lotes.procesarUno());
    procesarPendientes();
    return lote;
  }

  private void procesarPendientes() {
    for (int i=0;i<20;i++) if (!libretas.procesarUno()) return;
    fail("La cola sintética no se vació");
  }

  private List<String> avance(UUID id) {
    return libretas.avances("prueba-COORDINACION",id).stream().map(ProcesamientoLibretas.Avance::estado).toList();
  }

  private void confirmarIdentidadSimulada(UUID lote) {
    db.update("""
        UPDATE erp_solicitudes_externas SET estado='CONFIRMADA' WHERE sistema='IDENTIDAD'
        AND entidad_id IN (SELECT estudiante_id FROM doc_siagie_incorporaciones WHERE lote_id=?
          UNION SELECT tutor_id FROM doc_siagie_incorporaciones WHERE lote_id=?)
        """,lote,lote);
  }

  private UUID imagen2026(UUID titular,String tipo,String etiqueta) throws Exception {
    return id(respuesta(mvc.perform(multipart(API+"/titulares/"+titular+"/imagenes").file(archivo(FirmadoSiagiePdfTest.png()))
        .param("tipo",tipo).param("etiqueta",etiqueta).param("desde","2026-01-01").param("hasta","2026-12-31")
        .with(authentication(actor("COORDINACION"))).with(csrf()))).path("version"),"id");
  }

  private static byte[] libreta(String dni,String codigo,String grado,String seccion,String tutor) throws Exception {
    return DiagnosticoPdfTest.ficticio(false,dni,codigo,grado,seccion,"ALUMNO FICTICIO, NOMBRE",tutor);
  }

  private UUID pendiente(String nombre) throws Exception {
    return id(respuesta(postJson("/titulares",Map.of("origen","PENDIENTE","nombre",nombre),"COORDINACION")),"id");
  }
  private UUID provisional(String apellido) {
    UUID id=UUID.randomUUID();
    db.update("""
        INSERT INTO doc_siagie_tutores(id,nombres,apellidos,clave_nombre,datos_pendientes) VALUES(?,'Docente',?,?,true)
        """,id,apellido,"sintetica:"+id);
    return id;
  }
  private ResultActions asignar(UUID titular,int anio,String seccion,String desde,String hasta) throws Exception {
    return postJson("/tutorias",Map.of("titularId",titular,"anio",anio,"nivel","PRIMARIA","grado",1,"seccion",seccion,
        "desde",anio+"-"+desde,"hasta",anio+"-"+hasta),"COORDINACION");
  }
  private ResultActions autorizar(UUID version,String rol,String funcion,UUID tutoria,int anio,String desde,String hasta) throws Exception {
    var datos=new java.util.HashMap<String,Object>(Map.of("tipoDocumental","LIBRETA_SIAGIE","funcion",funcion,"anio",anio,
        "desde",anio+"-"+desde,"hasta",anio+"-"+hasta,"sustento","Autorización ficticia de ensayo"));
    datos.put("tutoriaId",tutoria);
    return postJson("/versiones/"+version+"/autorizaciones",datos,rol);
  }
  private ResultActions imagen(UUID titular,String tipo,String etiqueta,byte[] bytes) throws Exception {
    return mvc.perform(multipart(API+"/titulares/"+titular+"/imagenes").file(archivo(bytes))
        .param("tipo",tipo).param("etiqueta",etiqueta).param("desde","2030-01-01")
        .with(authentication(actor("COORDINACION"))).with(csrf()));
  }
  private ResultActions version(UUID firma,byte[] bytes) throws Exception {
    return mvc.perform(multipart(API+"/imagenes/"+firma+"/versiones").file(archivo(bytes)).param("desde","2030-04-01")
        .with(authentication(actor("COORDINACION"))).with(csrf()));
  }
  private ResultActions postJson(String ruta,Object datos,String rol) throws Exception {
    return mvc.perform(post(API+ruta).with(authentication(actor(rol))).with(csrf())
        .contentType(MediaType.APPLICATION_JSON).content(json.writeValueAsBytes(datos)));
  }
  private JsonNode respuesta(ResultActions accion) throws Exception {
    return json.readTree(accion.andExpect(status().isOk()).andReturn().getResponse().getContentAsByteArray());
  }
  private static UUID id(JsonNode nodo,String campo) { return UUID.fromString(nodo.path(campo).asText()); }
  private List<UsoFirmas.Uso> resolver(int anio,String mesDia,String seccion) {
    return uso.resolver("LIBRETA_SIAGIE","TUTORIA",LocalDate.parse(anio+"-"+mesDia),"PRIMARIA",1,seccion);
  }
  private long conteo(String tabla) { return db.queryForObject("SELECT count(*) FROM "+tabla,Long.class); }
  private static MockMultipartFile archivo(byte[] bytes) { return new MockMultipartFile("archivo","sintetico.png","image/png",bytes); }
  private static byte[] png(int ancho,boolean transparente) throws Exception {
    var imagen=new BufferedImage(ancho,5,transparente?BufferedImage.TYPE_INT_ARGB:BufferedImage.TYPE_INT_RGB);
    imagen.setRGB(1,1,0xff20578d);
    try (var salida=new ByteArrayOutputStream()) { ImageIO.write(imagen,"png",salida); return salida.toByteArray(); }
  }
  private static OAuth2AuthenticationToken actor(String rol) {
    var token=new OidcIdToken("prueba",Instant.now().minusSeconds(30),Instant.now().plusSeconds(300),
        Map.of("sub","prueba-"+rol,"tipo",rol));
    var usuario=new DefaultOidcUser(List.of(new SimpleGrantedAuthority("ROLE_"+rol)),token);
    return new OAuth2AuthenticationToken(usuario,usuario.getAuthorities(),"boston-erp");
  }
}
