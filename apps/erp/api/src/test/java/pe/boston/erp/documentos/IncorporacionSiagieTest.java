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

  @Test void administracionErpSeLimitaAlRolAdministrador() throws Exception {
    String ruta="/api/erp/v1/administracion/cuentas";
    var administrador=actor("admin-sintetico","ADMINISTRADOR");
    var token=new OAuth2AccessToken(OAuth2AccessToken.TokenType.BEARER,"administracion-sintetica",
        Instant.now().minusSeconds(30),Instant.now().plusSeconds(300));
    clientes.saveAuthorizedClient(new OAuth2AuthorizedClient(registros.findByRegistrationId("boston-erp"),
        administrador.getName(),token),administrador);
    mvc.perform(get(ruta)).andExpect(status().isUnauthorized());
    mvc.perform(get(ruta).with(authentication(actor(ACTOR,"COORDINACION")))).andExpect(status().isForbidden());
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
        .contentType(MediaType.APPLICATION_JSON).content("{\"habilitado\":false}")).andExpect(status().isForbidden());
    configurar(false);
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
