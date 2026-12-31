package pe.boston.erp.plataforma;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.when;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.*;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.*;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.*;

import com.fasterxml.jackson.databind.ObjectMapper;
import java.time.Instant;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.http.MediaType;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.security.core.authority.SimpleGrantedAuthority;
import org.springframework.security.oauth2.client.authentication.OAuth2AuthenticationToken;
import org.springframework.security.oauth2.core.oidc.OidcIdToken;
import org.springframework.security.oauth2.core.oidc.user.DefaultOidcUser;
import org.springframework.test.context.DynamicPropertyRegistry;
import org.springframework.test.context.DynamicPropertySource;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.test.web.servlet.MockMvc;
import org.testcontainers.postgresql.PostgreSQLContainer;

@SpringBootTest
@AutoConfigureMockMvc
class ApoderamientoFamiliarTest {
  private static final PostgreSQLContainer POSTGRES=new PostgreSQLContainer("postgres:18.6-alpine");
  static { POSTGRES.start(); }

  @DynamicPropertySource static void propiedades(DynamicPropertyRegistry r) {
    r.add("spring.datasource.url",POSTGRES::getJdbcUrl);
    r.add("spring.datasource.username",POSTGRES::getUsername);
    r.add("spring.datasource.password",POSTGRES::getPassword);
    r.add("spring.security.oauth2.client.registration.boston-erp.client-secret",()->"prueba-local");
  }

  @Autowired MockMvc mvc;
  @Autowired JdbcTemplate db;
  @MockitoBean IntegracionInstitucional identidad;
  private final ObjectMapper json=new ObjectMapper();
  private static final String BASE="/api/erp/v1/administracion/solicitudes-acceso";

  @Test void vinculaSoloHijosAprobadosYRegularizaSinDuplicarNiReactivar() throws Exception {
    String uno="00007101", dos="00007102", otro="00007103", madre="00007104", padre="00007105";
    UUID seccion=UUID.randomUUID();
    db.update("INSERT INTO ofe_anios(anio,actor_sub) VALUES(2026,'prueba') ON CONFLICT DO NOTHING");
    db.update("INSERT INTO ofe_secciones(id,anio,nivel,grado,nombre) VALUES(?,2026,'PRIMARIA',1,'Z')",seccion);
    var ids=Map.of(uno,estudiante(uno,seccion),dos,estudiante(dos,seccion),otro,estudiante(otro,seccion));
    var resultados=Map.of(uno,"HABILITADA",dos,"HABILITADA",otro,"ORIENTACION");
    String solicitud="/"+UUID.randomUUID();
    cuando(solicitud,madre,"Madre Sintética",ids,Map.of());
    when(identidad.registroFamiliar(eq(solicitud),any(Map.class))).thenReturn(json.valueToTree(resultados));
    mvc.perform(put(BASE+solicitud).with(authentication(actor())).with(csrf()).contentType(MediaType.APPLICATION_JSON)
        .content(json.writeValueAsBytes(Map.of("anio",2026,"aprobar",true))))
      .andExpect(status().isOk()).andExpect(jsonPath("$."+otro).value("ORIENTACION"));
    UUID fichaMadre=persona(madre);
    assertEquals(2,db.queryForObject("SELECT count(*) FROM per_apoderamientos WHERE apoderado_id=?",Integer.class,fichaMadre));
    assertEquals(null,db.queryForObject("SELECT telefono FROM per_personas WHERE id=?",String.class,fichaMadre));
    assertEquals("Madre Sintética",db.queryForObject("SELECT nombres FROM per_personas WHERE id=?",String.class,fichaMadre));
    assertEquals("",db.queryForObject("SELECT apellidos FROM per_personas WHERE id=?",String.class,fichaMadre));
    assertEquals(0,db.queryForObject("SELECT count(*) FROM per_parentescos WHERE familiar_id=?",Integer.class,fichaMadre));
    assertEquals(2,db.queryForObject("SELECT count(*) FROM per_apoderamientos WHERE apoderado_id=? AND sin_parentesco IS NULL",
        Integer.class,fichaMadre));
    cuando(solicitud,madre,"Madre Sintética",ids,resultados);
    mvc.perform(put(BASE+solicitud).with(authentication(actor())).with(csrf()).contentType(MediaType.APPLICATION_JSON)
        .content(json.writeValueAsBytes(Map.of("anio",2026,"aprobar",true))))
      .andExpect(status().isOk());
    assertEquals(2,db.queryForObject("SELECT count(*) FROM per_eventos WHERE recurso_id=? AND accion='APODERAMIENTO_SOLICITUD_FAMILIAR'",
        Integer.class,UUID.fromString(solicitud.substring(1))));
    mvc.perform(get("/api/erp/v1/personas?condicion=APODERADO&buscar="+madre).with(authentication(actor())))
      .andExpect(status().isOk()).andExpect(jsonPath("$.total").value(1));
    mvc.perform(get("/api/erp/v1/personas/"+fichaMadre).with(authentication(actor())))
      .andExpect(status().isOk()).andExpect(jsonPath("$.apoderamientos.length()").value(2));
    for (String dni:List.of(uno,dos))
      mvc.perform(get("/api/erp/v1/matriculas/contexto?anio=2026&personaId="+ids.get(dni)).with(authentication(actor())))
        .andExpect(status().isOk()).andExpect(jsonPath("$.apoderados[0]").value(fichaMadre.toString()));

    UUID fichaPadre=UUID.randomUUID();
    transaccion().executeWithoutResult(tx -> {
      db.update("INSERT INTO per_personas(id,nombres,apellidos,telefono) VALUES(?,'Padre','Sintético','000000000')",fichaPadre);
      documento(fichaPadre,padre);
      db.update("INSERT INTO per_condiciones(id,persona_id,tipo) VALUES(gen_random_uuid(),?,'PERSONAL_INSTITUCIONAL')",fichaPadre);
    });
    String historica="/"+UUID.randomUUID();
    cuando(historica,padre,"Padre Sintético",Map.of(uno,ids.get(uno)),Map.of(uno,"PERSONALIZADA"));
    mvc.perform(post(BASE+historica+"/regularizacion").with(authentication(actor())).with(csrf()))
      .andExpect(status().isOk()).andExpect(jsonPath("$.personasPorCrear").value(0))
      .andExpect(jsonPath("$.vinculosPorCrear").value(1));
    try (var executor=java.util.concurrent.Executors.newFixedThreadPool(2)) {
      var primera=executor.submit(()->regularizar(historica));
      var segunda=executor.submit(()->regularizar(historica));
      assertEquals(1,primera.get()+segunda.get());
    }
    assertEquals(0,regularizar(historica));
    assertEquals(fichaPadre,persona(padre));
    assertEquals("000000000",db.queryForObject("SELECT telefono FROM per_personas WHERE id=?",String.class,fichaPadre));
    assertEquals(2,db.queryForObject("SELECT count(*) FROM per_apoderamientos WHERE estudiante_id=? AND periodo @> now()",
        Integer.class,ids.get(uno)));
    db.update("UPDATE per_apoderamientos SET vigente_hasta=now(),motivo_desactivacion='Prueba' WHERE estudiante_id=? AND apoderado_id=?",ids.get(uno),fichaPadre);
    mvc.perform(post(BASE+historica+"/regularizacion?previsualizar=false").with(authentication(actor())).with(csrf()))
      .andExpect(status().isOk()).andExpect(jsonPath("$.vinculosCreados").value(0))
      .andExpect(jsonPath("$.estudiantes."+uno).value("VINCULO_HISTORICO"));
  }

  private int regularizar(String solicitud) throws Exception {
    var respuesta=mvc.perform(post(BASE+solicitud+"/regularizacion?previsualizar=false").with(authentication(actor())).with(csrf()))
      .andExpect(status().isOk()).andReturn().getResponse();
    return json.readTree(respuesta.getContentAsByteArray()).path("vinculosCreados").asInt();
  }

  private void cuando(String solicitud,String dni,String nombre,Map<String,UUID> ids,Map<String,String> estados) {
    when(identidad.registroFamiliar(solicitud+"/apoderado",null)).thenReturn(json.valueToTree(
        Map.of("anio",2026,"apoderado_dni",dni,"apoderado_nombre",nombre)));
    when(identidad.registroFamiliar(solicitud,null)).thenReturn(json.valueToTree(ids.entrySet().stream()
        .map(e -> Map.of("dni",e.getKey(),"persona",e.getValue(),"nombre","Estudiante Sintético","cuenta","PERSONALIZADA",
            "estado",estados.getOrDefault(e.getKey(),"PENDIENTE"))).toList()));
  }

  private UUID estudiante(String dni,UUID seccion) {
    return transaccion().execute(tx -> {
      UUID id=UUID.randomUUID();
      db.update("INSERT INTO per_personas(id,nombres,apellidos,fecha_nacimiento) VALUES(?,'Estudiante','Sintético','2015-02-01')",id);
      documento(id,dni);
      db.update("INSERT INTO per_condiciones(id,persona_id,tipo) VALUES(gen_random_uuid(),?,'ESTUDIANTE')",id);
      db.update("""
          INSERT INTO mat_matriculas(id,persona_id,anio,seccion_id,estado,creado_por,confirmado_en)
          VALUES(gen_random_uuid(),?,2026,?,'FINALIZADA','prueba',now())
          """,id,seccion);
      return id;
    });
  }

  private org.springframework.transaction.support.TransactionTemplate transaccion() {
    return new org.springframework.transaction.support.TransactionTemplate(
        new org.springframework.jdbc.datasource.DataSourceTransactionManager(db.getDataSource()));
  }

  private void documento(UUID id,String dni) {
    db.update("""
        INSERT INTO per_documentos(id,persona_id,tipo_codigo,pais_emisor,numero,numero_normalizado,principal)
        VALUES(gen_random_uuid(),?,'DNI','PE',?,?,true)
        """,id,dni,dni);
  }

  private UUID persona(String dni) {
    return db.queryForObject("SELECT persona_id FROM per_documentos WHERE numero_normalizado=?",UUID.class,dni);
  }

  private static OAuth2AuthenticationToken actor() {
    var token=new OidcIdToken("sintetico",Instant.now(),Instant.now().plusSeconds(60),Map.of("sub","direccion-prueba","tipo","DIRECCION"));
    var usuario=new DefaultOidcUser(List.of(new SimpleGrantedAuthority("ROLE_DIRECCION")),token);
    return new OAuth2AuthenticationToken(usuario,usuario.getAuthorities(),"boston-erp");
  }
}
