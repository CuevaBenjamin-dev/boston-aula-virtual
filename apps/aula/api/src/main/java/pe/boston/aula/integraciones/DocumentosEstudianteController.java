package pe.boston.aula.integraciones;

import java.util.UUID;
import org.springframework.http.CacheControl;
import org.springframework.http.ContentDisposition;
import org.springframework.http.HttpHeaders;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.security.oauth2.client.OAuth2AuthorizedClient;
import org.springframework.security.oauth2.client.annotation.RegisteredOAuth2AuthorizedClient;
import org.springframework.security.oauth2.core.oidc.user.OidcUser;
import org.springframework.web.bind.annotation.*;
import org.springframework.web.server.ResponseStatusException;

@RestController
@RequestMapping("/api/aula/documentos")
public class DocumentosEstudianteController {
  private final ErpCliente erp;

  public DocumentosEstudianteController(ErpCliente erp) { this.erp=erp; }

  @GetMapping
  public ResponseEntity<byte[]> listar(@AuthenticationPrincipal OidcUser actor,
      @RegisteredOAuth2AuthorizedClient("boston") OAuth2AuthorizedClient cliente) {
    return ResponseEntity.ok().cacheControl(CacheControl.noStore()).contentType(MediaType.APPLICATION_JSON)
      .body(erp.documentoPropio(credencial(actor,cliente),null));
  }

  @GetMapping("/{edicion}")
  public ResponseEntity<byte[]> pdf(@AuthenticationPrincipal OidcUser actor,
      @RegisteredOAuth2AuthorizedClient("boston") OAuth2AuthorizedClient cliente,
      @PathVariable UUID edicion,@RequestParam(defaultValue="false") boolean descargar) {
    var disposicion=descargar?ContentDisposition.attachment():ContentDisposition.inline();
    return ResponseEntity.ok().cacheControl(CacheControl.noStore()).contentType(MediaType.APPLICATION_PDF)
      .header(HttpHeaders.CONTENT_DISPOSITION,disposicion.filename("libreta-siagie.pdf").build().toString())
      .body(erp.documentoPropio(credencial(actor,cliente),edicion));
  }

  @GetMapping("/certificados")
  public ResponseEntity<byte[]> certificados(@AuthenticationPrincipal OidcUser actor,
      @RegisteredOAuth2AuthorizedClient("boston") OAuth2AuthorizedClient cliente) {
    return ResponseEntity.ok().cacheControl(CacheControl.noStore()).contentType(MediaType.APPLICATION_JSON)
      .body(erp.certificadoPropio(credencial(actor,cliente),null));
  }

  @GetMapping("/certificados/{edicion}")
  public ResponseEntity<byte[]> certificado(@AuthenticationPrincipal OidcUser actor,
      @RegisteredOAuth2AuthorizedClient("boston") OAuth2AuthorizedClient cliente,
      @PathVariable UUID edicion,@RequestParam(defaultValue="false") boolean descargar) {
    var disposicion=descargar?ContentDisposition.attachment():ContentDisposition.inline();
    return ResponseEntity.ok().cacheControl(CacheControl.noStore()).contentType(MediaType.APPLICATION_PDF)
      .header(HttpHeaders.CONTENT_DISPOSITION,disposicion.filename("certificado-taller.pdf").build().toString())
      .header("X-Content-Type-Options","nosniff")
      .body(erp.certificadoPropio(credencial(actor,cliente),edicion));
  }

  @GetMapping("/plan-lector")
  public ResponseEntity<byte[]> planLector(@AuthenticationPrincipal OidcUser actor,
      @RegisteredOAuth2AuthorizedClient("boston") OAuth2AuthorizedClient cliente) {
    return ResponseEntity.ok().cacheControl(CacheControl.noStore()).contentType(MediaType.APPLICATION_JSON)
      .body(erp.planLectorPropio(credencial(actor,cliente),false));
  }

  @GetMapping("/plan-lector/pdf")
  public ResponseEntity<byte[]> planLectorPdf(@AuthenticationPrincipal OidcUser actor,
      @RegisteredOAuth2AuthorizedClient("boston") OAuth2AuthorizedClient cliente,
      @RequestParam(defaultValue="false") boolean descargar) {
    var disposicion=descargar?ContentDisposition.attachment():ContentDisposition.inline();
    return ResponseEntity.ok().cacheControl(CacheControl.noStore()).contentType(MediaType.APPLICATION_PDF)
      .header(HttpHeaders.CONTENT_DISPOSITION,disposicion.filename("plan-lector-2027.pdf").build().toString())
      .header("X-Content-Type-Options","nosniff")
      .body(erp.planLectorPropio(credencial(actor,cliente),true));
  }

  @GetMapping("/laborales")
  public ResponseEntity<byte[]> laborales(@AuthenticationPrincipal OidcUser actor,
      @RegisteredOAuth2AuthorizedClient("boston") OAuth2AuthorizedClient cliente) {
    return ResponseEntity.ok().cacheControl(CacheControl.noStore()).contentType(MediaType.APPLICATION_JSON)
      .body(erp.laboralPropio(credencial(actor,cliente,"DOCENTE"),null));
  }

  @GetMapping("/laborales/{id}")
  public ResponseEntity<byte[]> laboral(@AuthenticationPrincipal OidcUser actor,
      @RegisteredOAuth2AuthorizedClient("boston") OAuth2AuthorizedClient cliente,
      @PathVariable UUID id,@RequestParam(defaultValue="false") boolean descargar) {
    var disposicion=descargar?ContentDisposition.attachment():ContentDisposition.inline();
    return ResponseEntity.ok().cacheControl(CacheControl.noStore()).contentType(MediaType.APPLICATION_PDF)
      .header(HttpHeaders.CONTENT_DISPOSITION,disposicion.filename("documento-laboral.pdf").build().toString())
      .header("X-Content-Type-Options","nosniff").body(erp.laboralPropio(credencial(actor,cliente,"DOCENTE"),id));
  }

  private String credencial(OidcUser actor, OAuth2AuthorizedClient cliente) {
    return credencial(actor,cliente,"ESTUDIANTE");
  }

  private String credencial(OidcUser actor, OAuth2AuthorizedClient cliente,String tipo) {
    if (actor==null || cliente==null || !tipo.equals(actor.getClaimAsString("tipo")))
      throw new ResponseStatusException(HttpStatus.FORBIDDEN);
    return cliente.getAccessToken().getTokenValue();
  }
}
