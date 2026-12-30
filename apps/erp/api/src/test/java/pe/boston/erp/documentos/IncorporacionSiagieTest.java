package pe.boston.erp.documentos;

import static org.junit.jupiter.api.Assertions.*;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.*;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.*;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.*;

import com.sun.net.httpserver.HttpServer;
import java.net.InetSocketAddress;
import java.nio.charset.StandardCharsets;
import java.time.Instant;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.Executors;
import java.util.concurrent.TimeUnit;
import org.junit.jupiter.api.AfterAll;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.http.MediaType;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.security.core.authority.SimpleGrantedAuthority;
import org.springframework.security.oauth2.client.authentication.OAuth2AuthenticationToken;
import org.springframework.security.oauth2.client.OAuth2AuthorizedClient;
import org.springframework.security.oauth2.client.OAuth2AuthorizedClientService;
import org.springframework.security.oauth2.client.registration.ClientRegistrationRepository;
import org.springframework.security.oauth2.core.OAuth2AccessToken;
import org.springframework.security.oauth2.core.oidc.OidcIdToken;
import org.springframework.security.oauth2.core.oidc.user.DefaultOidcUser;
import org.springframework.test.context.DynamicPropertyRegistry;
import org.springframework.test.context.DynamicPropertySource;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.test.web.servlet.MockMvc;
import org.testcontainers.postgresql.PostgreSQLContainer;
import pe.boston.erp.asistencia.AsistenciaService;
import pe.boston.erp.documentos.application.IncorporacionSiagie;
import pe.boston.erp.documentos.application.CertificadosTaller;
import pe.boston.erp.documentos.domain.CertificadoTallerPdf;
import pe.boston.erp.documentos.infrastructure.AlmacenDocumentosPrivados;
import pe.boston.erp.documentos.infrastructure.OriginalesSiagie;
import pe.boston.erp.plataforma.IntegracionInstitucional;
import tools.jackson.databind.ObjectMapper;

@SpringBootTest(properties="bbs.documentos.siagie.worker=false")
@AutoConfigureMockMvc
class IncorporacionSiagieTest {
  private static final String RUTA="/api/erp/v1/documentos/siagie/lotes";
  private static final String ACTOR="coordinacion-sintetica";
  private static final PostgreSQLContainer DB=new PostgreSQLContainer("postgres:18.6-alpine");
  private static final Map<String,String> ENVIOS=new ConcurrentHashMap<>();
  private static final String PROPIOS="/api/erp/v1/integracion/documentos-propios";
  private static HttpServer destino;

  @DynamicPropertySource static void entorno(DynamicPropertyRegistry r) throws Exception {
    DB.start();
    r.add("spring.datasource.url",DB::getJdbcUrl);
    r.add("spring.datasource.username",DB::getUsername);
    r.add("spring.datasource.password",DB::getPassword);
    r.add("spring.security.oauth2.client.registration.boston-erp.client-secret",() -> "prueba-local");
    destino=HttpServer.create(new InetSocketAddress("127.0.0.1",0),0);
    destino.createContext("/",ex -> {
      String ruta=ex.getRequestURI().getPath();
      if (ruta.equals("/api/identidad/administracion/cuentas")) {
        byte[] respuesta="{\"cuentas\":[],\"haySiguiente\":false}".getBytes(StandardCharsets.UTF_8);
        int codigo="Bearer administracion-sintetica".equals(ex.getRequestHeaders().getFirst("Authorization"))?200:403;
        ex.sendResponseHeaders(codigo,respuesta.length);
        try (var out=ex.getResponseBody()) { out.write(respuesta); }
        return;
      }
      if (ruta.equals("/api/identidad/documentos/estado")) {
        ex.sendResponseHeaders("Bearer habilitada".equals(ex.getRequestHeaders().getFirst("Authorization"))?204:403,-1);
        ex.close();
        return;
      }
      byte[] cuerpo=ex.getRequestBody().readAllBytes();
      if (!ruta.equals("/token")) ENVIOS.put(ruta,new String(cuerpo,StandardCharsets.UTF_8));
      String respuesta=ruta.equals("/token") ? "{\"access_token\":\"sintetico\"}" : "{\"estado\":\"CONFIRMADA\"}";
      byte[] bytes=respuesta.getBytes(StandardCharsets.UTF_8);
      ex.sendResponseHeaders(200,bytes.length);
      try (var out=ex.getResponseBody()) { out.write(bytes); }
    });
    destino.start();
    String base="http://127.0.0.1:"+destino.getAddress().getPort();
    r.add("BOSTON_TOKEN_URI",() -> base+"/token");
    r.add("BOSTON_AULA_URL",() -> base);
    r.add("BOSTON_IDENTIDAD_URL",() -> base);
  }

  @AfterAll static void cerrarDestino() { if (destino!=null) destino.stop(0); }
  @Autowired MockMvc mvc;
  @Autowired JdbcTemplate db;
  @Autowired ObjectMapper json;
  @Autowired IncorporacionSiagie servicio;
  @Autowired ClientRegistrationRepository registros;
  @Autowired OAuth2AuthorizedClientService clientes;
  @MockitoBean OriginalesSiagie originales;
  @MockitoBean AlmacenDocumentosPrivados almacenCertificados;
  @Autowired CertificadosTaller certificados;

  @Test void administracionErpSeLimitaAlRolAdministrador() throws Exception {
    String ruta="/api/erp/v1/administracion/cuentas";
    var administrador=actor("admin-sintetico","ADMINISTRADOR");
    var token=new OAuth2AccessToken(OAuth2AccessToken.TokenType.BEARER,"administracion-sintetica",
        Instant.now().minusSeconds(30),Instant.now().plusSeconds(300));
    clientes.saveAuthorizedClient(new OAuth2AuthorizedClient(registros.findByRegistrationId("boston-erp"),
        administrador.getName(),token),administrador);
    mvc.perform(get(ruta)).andExpect(status().isUnauthorized());
    for (String rol:List.of("DIRECCION","COORDINACION")) {
      var gestor=authentication(actor("gestor-"+rol,rol));
      mvc.perform(get(ruta).with(gestor)).andExpect(status().isForbidden());
      mvc.perform(get("/api/erp/v1/sesion").with(gestor))
          .andExpect(status().isOk()).andExpect(jsonPath("$.rol").value(rol)).andExpect(jsonPath("$.autenticado").value(true));
    }
    mvc.perform(get(ruta).with(authentication(administrador))).andExpect(status().isOk())
      .andExpect(header().string("Cache-Control","no-store")).andExpect(jsonPath("$.cuentas").isArray());
    mvc.perform(get("/api/erp/v1/resumen").with(authentication(administrador))).andExpect(status().isForbidden());
  }

  @Test void consultaSoloUltimaEdicionPropiaPublicadaInclusoSinMatricula() throws Exception {
    UUID propio=UUID.randomUUID(), ajeno=UUID.randomUUID(), grupo=UUID.randomUUID();
    UUID lote=lote(ACTOR,2);
    estudianteSinMatricula(propio,"90122001");
    estudianteSinMatricula(ajeno,"90122002");
    db.update("INSERT INTO doc_siagie_grupos(id,anio,nivel,grado,seccion) VALUES(?,2026,'PRIMARIA',3,'Z9')",grupo);
    diagnostico(lote,1,"90122001","PERSONA, UNO","202601","Z9","TUTORA SINTÉTICA");
    diagnostico(lote,2,"90122002","PERSONA, DOS","202602","Z9","TUTORA SINTÉTICA");
    db.update("INSERT INTO doc_siagie_proceso(lote_id,posicion,grupo_id) VALUES(?,1,?),(?,2,?)",lote,grupo,lote,grupo);
    byte[] pdf="%PDF-1.7\nPrueba sintetica".getBytes(StandardCharsets.US_ASCII);
    UUID anterior=edicion(lote,propio,1,"a",1,true,pdf);
    UUID vigente=edicion(lote,propio,1,"a",2,true,pdf);
    UUID borrador=edicion(lote,propio,1,"a",3,false,pdf);
    UUID otraPersona=edicion(lote,ajeno,2,"b",1,true,pdf);
    org.mockito.Mockito.when(originales.leer(OriginalesSiagie.claveEdicion(vigente),pdf.length)).thenReturn(pdf);
    mvc.perform(get(PROPIOS)).andExpect(status().isUnauthorized());
    mvc.perform(get(PROPIOS).with(jwt().jwt(j->j.claim("tipo","DOCENTE")))).andExpect(status().isForbidden());
    mvc.perform(get(PROPIOS).with(jwt().jwt(j->j.tokenValue("revocada").claim("tipo","ESTUDIANTE")
        .claim("referencia_erp",propio.toString()).claim("documentos_propios",true)))).andExpect(status().isForbidden());
    var estudiante=jwt().jwt(j->j.tokenValue("habilitada").claim("tipo","ESTUDIANTE")
      .claim("referencia_erp",propio.toString()).claim("documentos_propios",true));
    mvc.perform(get(PROPIOS).with(estudiante)).andExpect(status().isOk())
      .andExpect(header().string("Cache-Control","no-store")).andExpect(jsonPath("$.length()").value(1))
      .andExpect(jsonPath("$[0].id").value(vigente.toString())).andExpect(jsonPath("$[0].numero").value(2));
    for (UUID noVisible : List.of(anterior,borrador,otraPersona))
      mvc.perform(get(PROPIOS+"/"+noVisible).with(estudiante)).andExpect(status().isNotFound());
    mvc.perform(get(PROPIOS+"/"+vigente).with(estudiante)).andExpect(status().isOk())
      .andExpect(header().string("Cache-Control","no-store")).andExpect(content().bytes(pdf));
    org.mockito.Mockito.verify(originales).leer(OriginalesSiagie.claveEdicion(vigente),pdf.length);
    org.mockito.Mockito.verifyNoMoreInteractions(originales);
  }


  @Test void certificadosCombinanBusquedaDeEstudiantesConGradoYSeccion() throws Exception {
    String ruta="/api/erp/v1/documentos/certificados-talleres/matriculas";
    var coordinacion=authentication(actor(ACTOR,"COORDINACION"));
    db.update("INSERT INTO ofe_anios(anio,actor_sub) VALUES(2028,?) ON CONFLICT DO NOTHING",ACTOR);
    for (int i=1;i<=3;i++) {
      UUID persona=UUID.randomUUID(), seccion=UUID.randomUUID();
      estudianteSinMatricula(persona,"0000982"+i);
      db.update("UPDATE per_personas SET nombres='Ángela',apellidos='Prueba Combinada' WHERE id=?",persona);
      db.update("INSERT INTO ofe_secciones(id,anio,nivel,grado,nombre) VALUES(?,2028,'PRIMARIA',?,?)",
          seccion,i==3?4:3,i==2?"B":"A");
      db.update("""
          INSERT INTO mat_matriculas(id,persona_id,anio,seccion_id,estado,creado_por,confirmado_en)
          VALUES(?,?,2028,?,'FINALIZADA','fixture',now())
          """,UUID.randomUUID(),persona,seccion);
    }
    mvc.perform(get(ruta+"/aula").param("anio","2028").param("nivel","PRIMARIA").param("grado","3").with(coordinacion))
        .andExpect(status().isOk()).andExpect(jsonPath("$.length()").value(2));
    mvc.perform(get(ruta+"/aula").param("anio","2028").param("nivel","PRIMARIA").param("grado","3")
        .param("buscar","angelA combinada").with(coordinacion))
        .andExpect(status().isOk()).andExpect(jsonPath("$.length()").value(2));
    mvc.perform(get(ruta+"/aula").param("anio","2028").param("nivel","PRIMARIA").param("grado","3")
        .param("seccion","B").param("buscar","00009822").with(coordinacion))
        .andExpect(status().isOk()).andExpect(jsonPath("$[0].seccion").value("B"));
    mvc.perform(get(ruta+"/aula").param("anio","2028").param("nivel","PRIMARIA").param("grado","3")
        .param("seccion","B").param("buscar","00009821").with(coordinacion))
        .andExpect(status().isOk()).andExpect(jsonPath("$.length()").value(0));
    mvc.perform(get(ruta).param("anio","2028").param("nivel","SECUNDARIA").param("buscar","angela").with(coordinacion))
        .andExpect(status().isOk()).andExpect(jsonPath("$.length()").value(0));
  }

  @Test void incorporaCodigoSiagieSinInventarDniYRegistraCarnetSoloConDeclaracion() throws Exception {
    configurar(true);
    String codigo="00000123456789012", carnet="00000987654321098";
    UUID lote=lote(ACTOR,5);
    diagnostico(lote,1,null,"Sol Nube, Aurora",codigo,"K4",null);
    diagnostico(lote,2,null,"Sol Nube, Aurora",codigo,"K4",null);
    diagnostico(lote,3,null,"Nombre Ajeno, Ana",codigo,"K4",null);
    diagnostico(lote,4,null,"Sin Identificador, Ana",null,"K4",null);
    diagnostico(lote,5,null,"Prueba Histórica, Elena",carnet,"K4",null);
    assertEquals("INCORPORADO",servicio.confirmar(ACTOR,lote,1,false).getFirst().estado());
    assertEquals("INCORPORADO",servicio.confirmar(ACTOR,lote,2,false).getFirst().estado());
    assertEquals("REVISION",servicio.confirmar(ACTOR,lote,3,false).getFirst().estado());
    assertEquals("REVISION",servicio.confirmar(ACTOR,lote,4,false).getFirst().estado());
    db.update("UPDATE doc_lotes_siagie SET modo_publicacion='AUTOMATICA' WHERE id=?",lote);
    db.update("""
        INSERT INTO doc_siagie_proceso(lote_id,posicion,estado,motivo)
        VALUES (?,3,'REVISION','Revisión de otro original'),(?,5,'REVISION','Documento pendiente')
        """,lote,lote);
    var actor=authentication(actor(ACTOR,"COORDINACION"));
    String posicion=RUTA+"/"+lote+"/archivos/5/incorporar";
    mvc.perform(post(posicion).with(authentication(actor("otro-operador","COORDINACION"))).with(csrf())
        .contentType(MediaType.APPLICATION_JSON).content("{\"codigoComoCe\":true}"))
        .andExpect(status().isNotFound());
    mvc.perform(post(posicion).with(actor).with(csrf()).contentType(MediaType.APPLICATION_JSON)
        .content("{}")).andExpect(status().isConflict());
    mvc.perform(post(posicion).with(actor).with(csrf()).contentType(MediaType.APPLICATION_JSON)
      .content("{\"codigoComoCe\":true}")).andExpect(status().isOk()).andExpect(jsonPath("$[0].estado").value("INCORPORADO"));
    db.update("UPDATE doc_archivos_siagie SET huella_documental=NULL WHERE lote_id=? AND posicion=5",lote);
    db.update("UPDATE doc_siagie_proceso SET estado='REVISION' WHERE lote_id=? AND posicion=5",lote);
    mvc.perform(post(posicion).with(actor).with(csrf()).contentType(MediaType.APPLICATION_JSON)
        .content("{\"codigoComoCe\":true}")).andExpect(status().isOk()).andExpect(jsonPath("$[0].estado").value("INCORPORADO"));
    assertEquals(1L,contar("""
        SELECT count(*) FROM doc_archivos_siagie WHERE lote_id=? AND posicion=5
          AND huella_documental=encode(sha256(convert_to(?,'UTF8')),'hex')
        """,lote,"2026|1234567|SIAGIE:"+carnet));
    assertEquals(1L,contar("SELECT count(*) FROM doc_siagie_proceso WHERE lote_id=? AND posicion=5 AND estado='EN_COLA' AND motivo IS NULL",lote));
    assertEquals(1L,contar("SELECT count(*) FROM doc_siagie_proceso WHERE lote_id=? AND posicion=3 AND estado='REVISION' AND motivo='Revisión de otro original'",lote));
    UUID persona=db.queryForObject("SELECT persona_id FROM doc_siagie_estudiantes WHERE codigo_siagie=?",UUID.class,codigo);
    assertEquals(0L,contar("SELECT count(*) FROM per_documentos WHERE persona_id=?",persona));
    assertEquals(1L,contar("SELECT count(*) FROM per_identificaciones_provisionales WHERE persona_id=?",persona));
    assertEquals(1L,contar("SELECT count(*) FROM mat_matriculas WHERE persona_id=? AND estado='FINALIZADA' AND origen_siagie_2026",persona));
    assertEquals(1L,contar("SELECT count(*) FROM doc_siagie_cuentas WHERE persona_id=? AND usuario=?",persona,codigo));
    assertEquals(1L,contar("SELECT count(*) FROM per_documentos WHERE tipo_codigo='CE' AND numero_normalizado=?",carnet));
    assertEquals(1L,contar("SELECT count(*) FROM doc_siagie_documentos_declarados WHERE lote_id=? AND posicion=5",lote));
    assertEquals(1,certificados.buscar(2026,codigo,null).size());
    integracion.ejecutar();
    assertTrue(ENVIOS.get("/api/identidad/integracion/v1/cuentas/"+persona+"/ESTUDIANTE/siagie")
        .contains("\"codigoSiagie\":true"));
  }

  @Test void certificadosReconocenNombresCompletosDeMatriculasHistoricasSiagie() throws Exception {
    String ruta="/api/erp/v1/documentos/certificados-talleres/importar";
    var coordinacion=authentication(actor(ACTOR,"COORDINACION"));
    configurar(true);
    UUID lote=lote(ACTOR,2);
    diagnostico(lote,1,"90061041","Pérez de la Peña, Álvaro José","641","K9",null);
    diagnostico(lote,2,"90061042","Pérez de la Peña, Álvaro José","642","K8",null);
    assertEquals("INCORPORADO",servicio.confirmar(ACTOR,lote,1,false).getFirst().estado());
    UUID matricula=db.queryForObject("""
        SELECT matricula_id FROM doc_siagie_incorporaciones WHERE lote_id=? AND posicion=1
        """,UUID.class,lote);
    assertEquals("FINALIZADA",db.queryForObject(
        "SELECT estado FROM mat_matriculas WHERE id=? AND origen_siagie_2026",String.class,matricula));
    assertEquals(matricula,certificados.buscar(2026,"Álvaro Pérez",null).getFirst().id());

    var archivo=new org.springframework.mock.web.MockMultipartFile("archivo","sintetico.xlsx",null,excelTalleres(
        List.of("ÁLVARO JOSÉ PÉREZ DE LA PEÑA","Ajedrez, Francés"),
        List.of("PÉREZ DE LA PEÑA, ÁLVARO JOSÉ","Robótica"),
        List.of("PÉREZ DE LA PEÑA ÁLVARO JOSÉ","Ajedrez"),
        List.of("Pérez de la Peña, Álvaro José","Francés"),
        List.of(" perez\u00a0de   la peña \u202f,\u2003alvaro jose ","Robótica"),
        List.of("Pérez de la Peña, Álvaro","Ajedrez"),
        List.of("Pérez de la Peña, José Álvaro","Ajedrez"),
        List.of("José Álvaro Peña de la Pérez","Ajedrez"),
        List.of("Jose Peñá   Pérez Álbaro, de la","Francés, Robótica"),
        List.of("Persona Ficticia Sin Registro","Francés"),
        List.of("José Pána de la Pérez, Álbaros","Ajedrez")));
    mvc.perform(multipart(ruta).file(archivo).param("anio","2026").with(coordinacion).with(csrf()))
        .andExpect(status().isOk()).andExpect(jsonPath("$.length()").value(13))
        .andExpect(jsonPath("$[0].error").doesNotExist()).andExpect(jsonPath("$[1].error").doesNotExist())
        .andExpect(jsonPath("$[2].error").doesNotExist())
        .andExpect(jsonPath("$[2].candidatos[0].id").value(matricula.toString()))
        .andExpect(jsonPath("$[2].nivel").value("PRIMARIA")).andExpect(jsonPath("$[2].grado").value(3))
        .andExpect(jsonPath("$[2].seccion").value("K9"))
        .andExpect(jsonPath("$[3].error").value("Esta inscripción se repite en el Excel."))
        .andExpect(jsonPath("$[4].error").value("Esta inscripción se repite en el Excel."))
        .andExpect(jsonPath("$[5].error").value("Esta inscripción se repite en el Excel."))
        .andExpect(jsonPath("$[6].matricula").doesNotExist())
        .andExpect(jsonPath("$[6].candidatos[0].id").value(matricula.toString()))
        .andExpect(jsonPath("$[6].error").value("Estudiante no encontrado. Revisa las sugerencias."))
        .andExpect(jsonPath("$[7].matricula.id").value(matricula.toString()))
        .andExpect(jsonPath("$[8].matricula.id").value(matricula.toString()))
        .andExpect(jsonPath("$[9].matricula").doesNotExist())
        .andExpect(jsonPath("$[9].candidatos[0].id").value(matricula.toString()))
        .andExpect(jsonPath("$[10].matricula").doesNotExist())
        .andExpect(jsonPath("$[11].error").value("Estudiante no encontrado."))
        .andExpect(jsonPath("$[11].candidatos").isEmpty())
        .andExpect(jsonPath("$[12].matricula").doesNotExist())
        .andExpect(jsonPath("$[12].candidatos[0].id").value(matricula.toString()));
    mvc.perform(multipart(ruta).file(archivo).param("anio","2027").with(coordinacion).with(csrf()))
        .andExpect(status().isOk()).andExpect(jsonPath("$[2].candidatos").isEmpty())
        .andExpect(jsonPath("$[2].error").value("El estudiante no tiene una matrícula elegible en el periodo seleccionado."));

    assertEquals("INCORPORADO",servicio.confirmar(ACTOR,lote,2,false).getFirst().estado());
    var resultado=certificados.revisar(2026,new java.io.ByteArrayInputStream(excelTalleres(
        List.of("Pérez de la Peña, Álvaro José","Ajedrez")))).getFirst();
    assertEquals(2,resultado.candidatos().size());
    assertNull(resultado.matricula());
    assertNull(resultado.grado());
    assertTrue(resultado.error().startsWith("Coincidencia ambigua"));
  }

  @Test void certificadosCorrigenTodosLosTalleresDeUnaFilaRevalidandoPeriodoYDuplicados() throws Exception {
    String ruta="/api/erp/v1/documentos/certificados-talleres/importar/corregir";
    var coordinacion=authentication(actor(ACTOR,"COORDINACION"));
    var direccion=authentication(actor("direccion-sintetica","DIRECCION"));
    configurar(true);
    UUID lote=lote(ACTOR,1);
    diagnostico(lote,1,"90061043","Salas Ponce, Ana Ana Luz","643","K7",null);
    assertEquals("INCORPORADO",servicio.confirmar(ACTOR,lote,1,false).getFirst().estado());
    UUID matricula=db.queryForObject("SELECT matricula_id FROM doc_siagie_incorporaciones WHERE lote_id=? AND posicion=1",
        UUID.class,lote);
    var exacta=certificados.revisar(2026,new java.io.ByteArrayInputStream(excelTalleres(
        List.of("Ponce Ana, Luz Ana Salas","Ajedrez")))).getFirst();
    assertEquals(matricula,exacta.matricula().id());
    assertNull(exacta.error());
    var incompleta=certificados.revisar(2026,new java.io.ByteArrayInputStream(excelTalleres(
        List.of("Ana Luz Ponce Salas","Ajedrez, Robótica"))));
    assertEquals(2,incompleta.size());
    for (var combinacion:incompleta) {
      assertNull(combinacion.matricula());
      assertEquals(matricula,combinacion.candidatos().getFirst().id());
    }

    UUID ajedrez=certificados.talleres(2026).stream().filter(t->t.nombre().equals("Ajedrez")).findFirst().orElseThrow().id();
    certificados.crear(2026,matricula,ajedrez,ACTOR);
    var datos=Map.of("anio",2026,"fila",2,"matricula",matricula,"talleres",List.of("Ajedrez","Robótica","robotica","Taller inventado"));
    byte[] cuerpo=json.writeValueAsBytes(datos);
    mvc.perform(post(ruta).with(coordinacion).contentType(MediaType.APPLICATION_JSON).content(cuerpo))
        .andExpect(status().isForbidden());
    mvc.perform(post(ruta).with(authentication(actor("estudiante-sintetico","ESTUDIANTE"))).with(csrf())
        .contentType(MediaType.APPLICATION_JSON).content(cuerpo)).andExpect(status().isForbidden());
    mvc.perform(post(ruta).with(direccion).with(csrf()).contentType(MediaType.APPLICATION_JSON).content(cuerpo))
        .andExpect(status().isOk()).andExpect(header().string("Cache-Control","no-store"))
        .andExpect(jsonPath("$.length()").value(4))
        .andExpect(jsonPath("$[0].error").value("Ya existe un certificado para el estudiante, taller y periodo."))
        .andExpect(jsonPath("$[1].nombre").value(exacta.matricula().nombre()))
        .andExpect(jsonPath("$[1].matricula.id").value(matricula.toString()))
        .andExpect(jsonPath("$[1].nivel").value("PRIMARIA"))
        .andExpect(jsonPath("$[1].grado").value(3)).andExpect(jsonPath("$[1].seccion").value("K7"))
        .andExpect(jsonPath("$[1].error").doesNotExist())
        .andExpect(jsonPath("$[2].error").value("Esta inscripción se repite en el Excel."))
        .andExpect(jsonPath("$[3].error").value("Taller inexistente."));
    mvc.perform(post(ruta).with(coordinacion).with(csrf()).contentType(MediaType.APPLICATION_JSON)
        .content(json.writeValueAsBytes(Map.of("anio",2027,"fila",2,"matricula",matricula,"talleres",List.of("Ajedrez")))))
        .andExpect(status().isBadRequest());
    assertEquals(1L,contar("SELECT count(*) FROM doc_certificados_taller WHERE matricula_id=?",matricula));
  }

  @Test void certificadosImportanEmitenPublicanYRestringenLectura() throws Exception {
    final String ruta="/api/erp/v1/documentos/certificados-talleres";
    final String propios=PROPIOS+"/certificados";
    var coordinacion=authentication(actor(ACTOR,"COORDINACION"));
    UUID estudiante=UUID.randomUUID(), otro=UUID.randomUUID(), seccion=UUID.randomUUID();
    db.update("INSERT INTO ofe_anios(anio,actor_sub) VALUES(2026,?) ON CONFLICT DO NOTHING",ACTOR);
    db.update("INSERT INTO ofe_secciones(id,anio,nivel,grado,nombre) VALUES(?,2026,'PRIMARIA',3,'C8')",seccion);
    estudianteSinMatricula(estudiante,"00009201");
    estudianteSinMatricula(otro,"00009202");
    db.update("UPDATE per_personas SET nombres='Érica',apellidos='Modelo' WHERE id=?",estudiante);
    UUID matricula=UUID.randomUUID();
    db.update("""
        INSERT INTO mat_matriculas(id,persona_id,anio,seccion_id,estado,creado_por,confirmado_en)
        VALUES(?,?,2026,?,'FINALIZADA','fixture',now()),(?,?,2026,?,'FINALIZADA','fixture',now())
        """,matricula,estudiante,seccion,UUID.randomUUID(),otro,seccion);
    var catalogo=certificados.talleres(2026);
    assertEquals(List.of("Ajedrez","Francés","Robótica"),catalogo.stream().map(CertificadosTaller.Taller::nombre).toList());
    assertTrue(catalogo.stream().allMatch(t->t.niveles().equals(List.of("PRIMARIA","SECUNDARIA"))));
    assertTrue(certificados.talleres(2027).isEmpty());
    var ajedrez=catalogo.getFirst();
    var frances=catalogo.get(1);
    var exclusivo=UUID.randomUUID();
    db.update("INSERT INTO doc_talleres(id,nombre,clave,creado_por) VALUES(?,'Prueba de ámbito','prueba ambito','fixture')",exclusivo);
    db.update("INSERT INTO doc_talleres_ambitos(taller_id,anio,nivel) VALUES(?,2026,'SECUNDARIA')",exclusivo);
    UUID sinMatricula=UUID.randomUUID();
    estudianteSinMatricula(sinMatricula,"00009204");
    db.update("UPDATE per_personas SET nombres='Sin',apellidos='Matrícula' WHERE id=?",sinMatricula);
    mvc.perform(get(ruta+"/matriculas/aula").param("anio","2026").param("nivel","PRIMARIA")
        .param("grado","3").param("seccion","C8").with(coordinacion))
        .andExpect(status().isOk()).andExpect(jsonPath("$.length()").value(2));
    mvc.perform(get(ruta+"/matriculas/aula").param("anio","2026").param("nivel","PRIMARIA")
        .param("grado","3").param("seccion","C8")).andExpect(status().isUnauthorized());
    mvc.perform(get(ruta+"/matriculas/aula").param("anio","2026").param("nivel","SECUNDARIA")
        .param("grado","6").param("seccion","A").with(coordinacion)).andExpect(status().isBadRequest());
    var cuenta=jwt().jwt(j->j.tokenValue("habilitada").claim("tipo","ESTUDIANTE")
        .claim("referencia_erp",estudiante.toString()).claim("documentos_propios",true));
    var ajena=jwt().jwt(j->j.tokenValue("habilitada").claim("tipo","ESTUDIANTE")
        .claim("referencia_erp",otro.toString()).claim("documentos_propios",true));
    var tallerArchivo=new org.springframework.mock.web.MockMultipartFile("archivo","talleres.xlsx",
        "application/vnd.openxmlformats-officedocument.spreadsheetml.sheet",excelTalleres(
          List.of("  eRiCa   modelo ","Ajedrez, , Frances, AJEDREZ"),
          List.of("Modelo Érica","AJEDREZ"),
          List.of("Persona Sintética","Ajedrez"),
          List.of("Érica Mod","Ajedrez"),
          List.of("Sin Matricula","Ajedrez"),
          List.of("Érica Modelo","Teatro"),
          List.of("Érica Modelo","Prueba de ambito"),
          List.of("Érica Modelo",""),
          List.of("","Ajedrez"),
          List.of("Érica Modelo","Robótica","Primaria")));
    mvc.perform(multipart(ruta+"/importar").file(tallerArchivo).param("anio","2026").with(coordinacion).with(csrf()))
        .andExpect(status().isOk()).andExpect(jsonPath("$.length()").value(12))
        .andExpect(jsonPath("$[0].candidatos[0].id").value(matricula.toString()))
        .andExpect(jsonPath("$[0].nivel").value("PRIMARIA")).andExpect(jsonPath("$[0].grado").value(3))
        .andExpect(jsonPath("$[0].seccion").value("C8"))
        .andExpect(jsonPath("$[1].tallerId").value(frances.id().toString()))
        .andExpect(jsonPath("$[2].error").value("Esta inscripción se repite en el Excel."))
        .andExpect(jsonPath("$[3].error").value("Esta inscripción se repite en el Excel."))
        .andExpect(jsonPath("$[4].error").doesNotExist())
        .andExpect(jsonPath("$[5].error").value("Estudiante no encontrado."))
        .andExpect(jsonPath("$[6].error").value("El estudiante no tiene una matrícula elegible en el periodo seleccionado."))
        .andExpect(jsonPath("$[7].error").value("Taller inexistente."))
        .andExpect(jsonPath("$[8].error").value("El taller no está autorizado para el nivel de la matrícula."))
        .andExpect(jsonPath("$[9].error").value("Indica al menos un taller."))
        .andExpect(jsonPath("$[10].error").value("Indica el nombre completo."))
        .andExpect(jsonPath("$[11].error").value("La fila contiene datos fuera de las dos columnas permitidas."));
    mvc.perform(multipart(ruta+"/importar").file(tallerArchivo).param("anio","2027").with(coordinacion).with(csrf()))
        .andExpect(status().isOk()).andExpect(jsonPath("$[0].candidatos").isEmpty())
        .andExpect(jsonPath("$[0].error").value("El estudiante no tiene una matrícula elegible en el periodo seleccionado."));
    var antiguo=new org.springframework.mock.web.MockMultipartFile("archivo","antiguo.xlsx",null,
        excelTalleresConCabecera(List.of("Nombre completo","Talleres","Nivel","Grado","Sección"),List.of("Érica Modelo","Ajedrez")));
    mvc.perform(multipart(ruta+"/importar").file(antiguo).param("anio","2026").with(coordinacion).with(csrf()))
        .andExpect(status().isBadRequest());
    var activo=certificados.crear(2026,matricula,ajedrez.id(),ACTOR);
    assertEquals("Ya existe un certificado para el estudiante, taller y periodo.",certificados.revisar(2026,
        new java.io.ByteArrayInputStream(excelTalleres(List.of("Érica Modelo","Ajedrez")))).getFirst().error());
    certificados.eliminar(activo,ACTOR);
    UUID homonima=UUID.randomUUID();
    estudianteSinMatricula(homonima,"00009203");
    db.update("UPDATE per_personas SET nombres='ERICA',apellidos='MODELO' WHERE id=?",homonima);
    db.update("""
        INSERT INTO mat_matriculas(id,persona_id,anio,seccion_id,estado,creado_por,confirmado_en)
        VALUES(?,?,2026,?,'FINALIZADA','fixture',now())
        """,UUID.randomUUID(),homonima,seccion);
    var ambiguo=certificados.revisar(2026,new java.io.ByteArrayInputStream(excelTalleres(
        List.of("Érica Modelo","Ajedrez")))).getFirst();
    assertEquals(2,ambiguo.candidatos().size());
    assertTrue(ambiguo.error().startsWith("Coincidencia ambigua"));
    assertEquals(0L,contar("SELECT count(*) FROM doc_certificados_taller WHERE matricula_id=? AND retirado_en IS NULL",matricula));

    Map<String,byte[]> objetos=new ConcurrentHashMap<>();
    org.mockito.Mockito.doAnswer(i->{objetos.put(i.getArgument(1),i.getArgument(3)); return null;})
        .when(almacenCertificados).guardar(org.mockito.ArgumentMatchers.eq("bbs-talleres-privado"),
          org.mockito.ArgumentMatchers.anyString(),org.mockito.ArgumentMatchers.anyString(),org.mockito.ArgumentMatchers.any(byte[].class));
    org.mockito.Mockito.when(almacenCertificados.leer(org.mockito.ArgumentMatchers.eq("bbs-talleres-privado"),
        org.mockito.ArgumentMatchers.anyString(),org.mockito.ArgumentMatchers.anyInt())).thenAnswer(i->objetos.get(i.getArgument(1)));
    UUID plantilla=UUID.randomUUID();
    byte[] modelo;
    try (var pdf=new org.apache.pdfbox.pdmodel.PDDocument(); var salida=new java.io.ByteArrayOutputStream()) {
      pdf.addPage(new org.apache.pdfbox.pdmodel.PDPage(new org.apache.pdfbox.pdmodel.common.PDRectangle(1064.9f,765.4f)));
      pdf.save(salida);
      modelo=salida.toByteArray();
    }
    var imagen=new java.awt.image.BufferedImage(30,20,java.awt.image.BufferedImage.TYPE_INT_ARGB);
    imagen.setRGB(15,10,0xff0000ff);
    var salida=new java.io.ByteArrayOutputStream();
    javax.imageio.ImageIO.write(imagen,"png",salida);
    byte[] firma=salida.toByteArray();
    db.update("""
        INSERT INTO doc_certificado_plantillas(id,anio,modelo_sha256,modelo_bytes,firma_sha256,firma_bytes,registrada_por)
        VALUES(?,2026,?,?,?,?,'fixture')
        """,plantilla,CertificadoTallerPdf.huella(modelo),modelo.length,CertificadoTallerPdf.huella(firma),firma.length);
    objetos.put("modelos/"+plantilla+".pdf",modelo);
    objetos.put("firmas/"+plantilla+".png",firma);
    for (String rol:List.of("DIRECCION","COORDINACION","ADMINISTRADOR")) {
      var solicitud=multipart(ruta+"/plantilla").file("modelo",modelo).file("firma",firma)
          .with(authentication(actor("gestor-"+rol,rol))).with(csrf());
      // El PDF sintético alcanza la validación del original solo para los dos gestores.
      mvc.perform(solicitud).andExpect("ADMINISTRADOR".equals(rol)?status().isForbidden():status().isBadRequest());
    }

    var lote=Map.of("anio",2026,"inscripciones",List.of(Map.of("matricula",matricula,"taller",ajedrez.id()),
        Map.of("matricula",matricula,"taller",ajedrez.id()),Map.of("matricula",matricula,"taller",frances.id())));
    String cuerpo=mvc.perform(post(ruta+"/borradores").with(coordinacion).with(csrf())
        .contentType(MediaType.APPLICATION_JSON).content(json.writeValueAsString(lote)))
        .andExpect(status().isOk()).andExpect(jsonPath("$[1].error").isString())
        .andExpect(jsonPath("$[2].id").isString()).andReturn().getResponse().getContentAsString();
    UUID id=UUID.fromString(json.readTree(cuerpo).get(0).get("id").asText());
    mvc.perform(get(propios).with(cuenta)).andExpect(jsonPath("$.length()").value(0));
    mvc.perform(get(ruta).param("anio","2026").with(cuenta)).andExpect(status().isForbidden());
    mvc.perform(post(ruta+"/"+id+"/emitir").with(coordinacion).contentType(MediaType.APPLICATION_JSON)
        .content("{\"revision\":1}")).andExpect(status().isForbidden());

    assertFalse(certificados.plantillaDisponible(2026));
    mvc.perform(post(ruta+"/"+id+"/emitir").with(coordinacion).with(csrf()).contentType(MediaType.APPLICATION_JSON)
        .content("{\"revision\":1}")).andExpect(status().isConflict());
    db.update("UPDATE doc_certificado_plantillas SET geometria=2 WHERE id=?",plantilla);
    UUID edicion=certificados.emitir(id,1,ACTOR);
    assertEquals(edicion,certificados.emitir(id,1,ACTOR));
    try (var emitido=org.apache.pdfbox.Loader.loadPDF(certificados.pdfErp(id,edicion))) {
      String texto=new org.apache.pdfbox.text.PDFTextStripper().getText(emitido);
      assertTrue(texto.contains("Érica Modelo"));
      assertTrue(texto.contains("3.º de Primaria, sección C8"));
      assertTrue(texto.contains("Ajedrez"));
      assertTrue(texto.contains("Trujillo, 30 de diciembre de 2026."));
      var imagenes=emitido.getPage(0).getResources().getXObjectNames().iterator();
      assertTrue(imagenes.hasNext());
      assertInstanceOf(org.apache.pdfbox.pdmodel.graphics.image.PDImageXObject.class,emitido.getPage(0).getResources().getXObject(imagenes.next()));
      assertFalse(imagenes.hasNext());
    }
    mvc.perform(get(propios+"/"+edicion).with(cuenta)).andExpect(status().isNotFound());
    certificados.publicar(id,edicion,ACTOR);
    var publicadoEn=certificados.historial(id).getFirst().publicadaEn();
    certificados.publicar(id,edicion,ACTOR);
    assertEquals(publicadoEn,certificados.historial(id).getFirst().publicadaEn());
    mvc.perform(get(propios)).andExpect(status().isUnauthorized());
    mvc.perform(get(propios).with(cuenta)).andExpect(status().isOk()).andExpect(header().string("Cache-Control","no-store"))
        .andExpect(jsonPath("$[0].id").value(edicion.toString()));
    mvc.perform(get(propios+"/"+edicion).with(ajena)).andExpect(status().isNotFound());
    mvc.perform(get(propios+"/"+edicion).with(cuenta)).andExpect(status().isOk())
        .andExpect(content().contentType(MediaType.APPLICATION_PDF));
    certificados.corregir(id,1,"Cambio verificado","fixture");
    UUID segunda=certificados.emitir(id,2,ACTOR);
    mvc.perform(get(propios+"/"+segunda).with(cuenta)).andExpect(status().isNotFound());
    mvc.perform(get(propios+"/"+edicion).with(cuenta)).andExpect(status().isOk());
    certificados.publicar(id,segunda,ACTOR);
    mvc.perform(get(propios+"/"+edicion).with(cuenta)).andExpect(status().isNotFound());
    mvc.perform(get(propios+"/"+segunda).with(cuenta)).andExpect(status().isOk());
    objetos.put("ediciones/"+segunda+".pdf",new byte[]{1});
    mvc.perform(get(propios+"/"+segunda).with(cuenta)).andExpect(status().isServiceUnavailable());

    mvc.perform(get(ruta).param("anio","2026").with(coordinacion)).andExpect(status().isBadRequest());
    mvc.perform(get(ruta+"/resumen").param("anio","2026").with(coordinacion))
        .andExpect(status().isOk()).andExpect(jsonPath("$.entregados").value(1));
    mvc.perform(get(ruta).param("anio","2026").param("nivel","PRIMARIA").param("grado","3").param("seccion","C8")
        .param("taller",ajedrez.id().toString()).with(coordinacion))
        .andExpect(status().isOk()).andExpect(jsonPath("$.total").value(1)).andExpect(jsonPath("$.filas[0].id").value(id.toString()));
    mvc.perform(delete(ruta+"/"+id).with(coordinacion).with(csrf())).andExpect(status().isNoContent());
    mvc.perform(get(propios+"/"+segunda).with(cuenta)).andExpect(status().isNotFound());
    mvc.perform(get(ruta+"/"+id+"/ediciones/"+segunda+"/pdf").with(coordinacion)).andExpect(status().isNotFound());
    assertEquals(2,contar("SELECT count(*) FROM doc_certificado_ediciones WHERE certificado_id=?",id));
    assertEquals(ACTOR,db.queryForObject("SELECT retirado_por FROM doc_certificados_taller WHERE id=?",String.class,id));

    var nueva=Map.of("anio",2026,"matricula",matricula,"taller",ajedrez.id());
    String respuesta=mvc.perform(post(ruta).with(coordinacion).with(csrf()).contentType(MediaType.APPLICATION_JSON)
        .content(json.writeValueAsString(nueva))).andExpect(status().isOk()).andExpect(jsonPath("$.edicion").isString())
        .andReturn().getResponse().getContentAsString();
    var nuevaId=json.readTree(respuesta).get("id").asText();
    assertNotEquals(id.toString(),nuevaId);
    mvc.perform(post(ruta).with(coordinacion).with(csrf()).contentType(MediaType.APPLICATION_JSON)
        .content(json.writeValueAsString(nueva))).andExpect(status().isConflict());
    mvc.perform(delete(ruta+"/"+nuevaId).with(coordinacion).with(csrf())).andExpect(status().isNoContent());

    var carga=Map.of("anio",2026,"inscripciones",List.of(Map.of("matricula",matricula,"taller",frances.id()),
        Map.of("matricula",matricula,"taller",exclusivo),Map.of("matricula",matricula,"taller",frances.id())));
    String loteCreado=mvc.perform(post(ruta+"/crear-lote").with(coordinacion).with(csrf())
        .contentType(MediaType.APPLICATION_JSON).content(json.writeValueAsString(carga)))
        .andExpect(status().isOk()).andExpect(jsonPath("$[0].certificado.edicion").isString())
        .andExpect(jsonPath("$[1].error").value("El taller no está autorizado para ese nivel y periodo."))
        .andExpect(jsonPath("$[1].duplicado").value(false)).andExpect(jsonPath("$[2].duplicado").value(true))
        .andReturn().getResponse().getContentAsString();
    var francesCreado=json.readTree(loteCreado).get(0).get("certificado");
    var entregas=List.of(Map.of("id",francesCreado.get("id").asText(),"edicion",francesCreado.get("edicion").asText()),
        Map.of("id",UUID.randomUUID(),"edicion",UUID.randomUUID()));
    mvc.perform(post(ruta+"/publicar-lote").with(coordinacion).with(csrf())
        .contentType(MediaType.APPLICATION_JSON).content(json.writeValueAsString(entregas)))
        .andExpect(status().isOk()).andExpect(jsonPath("$[0].error").doesNotExist()).andExpect(jsonPath("$[1].error").isString());
    mvc.perform(get(propios+"/"+francesCreado.get("edicion").asText()).with(cuenta)).andExpect(status().isOk());

    var inicio=new CountDownLatch(1);
    java.util.concurrent.Callable<CertificadosTaller.Certificado> emitirConcurrente=()->{
      inicio.await();
      try { return certificados.crearListo(2026,matricula,catalogo.get(2).id(),ACTOR); }
      catch (CertificadosTaller.CertificadoDuplicado duplicado) { return null; }
    };
    try (var hilos=Executors.newFixedThreadPool(2)) {
      var primera=hilos.submit(emitirConcurrente);
      var otra=hilos.submit(emitirConcurrente);
      inicio.countDown();
      var primero=primera.get(15,TimeUnit.SECONDS);
      var segundo=otra.get(15,TimeUnit.SECONDS);
      assertTrue((primero==null) != (segundo==null));
      certificados.eliminar((primero!=null?primero:segundo).id(),ACTOR);
    }

    for (int i=1;i<=15;i++) {
      UUID tallerPrueba=UUID.randomUUID(), certificadoPrueba=UUID.randomUUID();
      db.update("INSERT INTO doc_talleres(id,nombre,clave,creado_por) VALUES(?,?,?,'prueba')",
          tallerPrueba,"Paginación "+i,"paginacion "+i);
      db.update("""
          INSERT INTO doc_certificados_taller(id,estudiante_id,matricula_id,taller_id,anio,creado_por)
          VALUES(?,?,?,?,2026,'prueba')
          """,certificadoPrueba,estudiante,matricula,tallerPrueba);
      db.update("""
          INSERT INTO doc_certificado_ediciones(id,certificado_id,numero,plantilla_id,estudiante_nombre,taller_nombre,
             nivel,grado,seccion,bytes,sha256,emitida_por)
          VALUES(?,?,1,?,'Prueba','Actividad','PRIMARIA',3,'C8',1,?,'prueba')
          """,UUID.randomUUID(),certificadoPrueba,plantilla,"0".repeat(64));
    }
    mvc.perform(get(ruta).param("anio","2026").param("nivel","PRIMARIA").with(coordinacion))
        .andExpect(status().isOk()).andExpect(jsonPath("$.total").value(16)).andExpect(jsonPath("$.filas.length()").value(15));
    mvc.perform(get(ruta).param("anio","2026").param("nivel","PRIMARIA").param("pagina","2").with(coordinacion))
        .andExpect(status().isOk()).andExpect(jsonPath("$.pagina").value(2)).andExpect(jsonPath("$.filas.length()").value(1));
  }

  @SafeVarargs
  private static byte[] excelTalleres(List<String>... filas) throws Exception {
    return excelTalleresConCabecera(List.of("Nombre completo","Talleres"),filas);
  }

  @SafeVarargs
  private static byte[] excelTalleresConCabecera(List<String> cabecera,List<String>... filas) throws Exception {
    try (var libro=new org.apache.poi.xssf.usermodel.XSSFWorkbook(); var salida=new java.io.ByteArrayOutputStream()) {
      var hoja=libro.createSheet();
      var primera=hoja.createRow(0);
      for (int i=0;i<cabecera.size();i++) primera.createCell(i).setCellValue(cabecera.get(i));
      for (int i=0;i<filas.length;i++) {
        var fila=hoja.createRow(i+1);
        for (int j=0;j<filas[i].size();j++) fila.createCell(j).setCellValue(filas[i].get(j));
      }
      libro.write(salida);
      return salida.toByteArray();
    }
  }

  private void estudianteSinMatricula(UUID persona,String dni) {
    db.update("""
      WITH persona AS (
        INSERT INTO per_personas(id,nombres,apellidos,fecha_nacimiento)
        VALUES(?,'Persona','Sintética',DATE '2016-01-01') RETURNING id
      ), condicion AS (
        INSERT INTO per_condiciones(id,persona_id,tipo) SELECT ?,id,'ESTUDIANTE' FROM persona
      )
      INSERT INTO per_documentos(id,persona_id,tipo_codigo,pais_emisor,numero,numero_normalizado,principal)
        SELECT ?,id,'DNI','PE',?,?,true FROM persona
      """,persona,UUID.randomUUID(),UUID.randomUUID(),dni,dni);
  }

  private UUID edicion(UUID lote,UUID persona,int posicion,String huella,int numero,boolean publica,byte[] pdf) throws Exception {
    UUID id=UUID.randomUUID();
    db.update("""
      INSERT INTO doc_siagie_ediciones(id,huella_documental,numero,lote_id,posicion,estudiante_id,firmas,
        ajustes,sha256,bytes,creado_por,publicado_por,publicado_en)
      VALUES(?,?,?,?,?,?,ARRAY[?::uuid,?::uuid],'{}'::jsonb,?,?,?,CASE WHEN ? THEN 'sintético' END,CASE WHEN ? THEN now() END)
      """,id,huella.repeat(64),numero,lote,posicion,persona,UUID.randomUUID(),UUID.randomUUID(),
      java.util.HexFormat.of().formatHex(java.security.MessageDigest.getInstance("SHA-256").digest(pdf)),
      pdf.length,ACTOR,publica,publica);
    return id;
  }
  @Autowired IntegracionInstitucional integracion;
  @Autowired AsistenciaService asistencia;

  @Test void confirmaPorLoteYEnParaleloSinProyectarHistoriaYPermiteIngresoOrdinario() throws Exception {
    String dni="90060001";
    UUID lote=lote(ACTOR,3);
    diagnostico(lote,1,dni,"sinapellido, NOMBRE","101","H1","Docente Uno, Juana");
    diagnostico(lote,2,dni,"Otros, Nombres","102","H2","Docente Dos, Elena");
    diagnostico(lote,3,"90060002","Estudiante, Segundo","103","H2",null);
    String ruta=RUTA+"/"+lote;
    var coord=authentication(actor(ACTOR,"COORDINACION"));
    mvc.perform(post(ruta+"/incorporar").with(authentication(actor("otro","DIRECCION"))).with(csrf()))
        .andExpect(status().isNotFound());
    mvc.perform(post(ruta+"/incorporar").with(authentication(actor(ACTOR,"ESTUDIANTE"))).with(csrf()))
        .andExpect(status().isForbidden());
    mvc.perform(put(RUTA+"/configuracion-incorporacion").with(coord).with(csrf())
        .contentType(MediaType.APPLICATION_JSON).content("{\"habilitado\":false}")).andExpect(status().isOk());
    mvc.perform(post(ruta+"/incorporar").with(coord).with(csrf())).andExpect(status().isConflict());
    assertEquals(0,contar("SELECT count(*) FROM doc_siagie_incorporaciones WHERE lote_id=?",lote));
    configurar(true);

    var inicio=new CountDownLatch(1);
    try (var ejecutor=Executors.newFixedThreadPool(2)) {
      var tareas=List.of(1,2).stream().map(i -> ejecutor.submit(() -> {
        inicio.await();
        return servicio.confirmar(ACTOR,lote,1,false).getFirst().estado();
      })).toList();
      inicio.countDown();
      for (var tarea : tareas) assertEquals("INCORPORADO",tarea.get(15,TimeUnit.SECONDS));
    }
    mvc.perform(post(ruta+"/incorporar").with(coord).with(csrf())).andExpect(status().isOk())
        .andExpect(jsonPath("$[0].estado").value("INCORPORADO"))
        .andExpect(jsonPath("$[1].estado").value("REVISION"))
        .andExpect(jsonPath("$[2].estado").value("INCORPORADO"));

    UUID persona=db.queryForObject("SELECT persona_id FROM per_documentos WHERE numero_normalizado=?",UUID.class,dni);
    UUID historia=db.queryForObject("SELECT id FROM mat_matriculas WHERE persona_id=? AND origen_siagie_2026",UUID.class,persona);
    UUID historica=db.queryForObject("SELECT seccion_id FROM mat_matriculas WHERE id=?",UUID.class,historia);
    assertEquals(1,contar("SELECT count(*) FROM mat_matriculas WHERE persona_id=?",persona));
    assertEquals(2,contar("SELECT count(*) FROM doc_siagie_incorporaciones WHERE lote_id=?",lote));
    assertEquals(1,contar("""
        SELECT count(*) FROM doc_siagie_incorporaciones i JOIN doc_siagie_tutores t ON t.id=i.tutor_id
        WHERE i.lote_id=? AND t.persona_id IS NULL AND t.datos_pendientes
        """,lote));
    assertEquals(1,contar("SELECT count(*) FROM doc_siagie_estudiantes WHERE persona_id=? AND fecha_nacimiento_pendiente",persona));
    assertEquals(0,contar("SELECT count(*) FROM mat_tramos_asistencia WHERE matricula_id=?",historia));
    assertEquals(0,contar("SELECT count(*) FROM ast_registros WHERE persona_id=?",persona));
    assertEquals(List.of(),asistencia.anios(persona));
    assertEquals(0,contar("SELECT count(*) FROM asi_asignaciones WHERE seccion_id=?",historica));

    UUID seccionAbierta=oferta(2026,"A");
    UUID seccion2027=oferta(2027,"A");
    UUID loteCompartido=lote(ACTOR,1);
    diagnostico(loteCompartido,1,"90060003","Compartida, Persona","104","A",null);
    assertEquals("INCORPORADO",servicio.confirmar(ACTOR,loteCompartido,1,false).getFirst().estado());
    UUID personaCompartida=db.queryForObject("SELECT persona_id FROM per_documentos WHERE numero_normalizado='90060003'",UUID.class);
    integracion.ejecutar();
    long total=contar("SELECT count(*) FROM erp_solicitudes_externas");
    integracion.ejecutar();
    assertEquals(total,contar("SELECT count(*) FROM erp_solicitudes_externas"));
    assertEquals(0,contar("SELECT count(*) FROM erp_solicitudes_externas WHERE sistema='AULA' AND entidad_id IN (?,?)",persona,historia));
    assertFalse(ENVIOS.values().stream().anyMatch(v -> v.contains(historica.toString())||v.contains(persona.toString())));
    assertTrue(ENVIOS.values().stream().anyMatch(v -> v.contains(seccionAbierta.toString())));
    assertFalse(ENVIOS.values().stream().anyMatch(v -> v.contains(personaCompartida.toString())));
    assertTrue(ENVIOS.containsKey("/api/identidad/integracion/v1/cuentas/"+persona+"/ESTUDIANTE/siagie"));
    mvc.perform(get(ruta+"/incorporaciones").with(coord)).andExpect(status().isOk())
        .andExpect(jsonPath("$[0].cuentaEstudiante").value("CONFIRMADA"))
        .andExpect(jsonPath("$[0].vinculos.estudianteId").value(persona.toString()))
        .andExpect(jsonPath("$[0].vinculos.matriculaId").value(historia.toString()))
        .andExpect(jsonPath("$[0].vinculos.tutor.tutoriaRegistrada").value(true))
        .andExpect(jsonPath("$[0].vinculos.tutor.personaId").doesNotExist());
    mvc.perform(get(ruta+"/incorporaciones").with(authentication(actor("otro","DIRECCION"))))
        .andExpect(status().isNotFound());
    mvc.perform(get("/api/erp/v1/matriculas/"+historia).with(coord)).andExpect(status().isOk())
        .andExpect(jsonPath("$.origenSiagie2026").value(true))
        .andExpect(jsonPath("$.ubicacion.nivel").value("PRIMARIA"))
        .andExpect(jsonPath("$.ubicacion.grado").value(3))
        .andExpect(jsonPath("$.ubicacion.nombre").value("H1"));
    mvc.perform(get("/api/erp/v1/oferta/secciones?anio=2026").with(coord)).andExpect(status().isOk())
        .andExpect(jsonPath("$[0].id").value(seccionAbierta.toString()))
        .andExpect(jsonPath("$[1]").doesNotExist());
    mvc.perform(get("/api/erp/v1/integracion/estado").param("tipo","MATRICULA").param("id",historia.toString()).with(coord))
        .andExpect(status().isOk()).andExpect(jsonPath("$[0].sistema").value("IDENTIDAD"))
        .andExpect(jsonPath("$[0].estado").value("CONFIRMADA")).andExpect(jsonPath("$[1]").doesNotExist());

    UUID tutor=db.queryForObject("SELECT tutor_id FROM doc_siagie_incorporaciones WHERE lote_id=? AND posicion=1",UUID.class,lote);
    String tutores="/api/erp/v1/documentos/siagie/tutores-provisionales";
    mvc.perform(get(tutores).param("buscar","DOCÉNTE UNO").with(coord)).andExpect(status().isOk())
        .andExpect(header().string("Cache-Control","no-store"))
        .andExpect(jsonPath("$[0].id").value(tutor.toString()));
    mvc.perform(get(tutores+"/"+tutor).with(coord)).andExpect(status().isOk())
        .andExpect(jsonPath("$.tutorias[0].seccion").value("H1"))
        .andExpect(jsonPath("$.cuenta").value("CONFIRMADA"));
    mvc.perform(get(tutores+"/"+tutor).with(authentication(actor(ACTOR,"ESTUDIANTE"))))
        .andExpect(status().isForbidden());

    UUID borrador=UUID.randomUUID();
    Map<String,Object> datos=Map.of("personaId",persona,"anio",2027,"seccionId",seccion2027);
    db.update("INSERT INTO mat_matriculas(id,borrador,creado_por) VALUES(?,?::jsonb,?)",
        borrador,json.writeValueAsString(datos),ACTOR);
    mvc.perform(post("/api/erp/v1/matriculas/"+borrador+"/confirmar").with(coord).with(csrf()))
        .andExpect(status().isBadRequest()).andExpect(jsonPath("$.mensaje").value("Falta fecha real de nacimiento"));
    db.update("UPDATE per_personas SET fecha_nacimiento=DATE '2000-01-01' WHERE id=?",persona);
    mvc.perform(post("/api/erp/v1/matriculas/"+borrador+"/confirmar").with(coord).with(csrf()))
        .andExpect(status().isOk()).andExpect(jsonPath("$.estado").value("VIGENTE"));
    assertEquals(1,contar("SELECT count(*) FROM doc_siagie_estudiantes WHERE persona_id=? AND NOT fecha_nacimiento_pendiente",persona));
    assertEquals(List.of(2027),asistencia.anios(persona));
    integracion.ejecutar();
    assertFalse(ENVIOS.containsKey("/api/identidad/integracion/v1/cuentas/"+persona+"/ESTUDIANTE"));
    assertTrue(ENVIOS.values().stream().anyMatch(v -> v.contains(seccion2027.toString()) && v.contains(persona.toString())));
  }

  @Test void exigeVerificarCoincidenciasDeTutorYRechazaHomonimos() {
    UUID lote=lote("operador-tutores",4);
    diagnostico(lote,1,"90061001","Estudiante, Uno","201","Q1","Ensayo Uno, Rosa");
    diagnostico(lote,2,"90061002","Estudiante, Dos","202","Q2","Ensayo Uno, Rosa");
    diagnostico(lote,3,"90061003","Estudiante, Tres","203","Q1","Diferente, Uno");
    diagnostico(lote,4,"90061004","Estudiante, Cuatro","204","Q3","Ensayo Uno, Rosa");
    assertEquals("INCORPORADO",servicio.confirmar("operador-tutores",lote,1,false).getFirst().estado());
    assertEquals("REVISION",servicio.confirmar("operador-tutores",lote,2,false).getFirst().estado());
    assertEquals("INCORPORADO",servicio.confirmar("operador-tutores",lote,2,true).getFirst().estado());
    assertEquals("REVISION",servicio.confirmar("operador-tutores",lote,3,true).getFirst().estado());
    db.update("""
        INSERT INTO doc_siagie_tutores(id,nombres,apellidos,clave_nombre,datos_pendientes)
        VALUES(gen_random_uuid(),'Rosa','Ensayo Uno','ensayo uno,rosa',true)
        """);
    assertTrue(servicio.confirmar("operador-tutores",lote,4,true).getFirst().motivo().contains("homónimos"));
    assertEquals(1,contar("SELECT count(DISTINCT tutor_id) FROM doc_siagie_incorporaciones WHERE lote_id=?",lote));
  }

  private void configurar(boolean valor) throws Exception {
    mvc.perform(put(RUTA+"/configuracion-incorporacion").with(authentication(actor("direccion","DIRECCION"))).with(csrf())
        .contentType(MediaType.APPLICATION_JSON).content(json.writeValueAsBytes(Map.of("habilitado",valor))))
        .andExpect(status().isOk()).andExpect(jsonPath("$.habilitado").value(valor));
  }
  private UUID lote(String actor,int cantidad) {
    UUID id=UUID.randomUUID();
    db.update("INSERT INTO doc_lotes_siagie(id,actor_sub,estado,cantidad) VALUES(?,?,'TERMINADO',?)",id,actor,cantidad);
    return id;
  }
  private void diagnostico(UUID lote,int posicion,String dni,String nombre,String codigo,String seccion,String tutor) {
    var datos=json.createObjectNode().put("anio",2026).put("nivel","PRIMARIA").put("grado",3)
        .put("seccion",seccion).put("dni",dni).put("estudiante",nombre).put("codigoSiagie",codigo)
        .put("codigoModular","1234567").put("tutor",tutor);
    var diagnostico=json.createObjectNode();
    diagnostico.putObject("pdf").set("datos",datos);
    db.update("INSERT INTO doc_archivos_siagie(lote_id,posicion,estado,diagnostico) VALUES(?,?,'REVISION',?::jsonb)",
        lote,posicion,diagnostico.toString());
  }
  private UUID oferta(int anio,String nombre) {
    UUID id=UUID.randomUUID();
    db.update("INSERT INTO ofe_anios(anio,actor_sub) VALUES(?,?) ON CONFLICT DO NOTHING",anio,ACTOR);
    db.update("INSERT INTO ofe_secciones(id,anio,nivel,grado,nombre) VALUES(?,?,'PRIMARIA',3,?)",id,anio,nombre);
    db.update("INSERT INTO ofe_asignaturas(id,anio,nivel,grado,codigo,nombre) VALUES(?,?,'PRIMARIA',3,'MAT3','Matemática')",
        UUID.randomUUID(),anio);
    return id;
  }
  private long contar(String sql,Object... parametros) { return db.queryForObject(sql,Long.class,parametros); }
  private static OAuth2AuthenticationToken actor(String sub,String rol) {
    var token=new OidcIdToken("prueba",Instant.now().minusSeconds(30),Instant.now().plusSeconds(300),
        Map.of("sub",sub,"tipo",rol));
    var usuario=new DefaultOidcUser(List.of(new SimpleGrantedAuthority("ROLE_"+rol)),token);
    return new OAuth2AuthenticationToken(usuario,usuario.getAuthorities(),"boston-erp");
  }
}
