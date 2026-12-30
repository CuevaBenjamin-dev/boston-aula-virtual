package pe.boston.identidad;

import static org.junit.jupiter.api.Assertions.*;

import java.net.URI;
import java.net.CookieManager;
import java.net.CookiePolicy;
import java.net.URLEncoder;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Base64;
import java.util.Map;
import java.util.UUID;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.AfterAll;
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
  private static Path custodia;
  @DynamicPropertySource static void entorno(DynamicPropertyRegistry r) throws java.io.IOException {
    DB.start();
    custodia=Files.createTempDirectory("bbs-siagie-custodia-test-");
    r.add("BOSTON_CUSTODIA_SIAGIE",custodia::toString);
    r.add("spring.datasource.url",DB::getJdbcUrl);
    r.add("spring.datasource.username",DB::getUsername);
    r.add("spring.datasource.password",DB::getPassword);
  }

  @LocalServerPort int puerto;
  @AfterAll static void limpiarCustodia() throws java.io.IOException {
    if (custodia!=null) {
      Files.deleteIfExists(custodia.resolve(CustodiaSiagie.ARCHIVO));
      Files.deleteIfExists(custodia);
    }
  }
  @Autowired JdbcTemplate db;
  @Autowired ObjectMapper json;
  @Autowired PasswordEncoder claves;
  @Autowired UserDetailsService usuarios;
  @Autowired CuentasController administracion;
  @Autowired RegistroFamiliar registroFamiliar;
  private final HttpClient http=HttpClient.newHttpClient();

  @Test void registroFamiliarActivaHermanosYReemplazaClavesSoloConConfirmacion() throws Exception {
    var apoderado=new RegistroFamiliar.Persona("00089100","Apoderado Familiar Sintético");
    var primero=new RegistroFamiliar.Persona("00089101","Primer Estudiante Sintético");
    var segundo=new RegistroFamiliar.Persona("00089102","Segundo Estudiante Sintético");
    var tercero=new RegistroFamiliar.Persona("00089103","Tercer Estudiante Sintético");
    var cuarto=new RegistroFamiliar.Persona("00089104","Cuarto Estudiante Sintético");
    String clave="familiar-sintetica-segura";
    var inicial=new RegistroFamiliar.Envio(2026,apoderado,java.util.List.of(primero,segundo),clave,null);
    var peticion=HttpRequest.newBuilder(uri("/api/identidad/familiar/solicitudes"))
        .header("Content-Type","application/json").POST(HttpRequest.BodyPublishers.ofString(json.writeValueAsString(inicial))).build();
    var publica=http.send(peticion,HttpResponse.BodyHandlers.ofString());
    assertEquals(200,publica.statusCode());
    var id=UUID.fromString(json.readTree(publica.body()).path("comprobante").asText());
    var hashes=db.queryForList("SELECT clave_hash FROM familiar_estudiantes WHERE solicitud_id=?",String.class,id);
    assertEquals(2,hashes.size());
    assertNotEquals(hashes.getFirst(),hashes.getLast());
    assertTrue(hashes.stream().allMatch(h -> claves.matches(clave,h)));
    db.update("UPDATE familiar_solicitudes SET recibido_en=now()-interval '11 minutes' WHERE id=?",id);
    var duplicado=registroFamiliar.enviar(new RegistroFamiliar.Envio(2026,apoderado,java.util.List.of(primero),
        "otra-clave-sintetica",id));
    assertEquals(id,duplicado.comprobante());
    assertTrue(duplicado.repetida());
    assertTrue(duplicado.recordatorio());
    var mezcla=registroFamiliar.enviar(new RegistroFamiliar.Envio(2027,apoderado,java.util.List.of(segundo,tercero,cuarto),clave,id));
    assertEquals(2,registroFamiliar.estudiantes(mezcla.comprobante()).size());
    db.update("UPDATE familiar_solicitudes SET recibido_en=now()-interval '11 minutes' WHERE id=?",mezcla.comprobante());
    assertEquals(new RegistroFamiliar.Conteo(2,1),registroFamiliar.conteo());
    UUID persona1=UUID.randomUUID(), persona2=UUID.randomUUID(), persona3=UUID.randomUUID();
    String anterior=claves.encode("clave-anterior-sintetica");
    db.update("""
        INSERT INTO cuentas(id,usuario,clave_hash,tipo,referencia_erp,activo,cambio_clave_obligatorio,resguardo_siagie)
        VALUES(?,?,?,'ESTUDIANTE',?,false,true,true)
        """,UUID.randomUUID(),primero.dni(),anterior,persona1);
    db.update("INSERT INTO cuentas(id,usuario,clave_hash,tipo,referencia_erp) VALUES (?,?,?,'ESTUDIANTE',?)",
        UUID.randomUUID(),segundo.dni(),anterior,persona2);
    db.update("""
        INSERT INTO cuentas(id,usuario,clave_hash,tipo,referencia_erp,activo,bloqueo_administrativo)
        VALUES(?,?,?,'ESTUDIANTE',?,false,true)
        """,UUID.randomUUID(),tercero.dni(),anterior,persona3);
    var aprobacion=new RegistroFamiliar.Decision(2026,true,Map.of(primero.dni(),persona1,segundo.dni(),persona2));
    assertFalse((Boolean)registroFamiliar.estudiantes(id).getFirst().get("previamente_activada"));
    assertTrue((Boolean)registroFamiliar.estudiantes(id).getLast().get("previamente_activada"));
    assertEquals(409,assertThrows(org.springframework.web.server.ResponseStatusException.class,
        () -> registroFamiliar.decidir(id,aprobacion)).getStatusCode().value());
    assertEquals(anterior,db.queryForObject("SELECT clave_hash FROM cuentas WHERE usuario=?",String.class,primero.dni()));
    assertEquals(anterior,db.queryForObject("SELECT clave_hash FROM cuentas WHERE usuario=?",String.class,segundo.dni()));
    var confirmada=new RegistroFamiliar.Decision(2026,true,aprobacion.elegibles(),java.util.Set.of(segundo.dni()),"direccion-ensayo");
    assertEquals(Map.of(primero.dni(),"HABILITADA",segundo.dni(),"HABILITADA"),registroFamiliar.decidir(id,confirmada));
    assertEquals("HABILITADA",registroFamiliar.decidir(id,aprobacion).get(primero.dni()));
    assertTrue(db.queryForObject("SELECT activo AND NOT cambio_clave_obligatorio FROM cuentas WHERE usuario=?",Boolean.class,primero.dni()));
    assertTrue(claves.matches(clave,db.queryForObject("SELECT clave_hash FROM cuentas WHERE usuario=?",String.class,primero.dni())));
    var navegador=HttpClient.newBuilder().cookieHandler(new CookieManager(null,CookiePolicy.ACCEPT_ALL)).build();
    var ingreso=post(navegador,"/login",Map.of("username",primero.dni(),"password",clave,
        "_csrf",csrf(navegador,"/login")),null);
    assertFalse(ingreso.headers().firstValue("Location").orElseThrow().matches(".*/(?:clave-inicial|login[?]error).*"));
    assertTrue(claves.matches(clave,db.queryForObject("SELECT clave_hash FROM cuentas WHERE usuario=?",String.class,segundo.dni())));
    var previo=registroFamiliar.enviar(new RegistroFamiliar.Envio(2026,apoderado,java.util.List.of(primero),UUID.randomUUID().toString(),id));
    assertEquals(java.util.List.of(primero.dni()),previo.registrosAnteriores());
    assertTrue(registroFamiliar.recibo(previo.comprobante(),false).registrosAnteriores().isEmpty());
    var otraFamilia=new RegistroFamiliar.Persona("00089105","Otra Familia Sintética");
    assertTrue(registroFamiliar.enviar(new RegistroFamiliar.Envio(2026,otraFamilia,java.util.List.of(primero),clave,id)).registrosAnteriores().isEmpty());
    assertTrue(registroFamiliar.enviar(new RegistroFamiliar.Envio(2026,apoderado,java.util.List.of(primero),clave,null)).registrosAnteriores().isEmpty());
    assertEquals("RECHAZADA",registroFamiliar.decidir(previo.comprobante(),new RegistroFamiliar.Decision(2026,false,Map.of())).get(primero.dni()));
    assertTrue(claves.matches(clave,usuarios.loadUserByUsername(primero.dni()).getPassword()));
    String nueva=UUID.randomUUID().toString();
    var posterior=registroFamiliar.enviar(new RegistroFamiliar.Envio(2026,apoderado,java.util.List.of(primero),nueva,
        previo.comprobante(),java.util.List.of(id)));
    assertEquals(java.util.List.of(primero.dni()),posterior.registrosAnteriores());
    var version=db.queryForObject("SELECT sesion_version FROM cuentas WHERE usuario=?",Long.class,primero.dni());
    assertEquals("HABILITADA",registroFamiliar.decidir(posterior.comprobante(),new RegistroFamiliar.Decision(2026,true,
        Map.of(primero.dni(),persona1),java.util.Set.of(primero.dni()),"direccion-ensayo")).get(primero.dni()));
    assertEquals(version+1,db.queryForObject("SELECT sesion_version FROM cuentas WHERE usuario=?",Long.class,primero.dni()));
    var nuevoNavegador=HttpClient.newBuilder().cookieHandler(new CookieManager(null,CookiePolicy.ACCEPT_ALL)).build();
    assertTrue(post(nuevoNavegador,"/login",Map.of("username",primero.dni(),"password",clave,
        "_csrf",csrf(nuevoNavegador,"/login")),null).headers().firstValue("Location").orElseThrow().endsWith("/login?error"));
    assertFalse(post(nuevoNavegador,"/login",Map.of("username",primero.dni(),"password",nueva,
        "_csrf",csrf(nuevoNavegador,"/login")),null).headers().firstValue("Location").orElseThrow().contains("/login?error"));
    assertEquals(Map.of(tercero.dni(),"BLOQUEADA",cuarto.dni(),"ORIENTACION"),
        registroFamiliar.decidir(mezcla.comprobante(),new RegistroFamiliar.Decision(2026,true,Map.of(tercero.dni(),persona3))));
    assertEquals(anterior,db.queryForObject("SELECT clave_hash FROM cuentas WHERE usuario=?",String.class,tercero.dni()));
    var rechazo=registroFamiliar.enviar(new RegistroFamiliar.Envio(2027,apoderado,java.util.List.of(cuarto),clave,null));
    assertEquals("RECHAZADA",registroFamiliar.decidir(rechazo.comprobante(),new RegistroFamiliar.Decision(2027,false,Map.of())).get(cuarto.dni()));
    var ordinaria=registroFamiliar.enviar(new RegistroFamiliar.Envio(2027,apoderado,java.util.List.of(primero),clave,id));
    assertTrue(ordinaria.registrosAnteriores().isEmpty());
    assertEquals("PERSONALIZADA",registroFamiliar.decidir(ordinaria.comprobante(),
        new RegistroFamiliar.Decision(2027,true,Map.of(primero.dni(),persona1))).get(primero.dni()));
    assertTrue(claves.matches(nueva,usuarios.loadUserByUsername(primero.dni()).getPassword()));
    assertEquals(0,db.queryForObject("SELECT count(*) FROM familiar_estudiantes WHERE clave_hash IS NOT NULL",Integer.class));
    assertEquals(new RegistroFamiliar.Conteo(0,0),registroFamiliar.conteo());
    assertEquals(apoderado.nombre(),registroFamiliar.apoderado(id).get("apoderado_nombre"));
    assertTrue(registroFamiliar.resueltas(0).stream().anyMatch(fila -> id.equals(fila.get("id"))));
    assertEquals(401,http.send(HttpRequest.newBuilder(uri("/api/identidad/integracion/v1/familiar/"+id+"/apoderado")).GET().build(),
        HttpResponse.BodyHandlers.discarding()).statusCode());
    assertEquals(401,http.send(HttpRequest.newBuilder(uri("/api/identidad/integracion/v1/familiar")).GET().build(),
        HttpResponse.BodyHandlers.discarding()).statusCode());
  }

  @Test void soloAdministradorEmiteRecuperacionDeUnUsoSinLevantarResguardo() throws Exception {
    UUID protegida=UUID.randomUUID();
    String anterior="clave-anterior-sintetica", nueva="clave-recuperada-sintetica";
    db.update("""
      INSERT INTO cuentas(id,usuario,clave_hash,tipo,referencia_erp,activo,cambio_clave_obligatorio,resguardo_siagie)
      VALUES(?,'estudiante-recuperacion-sintetica',?,'ESTUDIANTE',?,false,true,true)
      """,protegida,claves.encode(anterior),UUID.randomUUID());
    String admin=permisoAdministracion("admin-recuperacion-sintetica","ADMINISTRADOR");
    String coordinacion=permisoAdministracion("coordinacion-recuperacion-sintetica","COORDINACION");
    String ruta="/api/identidad/cuentas/"+protegida+"/recuperacion";
    assertEquals(403,post(http,ruta,Map.of(),"Bearer "+coordinacion).statusCode());
    var emision=post(http,ruta,Map.of(),"Bearer "+admin);
    assertEquals(200,emision.statusCode());
    String codigo=json.readTree(emision.body()).path("token").asText();
    assertTrue(claves.matches(anterior,usuarios.loadUserByUsername("estudiante-recuperacion-sintetica").getPassword()));
    var navegador=HttpClient.newBuilder().cookieHandler(new CookieManager(null,CookiePolicy.ACCEPT_ALL)).build();
    var canje=post(navegador,"/restablecer",Map.of("token",codigo,"nuevaClave",nueva,
        "_csrf",csrf(navegador,"/restablecer")),null);
    assertEquals(303,canje.statusCode());
    assertEquals("/login?restablecida",canje.headers().firstValue("Location").orElseThrow());
    var repetido=post(navegador,"/restablecer",Map.of("token",codigo,"nuevaClave",anterior,
        "_csrf",csrf(navegador,"/restablecer")),null);
    assertEquals("/restablecer?error",repetido.headers().firstValue("Location").orElseThrow());
    assertTrue(claves.matches(nueva,usuarios.loadUserByUsername("estudiante-recuperacion-sintetica").getPassword()));
    assertTrue(db.queryForObject("""
      SELECT NOT activo AND resguardo_siagie AND cambio_clave_obligatorio AND sesion_version=1
      FROM cuentas WHERE id=?
      """,Boolean.class,protegida));
  }

  private String permisoAdministracion(String usuario,String tipo) throws Exception {
    String clave="validacion-administracion-sintetica";
    db.update("INSERT INTO cuentas(id,usuario,clave_hash,tipo) VALUES(?,?,?,?)",
        UUID.randomUUID(),usuario,claves.encode(clave),tipo);
    var navegador=HttpClient.newBuilder().cookieHandler(new CookieManager(null,CookiePolicy.ACCEPT_ALL)).build();
    String verificador="verificador-sintetico-para-validacion-administrativa";
    String reto=Base64.getUrlEncoder().withoutPadding()
      .encodeToString(java.security.MessageDigest.getInstance("SHA-256").digest(verificador.getBytes(StandardCharsets.US_ASCII)));
    String vuelta="http://localhost:8088/login/oauth2/code/boston";
    String autorizar="/oauth2/authorize?"+formulario(Map.of("client_id","aula-bff","response_type","code",
        "redirect_uri",vuelta,"scope","openid profile","code_challenge",reto,"code_challenge_method","S256"));
    assertEquals(302,navegador.send(HttpRequest.newBuilder(uri(autorizar)).GET().build(),
        HttpResponse.BodyHandlers.discarding()).statusCode());
    assertEquals(302,post(navegador,"/login",Map.of("username",usuario,"password",clave,
        "_csrf",csrf(navegador,"/login")),null).statusCode());
    var autorizada=navegador.send(HttpRequest.newBuilder(uri(autorizar)).GET().build(),HttpResponse.BodyHandlers.discarding());
    String codigo=java.util.Arrays.stream(URI.create(autorizada.headers().firstValue("Location").orElseThrow()).getQuery().split("&"))
      .filter(par->par.startsWith("code=")).findFirst().orElseThrow().substring(5);
    String basic=Base64.getEncoder().encodeToString("aula-bff:bff-sintetico".getBytes(StandardCharsets.US_ASCII));
    var tokens=post(http,"/oauth2/token",Map.of("grant_type","authorization_code","code",codigo,
        "code_verifier",verificador,"redirect_uri",vuelta),"Basic "+basic);
    assertEquals(200,tokens.statusCode());
    return json.readTree(tokens.body()).path("access_token").asText();
  }

  @Test void exigeCambioInicialAntesDeAutorizarDocumentosYRevocaAlSuspender() throws Exception {
    UUID cuenta=UUID.randomUUID(), persona=UUID.randomUUID();
    String usuario="estudiante-sintetico-incremento4", inicial="temporal-sintetica-2026", nueva="personal-sintetica-2026";
    db.update("""
      INSERT INTO cuentas(id,usuario,clave_hash,tipo,referencia_erp,activo,cambio_clave_obligatorio)
      VALUES(?,?,?,'ESTUDIANTE',?,true,true)
      """,cuenta,usuario,claves.encode(inicial),persona);
    var navegador=HttpClient.newBuilder().cookieHandler(new CookieManager(null,CookiePolicy.ACCEPT_ALL)).build();
    String verificador="verificador-sintetico-longitud-suficiente-para-prueba";
    String reto=Base64.getUrlEncoder().withoutPadding()
      .encodeToString(java.security.MessageDigest.getInstance("SHA-256").digest(verificador.getBytes(StandardCharsets.US_ASCII)));
    String vuelta="http://localhost:8088/login/oauth2/code/boston";
    String autorizar="/oauth2/authorize?"+formulario(Map.of("client_id","aula-bff","response_type","code",
      "redirect_uri",vuelta,"scope","openid profile","code_challenge",reto,"code_challenge_method","S256"));
    assertEquals(302,navegador.send(HttpRequest.newBuilder(uri(autorizar)).GET().build(),HttpResponse.BodyHandlers.discarding()).statusCode());
    String csrf=csrf(navegador,"/login");
    var login=post(navegador,"/login",Map.of("username",usuario,"password",inicial,"_csrf",csrf),null);
    assertEquals(302,login.statusCode());
    assertTrue(login.headers().firstValue("Location").orElseThrow().endsWith("/clave-inicial"));
    var previa=navegador.send(HttpRequest.newBuilder(uri(autorizar)).GET().build(),HttpResponse.BodyHandlers.discarding());
    assertTrue(previa.headers().firstValue("Location").orElseThrow().endsWith("/clave-inicial"));
    var cambio=post(navegador,"/clave-inicial",Map.of("actual",inicial,"nueva",nueva,"_csrf",csrf(navegador,"/clave-inicial")),null);
    assertEquals(303,cambio.statusCode());
    assertTrue(claves.matches(nueva,usuarios.loadUserByUsername(usuario).getPassword()));
    var autorizada=navegador.send(HttpRequest.newBuilder(uri(autorizar)).GET().build(),HttpResponse.BodyHandlers.discarding());
    String codigo=java.util.Arrays.stream(URI.create(autorizada.headers().firstValue("Location").orElseThrow()).getQuery().split("&"))
      .filter(par->par.startsWith("code=")).findFirst().orElseThrow().substring(5);
    String basic=Base64.getEncoder().encodeToString("aula-bff:bff-sintetico".getBytes(StandardCharsets.US_ASCII));
    var tokens=post(http,"/oauth2/token",Map.of("grant_type","authorization_code","code",codigo,
      "code_verifier",verificador,"redirect_uri",vuelta),"Basic "+basic);
    assertEquals(200,tokens.statusCode());
    String permiso=json.readTree(tokens.body()).path("access_token").asText();
    var informacion=HttpRequest.newBuilder(uri("/userinfo"))
      .header("Authorization","Bearer "+permiso).GET().build();
    var perfil=http.send(informacion,HttpResponse.BodyHandlers.ofString());
    assertEquals(200,perfil.statusCode());
    assertEquals(usuario,json.readTree(perfil.body()).path("sub").asText());
    var documentos=HttpRequest.newBuilder(uri("/api/identidad/documentos/estado"))
      .header("Authorization","Bearer "+permiso).GET().build();
    assertEquals(204,http.send(documentos,HttpResponse.BodyHandlers.discarding()).statusCode());
    administracion.estado(cuenta,new CuentasController.Suspension(false));
    assertEquals(401,http.send(documentos,HttpResponse.BodyHandlers.discarding()).statusCode());
  }

  @Test void permiteAcertarTrasIntentosFallidosYRespetaBloqueoAdministrativoEInactividad() throws Exception {
    UUID cuenta=UUID.randomUUID();
    String usuario="estudiante-sintetico-bloqueo", clave="personal-sintetica-bloqueo";
    db.update("INSERT INTO cuentas(id,usuario,clave_hash,tipo,referencia_erp) VALUES(?,?,?,'ESTUDIANTE',?)",
      cuenta,usuario,claves.encode(clave),UUID.randomUUID());
    var navegador=HttpClient.newBuilder().cookieHandler(new CookieManager(null,CookiePolicy.ACCEPT_ALL)).build();
    for (int i=0;i<5;i++)
      assertTrue(post(navegador,"/login",Map.of("username",usuario,"password","incorrecta","_csrf",csrf(navegador,"/login")),null)
        .headers().firstValue("Location").orElseThrow().endsWith("/login?error"));
    assertTrue(usuarios.loadUserByUsername(usuario).isEnabled());
    assertEquals(0,db.queryForObject("SELECT count(*) FROM cuentas WHERE id=? AND bloqueado_hasta IS NOT NULL",Integer.class,cuenta));
    db.update("UPDATE cuentas SET bloqueado_hasta=now()+interval '10 minutes' WHERE id=?",cuenta);
    assertFalse(post(navegador,"/login",Map.of("username",usuario,"password",clave,"_csrf",csrf(navegador,"/login")),null)
      .headers().firstValue("Location").orElseThrow().endsWith("/login?error"));
    db.update("UPDATE cuentas SET bloqueo_administrativo=true WHERE id=?",cuenta);
    assertFalse(usuarios.loadUserByUsername(usuario).isEnabled());
    db.update("UPDATE cuentas SET bloqueo_administrativo=false,activo=false WHERE id=?",cuenta);
    assertFalse(usuarios.loadUserByUsername(usuario).isEnabled());
  }

  private String csrf(HttpClient navegador,String ruta) throws Exception {
    var pagina=navegador.send(HttpRequest.newBuilder(uri(ruta)).GET().build(),HttpResponse.BodyHandlers.ofString());
    assertEquals(200,pagina.statusCode());
    var campo=java.util.regex.Pattern.compile("name=\"_csrf\" value=\"([^\"]+)\"").matcher(pagina.body());
    assertTrue(campo.find());
    return campo.group(1);
  }

  private HttpResponse<String> post(HttpClient cliente,String ruta,Map<String,String> datos,String autorizacion) throws Exception {
    var pedido=HttpRequest.newBuilder(uri(ruta)).header("Content-Type","application/x-www-form-urlencoded");
    if (autorizacion!=null) pedido.header("Authorization",autorizacion);
    return cliente.send(pedido.POST(HttpRequest.BodyPublishers.ofString(formulario(datos))).build(),HttpResponse.BodyHandlers.ofString());
  }

  private static String formulario(Map<String,String> datos) {
    return datos.entrySet().stream().map(e->e.getKey()+"="+URLEncoder.encode(e.getValue(),StandardCharsets.UTF_8))
      .collect(java.util.stream.Collectors.joining("&"));
  }

  @Test void reservaCuentaHistoricaYEmiteTemporalSiConfirmaMatriculaOrdinaria() throws Exception {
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
      if ("ESTUDIANTE".equals(cuenta[1])) {
        Path archivo=custodia.resolve(CustodiaSiagie.ARCHIVO);
        assertFalse(creada.hasNonNull("claveTemporal"));
        assertFalse(claves.matches(cuenta[2],usuario.getPassword()));
        assertFalse(usuario.isEnabled());
        assertTrue(!Files.exists(archivo) || !Files.readString(archivo).contains(cuenta[2]));
        var ordinaria=new IntegracionCuentasController.Cuenta(persona,"ESTUDIANTE",cuenta[2],true,true);
        var activar=HttpRequest.newBuilder(uri("/api/identidad/integracion/v1/cuentas/"+persona+"/ESTUDIANTE"))
            .header("Authorization","Bearer "+token).header("Content-Type","application/json")
            .PUT(HttpRequest.BodyPublishers.ofString(json.writeValueAsString(ordinaria))).build();
        var confirmada=json.readTree(http.send(activar,HttpResponse.BodyHandlers.ofString()).body());
        assertEquals(cuentaId.toString(),confirmada.path("cuentaId").asText());
        assertTrue(claves.matches(confirmada.path("claveTemporal").asText(),usuarios.loadUserByUsername(cuenta[2]).getPassword()));
        assertTrue(db.queryForObject("SELECT activo AND cambio_clave_obligatorio FROM cuentas WHERE id=?",Boolean.class,cuentaId));
        assertFalse(json.readTree(http.send(activar,HttpResponse.BodyHandlers.ofString()).body()).hasNonNull("claveTemporal"));
      } else {
        assertFalse(usuario.isEnabled());
        assertThrows(ResponseStatusException.class,() -> administracion.estado(cuentaId,new CuentasController.Suspension(true)));
      }
    }
    assertEquals(409,crear(UUID.randomUUID(),"ESTUDIANTE","90123456",token).statusCode());
  }

  @Test void emiteUnaVezParaMatriculaYAdministradorPuedeRestablecerSinReactivar() throws Exception {
    UUID persona=UUID.randomUUID();
    String usuario="90125988", servicio=token("erp-integracion","identidad.provision");
    var ruta="/api/identidad/integracion/v1/cuentas/"+persona+"/ESTUDIANTE";
    String datos=json.writeValueAsString(new IntegracionCuentasController.Cuenta(persona,"ESTUDIANTE",usuario,true));
    var solicitud=HttpRequest.newBuilder(uri(ruta)).header("Authorization","Bearer "+servicio)
      .header("Content-Type","application/json").PUT(HttpRequest.BodyPublishers.ofString(datos)).build();
    var primera=json.readTree(http.send(solicitud,HttpResponse.BodyHandlers.ofString()).body());
    UUID id=UUID.fromString(primera.path("cuentaId").asText());
    String anterior=primera.path("claveTemporal").asText();
    assertTrue(anterior.length()>=24);
    assertTrue(claves.matches(anterior,usuarios.loadUserByUsername(usuario).getPassword()));
    assertFalse(json.readTree(http.send(solicitud,HttpResponse.BodyHandlers.ofString()).body()).hasNonNull("claveTemporal"));
    administracion.estado(id,new CuentasController.Suspension(false));
    assertFalse(json.readTree(http.send(solicitud,HttpResponse.BodyHandlers.ofString()).body()).hasNonNull("claveTemporal"));
    assertFalse(usuarios.loadUserByUsername(usuario).isEnabled());
    String admin=permisoAdministracion("admin-temporal-sintetica","ADMINISTRADOR");
    String coord=permisoAdministracion("coord-temporal-sintetica","COORDINACION");
    String reinicio="/api/identidad/cuentas/"+id+"/clave-temporal";
    assertEquals(403,post(http,reinicio,Map.of(),"Bearer "+coord).statusCode());
    var respuesta=post(http,reinicio,Map.of(),"Bearer "+admin);
    assertEquals(200,respuesta.statusCode());
    assertTrue(respuesta.headers().firstValue("Cache-Control").orElseThrow().contains("no-store"));
    String posterior=json.readTree(respuesta.body()).path("claveTemporal").asText();
    assertNotEquals(anterior,posterior);
    var cuenta=usuarios.loadUserByUsername(usuario);
    assertFalse(cuenta.isEnabled());
    assertFalse(claves.matches(anterior,cuenta.getPassword()));
    assertTrue(claves.matches(posterior,cuenta.getPassword()));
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

  @Test void reservaCodigoLargoSinPerderCerosYConservaLaValidacionDni() throws Exception {
    String acceso=token("erp-integracion","identidad.provision");
    UUID persona=UUID.randomUUID();
    String codigo="000001234567890123";
    assertEquals(422,crear(persona,"ESTUDIANTE",codigo,acceso).statusCode());
    assertEquals(200,crear(persona,"ESTUDIANTE",codigo,acceso,true).statusCode());
    assertEquals(200,crear(persona,"ESTUDIANTE",codigo,acceso,true).statusCode());
    assertEquals(409,crear(UUID.randomUUID(),"ESTUDIANTE",codigo,acceso,true).statusCode());
    assertEquals(409,crear(persona,"ESTUDIANTE","00111111111",acceso,true).statusCode());
    assertEquals(1,db.queryForObject("""
        SELECT count(*) FROM cuentas WHERE referencia_erp=? AND usuario=? AND NOT activo AND resguardo_siagie
        """,Integer.class,persona,codigo));
    var apoderado=new RegistroFamiliar.Persona("00089180","Apoderado Ensayo Histórico");
    var alumno=new RegistroFamiliar.Persona(codigo,"Estudiante Ensayo Histórico");
    String clave="ensayo-familiar-codigo-2026";
    assertThrows(ResponseStatusException.class,()->RegistroFamiliar.candidato(
        new RegistroFamiliar.Envio(2027,apoderado,java.util.List.of(alumno),clave,null)));
    var solicitud=registroFamiliar.enviar(new RegistroFamiliar.Envio(2026,apoderado,java.util.List.of(alumno),clave,null));
    var resultado=registroFamiliar.decidir(solicitud.comprobante(),
        new RegistroFamiliar.Decision(2026,true,java.util.Map.of(codigo,persona)));
    assertEquals("HABILITADA",resultado.get(codigo));
    var usuario=usuarios.loadUserByUsername(codigo);
    assertTrue(usuario.isEnabled());
    assertTrue(claves.matches(clave,usuario.getPassword()));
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
    return crear(persona,tipo,usuario,token,false);
  }

  private HttpResponse<String> crear(UUID persona,String tipo,String usuario,String token,boolean codigo) throws Exception {
    var req=HttpRequest.newBuilder(uri("/api/identidad/integracion/v1/cuentas/"+persona+"/"+tipo+"/siagie"))
        .header("Content-Type","application/json");
    if (token!=null) req.header("Authorization","Bearer "+token);
    req.PUT(HttpRequest.BodyPublishers.ofString(json.writeValueAsString(new IntegracionCuentasController.CuentaSiagie(usuario,codigo))));
    return http.send(req.build(),HttpResponse.BodyHandlers.ofString());
  }
  private URI uri(String ruta) { return URI.create("http://127.0.0.1:"+puerto+ruta); }
}
