package pe.boston.identidad;

import static org.junit.jupiter.api.Assertions.*;

import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.nio.charset.StandardCharsets;
import java.util.Base64;
import java.util.UUID;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.test.web.server.LocalServerPort;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.security.core.userdetails.UserDetailsService;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.test.context.DynamicPropertyRegistry;
import org.springframework.test.context.DynamicPropertySource;
import org.springframework.web.server.ResponseStatusException;
import org.testcontainers.postgresql.PostgreSQLContainer;
import tools.jackson.databind.ObjectMapper;

@SpringBootTest(webEnvironment=SpringBootTest.WebEnvironment.RANDOM_PORT,
    properties={"BOSTON_BFF_SECRET=bff-sintetico","BOSTON_ERP_SECRET=erp-sintetico","BOSTON_ISSUER=http://localhost:9000"})
class CuentasSiagieTest {
  private static final PostgreSQLContainer DB=new PostgreSQLContainer("postgres:18.6-alpine");
  @DynamicPropertySource static void entorno(DynamicPropertyRegistry r) {
    DB.start();
    r.add("spring.datasource.url",DB::getJdbcUrl);
    r.add("spring.datasource.username",DB::getUsername);
    r.add("spring.datasource.password",DB::getPassword);
  }

  @LocalServerPort int puerto;
  @Autowired JdbcTemplate db;
  @Autowired ObjectMapper json;
  @Autowired PasswordEncoder claves;
  @Autowired UserDetailsService usuarios;
  @Autowired CuentasController administracion;
  private final HttpClient http=HttpClient.newHttpClient();

  @Test void exigePermisoYDejaAmbosRolesEnResguardo() throws Exception {
    UUID alumno=UUID.randomUUID(), docente=UUID.randomUUID();
    assertEquals(401,crear(alumno,"ESTUDIANTE","90123456",null).statusCode());
    String token=token("erp-integracion","identidad.provision");
    assertEquals(403,crear(alumno,"ESTUDIANTE","90123456",token("aula-servicio","erp.read")).statusCode());
    for (var cuenta : new String[][] {{alumno.toString(),"ESTUDIANTE","90123456"},{docente.toString(),"DOCENTE","juanensayo"}}) {
      UUID persona=UUID.fromString(cuenta[0]);
      var primera=crear(persona,cuenta[1],cuenta[2],token);
      assertEquals(200,primera.statusCode());
      var creada=json.readTree(primera.body());
      assertEquals("CREADA",creada.path("estado").asText());
      UUID cuentaId=UUID.fromString(creada.path("cuentaId").asText());
      assertEquals("REUTILIZADA",json.readTree(crear(persona,cuenta[1],cuenta[2],token).body()).path("estado").asText());
      var usuario=usuarios.loadUserByUsername(cuenta[2]);
      assertTrue(claves.matches(cuenta[2],usuario.getPassword()));
      assertFalse(usuario.isEnabled());
      assertTrue(db.queryForObject("SELECT cambio_clave_obligatorio AND resguardo_siagie FROM cuentas WHERE id=?",
          Boolean.class,cuentaId));
      assertThrows(ResponseStatusException.class,() -> administracion.estado(cuentaId,new CuentasController.Suspension(true)));
    }
    assertEquals(409,crear(UUID.randomUUID(),"ESTUDIANTE","90123456",token).statusCode());
  }

  @Test void conservaUsuarioClaveYSuspensionExistentes() throws Exception {
    UUID cuenta=UUID.randomUUID(), persona=UUID.randomUUID();
    db.update("""
        INSERT INTO cuentas(id,usuario,clave_hash,tipo,referencia_erp,activo,cambio_clave_obligatorio,
          sesion_version,bloqueado_hasta)
        VALUES(?,'usuario-personalizado',?,'ESTUDIANTE',?,false,false,8,now()+interval '1 hour')
        """,cuenta,claves.encode("clave-sintetica-personal"),persona);
    var antes=db.queryForMap("SELECT * FROM cuentas WHERE id=?",cuenta);
    String token=token("erp-integracion","identidad.provision");
    var respuesta=crear(persona,"ESTUDIANTE","90123457",token);
    assertEquals(200,respuesta.statusCode());
    assertEquals("REUTILIZADA",json.readTree(respuesta.body()).path("estado").asText());
    assertEquals(antes,db.queryForMap("SELECT * FROM cuentas WHERE id=?",cuenta));
    assertEquals(0L,db.queryForObject("SELECT count(*) FROM cuentas WHERE usuario='90123457'",Long.class));
  }

  private String token(String cliente,String alcance) throws Exception {
    String basic=Base64.getEncoder().encodeToString((cliente+":erp-sintetico").getBytes(StandardCharsets.UTF_8));
    var solicitud=HttpRequest.newBuilder(uri("/oauth2/token")).header("Authorization","Basic "+basic)
        .header("Content-Type","application/x-www-form-urlencoded")
        .POST(HttpRequest.BodyPublishers.ofString("grant_type=client_credentials&scope="+alcance)).build();
    var respuesta=http.send(solicitud,HttpResponse.BodyHandlers.ofString());
    assertEquals(200,respuesta.statusCode());
    return json.readTree(respuesta.body()).path("access_token").asText();
  }
  private HttpResponse<String> crear(UUID persona,String tipo,String usuario,String token) throws Exception {
    var req=HttpRequest.newBuilder(uri("/api/identidad/integracion/v1/cuentas/"+persona+"/"+tipo+"/siagie"))
        .header("Content-Type","application/json");
    if (token!=null) req.header("Authorization","Bearer "+token);
    req.PUT(HttpRequest.BodyPublishers.ofString(json.writeValueAsString(new IntegracionCuentasController.CuentaSiagie(usuario))));
    return http.send(req.build(),HttpResponse.BodyHandlers.ofString());
  }
  private URI uri(String ruta) { return URI.create("http://127.0.0.1:"+puerto+ruta); }
}
