package pe.boston.erp.documentos.api;

import java.io.IOException;
import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.time.Duration;
import java.util.List;
import java.util.UUID;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.http.CacheControl;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.security.oauth2.jwt.Jwt;
import org.springframework.web.bind.annotation.*;
import org.springframework.web.server.ResponseStatusException;
import pe.boston.erp.documentos.application.DocumentosPropios;
import pe.boston.erp.documentos.application.CertificadosTaller;
import pe.boston.erp.documentos.application.CertificadosTrabajo;
import pe.boston.erp.documentos.application.PlanLectorPropio;

@RestController
@RequestMapping("/api/erp/v1/integracion/documentos-propios")
public class DocumentosPropiosController {
  private final DocumentosPropios documentos;
  private final CertificadosTaller certificados;
  private final PlanLectorPropio planLector;
  private final CertificadosTrabajo laborales;
  private final URI estado;
  private final HttpClient http=HttpClient.newBuilder().connectTimeout(Duration.ofSeconds(3)).build();

  public DocumentosPropiosController(DocumentosPropios documentos,CertificadosTaller certificados,PlanLectorPropio planLector,
      CertificadosTrabajo laborales,
      @Value("${BOSTON_IDENTIDAD_URL:http://identidad:9000}") String identidad) {
    this.documentos=documentos;
    this.certificados=certificados;
    this.planLector=planLector;
    this.laborales=laborales;
    this.estado=URI.create(identidad+"/api/identidad/documentos/estado");
  }

  @GetMapping
  public ResponseEntity<List<DocumentosPropios.Edicion>> listar(@AuthenticationPrincipal Jwt actor) {
    return ResponseEntity.ok().cacheControl(CacheControl.noStore()).body(documentos.listar(estudiante(actor)));
  }

  @GetMapping("/{edicion}")
  public ResponseEntity<byte[]> pdf(@AuthenticationPrincipal Jwt actor,@PathVariable UUID edicion) {
    return ResponseEntity.ok().cacheControl(CacheControl.noStore()).contentType(MediaType.APPLICATION_PDF)
      .body(documentos.leer(estudiante(actor),edicion));
  }

  @GetMapping("/certificados")
  public ResponseEntity<List<CertificadosTaller.Propio>> certificados(@AuthenticationPrincipal Jwt actor) {
    return ResponseEntity.ok().cacheControl(CacheControl.noStore()).body(certificados.propios(estudiante(actor)));
  }

  @GetMapping("/certificados/{edicion}")
  public ResponseEntity<byte[]> certificado(@AuthenticationPrincipal Jwt actor,@PathVariable UUID edicion) {
    return ResponseEntity.ok().cacheControl(CacheControl.noStore()).contentType(MediaType.APPLICATION_PDF)
      .body(certificados.pdfPropio(estudiante(actor),edicion));
  }

  @GetMapping("/plan-lector")
  public ResponseEntity<List<PlanLectorPropio.Plan>> planLector(@AuthenticationPrincipal Jwt actor) {
    return ResponseEntity.ok().cacheControl(CacheControl.noStore()).body(planLector.listar(estudiante(actor)));
  }

  @GetMapping("/plan-lector/pdf")
  public ResponseEntity<byte[]> planLectorPdf(@AuthenticationPrincipal Jwt actor) {
    return ResponseEntity.ok().cacheControl(CacheControl.noStore()).contentType(MediaType.APPLICATION_PDF)
      .body(planLector.leer(estudiante(actor)));
  }

  @GetMapping("/laborales")
  public ResponseEntity<List<CertificadosTrabajo.Documento>> laborales(@AuthenticationPrincipal Jwt actor) {
    return ResponseEntity.ok().cacheControl(CacheControl.noStore()).body(laborales.propios(titular(actor)));
  }

  @GetMapping("/laborales/{id}")
  public ResponseEntity<byte[]> laboral(@AuthenticationPrincipal Jwt actor,@PathVariable UUID id) {
    return ResponseEntity.ok().cacheControl(CacheControl.noStore()).contentType(MediaType.APPLICATION_PDF)
      .body(laborales.pdf(id,titular(actor)));
  }

  private UUID estudiante(Jwt actor) { return titular(actor); }

  private UUID titular(Jwt actor) {
    var solicitud=HttpRequest.newBuilder(estado).timeout(Duration.ofSeconds(5))
      .header("Authorization","Bearer "+actor.getTokenValue()).GET().build();
    int codigo;
    try { codigo=http.send(solicitud,HttpResponse.BodyHandlers.discarding()).statusCode(); }
    catch (InterruptedException error) {
      Thread.currentThread().interrupt();
      throw new ResponseStatusException(HttpStatus.SERVICE_UNAVAILABLE,"Identidad temporalmente inaccesible");
    } catch (IOException error) {
      throw new ResponseStatusException(HttpStatus.SERVICE_UNAVAILABLE,"Identidad temporalmente inaccesible");
    }
    if (codigo==401 || codigo==403) throw new ResponseStatusException(HttpStatus.FORBIDDEN);
    if (codigo!=204) throw new ResponseStatusException(HttpStatus.SERVICE_UNAVAILABLE,"No se pudo verificar el acceso");
    return UUID.fromString(actor.getClaimAsString("referencia_erp"));
  }
}
