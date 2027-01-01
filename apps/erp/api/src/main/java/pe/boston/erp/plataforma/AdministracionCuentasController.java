package pe.boston.erp.plataforma;

import java.io.IOException;
import java.net.URI;
import java.net.URLEncoder;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.nio.charset.StandardCharsets;
import java.time.Duration;
import java.util.UUID;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.http.CacheControl;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.security.oauth2.client.OAuth2AuthorizedClient;
import org.springframework.security.oauth2.client.annotation.RegisteredOAuth2AuthorizedClient;
import org.springframework.security.oauth2.core.oidc.user.OidcUser;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.bind.annotation.*;
import org.springframework.web.server.ResponseStatusException;
import pe.boston.erp.personas.PersonasParaCuentas;

@RestController
@RequestMapping("/api/erp/v1/administracion/cuentas")
public class AdministracionCuentasController {
  record Estado(Boolean activo) {}
  record Retiro(String confirmacion) {}
  record AltaRecursosHumanos(String claveInicial) {
    @Override public String toString() { return "AltaRecursosHumanos[credencial reservada]"; }
  }
  private final String identidad;
  private final IntegracionInstitucional integracion;
  private final PersonasParaCuentas personas;
  private final HttpClient http=HttpClient.newBuilder().connectTimeout(Duration.ofSeconds(3)).build();

  AdministracionCuentasController(@Value("${BOSTON_IDENTIDAD_URL:http://identidad:9000}") String identidad,
      IntegracionInstitucional integracion,PersonasParaCuentas personas) {
    this.identidad=identidad+"/api/identidad";
    this.integracion=integracion;
    this.personas=personas;
  }

  @GetMapping
  ResponseEntity<String> listar(@RegisteredOAuth2AuthorizedClient("boston-erp") OAuth2AuthorizedClient cliente,
      @RequestParam(defaultValue="") String usuario,@RequestParam(defaultValue="0") int pagina) {
    var ruta="/administracion/cuentas?pagina="+pagina+"&usuario="+URLEncoder.encode(usuario,StandardCharsets.UTF_8);
    return ResponseEntity.ok().cacheControl(CacheControl.noStore()).contentType(MediaType.APPLICATION_JSON)
      .body(enviar(peticion(ruta,cliente).GET().build()));
  }

  @PutMapping("/{id}/estado") @ResponseStatus(HttpStatus.NO_CONTENT)
  void estado(@AuthenticationPrincipal OidcUser actor,
      @RegisteredOAuth2AuthorizedClient("boston-erp") OAuth2AuthorizedClient cliente,
      @PathVariable UUID id,@RequestBody Estado datos) {
    if (datos.activo()==null) throw new ResponseStatusException(HttpStatus.BAD_REQUEST);
    if (!datos.activo() && id.toString().equals(actor.getClaimAsString("cuenta_id")))
      throw new ResponseStatusException(HttpStatus.CONFLICT,"No puedes suspender tu propia cuenta");
    enviar(peticion("/cuentas/"+id+"/estado",cliente).header("Content-Type","application/json")
      .PUT(HttpRequest.BodyPublishers.ofString("{\"activo\":"+datos.activo()+"}")).build());
  }

  @PostMapping("/recursos-humanos") @ResponseStatus(HttpStatus.NO_CONTENT)
  void crearRecursosHumanos(@RegisteredOAuth2AuthorizedClient("boston-erp") OAuth2AuthorizedClient cliente,
      @RequestBody AltaRecursosHumanos datos) {
    if (datos.claveInicial()==null || datos.claveInicial().length()<12 || datos.claveInicial().length()>128)
      throw new ResponseStatusException(HttpStatus.BAD_REQUEST,"La contraseña debe tener entre 12 y 128 caracteres");
    try {
      byte[] json=new com.fasterxml.jackson.databind.ObjectMapper().writeValueAsBytes(java.util.Map.of(
          "usuario","rrhhboston","tipo","RECURSOS_HUMANOS","claveInicial",datos.claveInicial(),"developer",false));
      enviar(peticion("/cuentas",cliente).header("Content-Type","application/json")
          .POST(HttpRequest.BodyPublishers.ofByteArray(json)).build());
    } catch (com.fasterxml.jackson.core.JsonProcessingException error) {
      throw new ResponseStatusException(HttpStatus.BAD_REQUEST,"Datos de cuenta inválidos");
    }
  }

  @PostMapping("/{id}/clave-temporal")
  ResponseEntity<String> temporal(@PathVariable UUID id,
      @RegisteredOAuth2AuthorizedClient("boston-erp") OAuth2AuthorizedClient cliente) {
    return ResponseEntity.ok().cacheControl(CacheControl.noStore()).contentType(MediaType.APPLICATION_JSON)
      .body(enviar(peticion("/cuentas/"+id+"/clave-temporal",cliente).POST(HttpRequest.BodyPublishers.noBody()).build()));
  }

  @PostMapping("/{id}/habilitar") @ResponseStatus(HttpStatus.NO_CONTENT)
  void habilitar(@PathVariable UUID id,@RegisteredOAuth2AuthorizedClient("boston-erp") OAuth2AuthorizedClient cliente) {
    enviar(peticion("/cuentas/"+id+"/habilitar-estudiante",cliente).POST(HttpRequest.BodyPublishers.noBody()).build());
  }

  @PostMapping("/{id}/retiro-laboral") @ResponseStatus(HttpStatus.NO_CONTENT) @Transactional
  void retirarLaboral(@PathVariable UUID id,@RequestBody Retiro datos,@AuthenticationPrincipal OidcUser actor) {
    if (!"RETIRAR".equals(datos.confirmacion()))
      throw new ResponseStatusException(HttpStatus.BAD_REQUEST,"Escribe RETIRAR para confirmar");
    UUID persona=integracion.personaParaRetiroLaboral(id);
    if (!personas.admiteRetiroLaboral(persona))
      throw new ResponseStatusException(HttpStatus.CONFLICT,"La ficha conserva documentación o un uso institucional que impide retirar la cuenta");
    integracion.retirarCuentaLaboral(id,persona,actor.getSubject());
  }

  @ExceptionHandler(ResponseStatusException.class)
  ResponseEntity<java.util.Map<String,String>> respuestaError(ResponseStatusException error) {
    return ResponseEntity.status(error.getStatusCode()).body(java.util.Map.of("mensaje",
        error.getReason()==null?"No se pudo completar la operación de cuenta":error.getReason()));
  }

  private HttpRequest.Builder peticion(String ruta, OAuth2AuthorizedClient cliente) {
    return HttpRequest.newBuilder(URI.create(identidad+ruta)).timeout(Duration.ofSeconds(8))
      .header("Authorization","Bearer "+cliente.getAccessToken().getTokenValue());
  }

  private String enviar(HttpRequest solicitud) {
    try {
      var respuesta=http.send(solicitud,HttpResponse.BodyHandlers.ofString());
      return switch(respuesta.statusCode()) {
        case 200,201,204 -> respuesta.body();
        case 400,401,403,404 -> throw new ResponseStatusException(HttpStatus.valueOf(respuesta.statusCode()));
        case 409 -> throw new ResponseStatusException(HttpStatus.CONFLICT,"La cuenta ya existe o no admite esta operación");
        default -> throw new ResponseStatusException(HttpStatus.SERVICE_UNAVAILABLE,"Identidad temporalmente inaccesible");
      };
    } catch (InterruptedException error) {
      Thread.currentThread().interrupt();
      throw new ResponseStatusException(HttpStatus.SERVICE_UNAVAILABLE,"Comunicación con Identidad interrumpida");
    } catch (IOException error) {
      throw new ResponseStatusException(HttpStatus.SERVICE_UNAVAILABLE,"Identidad temporalmente inaccesible");
    }
  }
}
