package pe.boston.erp.documentos.api;

import java.util.List;
import java.util.UUID;
import org.springframework.http.CacheControl;
import org.springframework.http.ContentDisposition;
import org.springframework.http.HttpHeaders;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.security.core.Authentication;
import org.springframework.web.bind.annotation.*;
import pe.boston.erp.documentos.application.CertificadosTrabajo;
import pe.boston.erp.plataforma.AccesoErp;
import pe.boston.erp.plataforma.IntegracionInstitucional;

@RestController
@RequestMapping("/api/erp/v1/documentos/certificados-trabajo")
class CertificadosTrabajoController {
  record Emision(CertificadosTrabajo.Fila certificado,IntegracionInstitucional.AccesoLaboral acceso) {}
  record Descarte(String confirmacion) {}
  record Revision(String mensaje,List<CertificadosTrabajo.Candidata> candidatas) {}
  private final CertificadosTrabajo certificados;
  CertificadosTrabajoController(CertificadosTrabajo certificados) { this.certificados=certificados; }

  @GetMapping("/cargos")
  List<String> cargos() { return certificados.cargos(); }

  @GetMapping
  ResponseEntity<List<CertificadosTrabajo.Fila>> listar(@RequestParam(required=false) Integer anio,
      @RequestParam(required=false) String dni,@RequestParam(required=false) String nombres,
      @RequestParam(required=false) String apellidos,@RequestParam(required=false) CertificadosTrabajo.Firmante firmante,
      @RequestParam(defaultValue="0") int pagina) {
    return ResponseEntity.ok().cacheControl(CacheControl.noStore()).body(certificados.listar(anio,dni,nombres,apellidos,firmante,pagina));
  }

  @PostMapping
  ResponseEntity<Emision> emitir(@RequestBody CertificadosTrabajo.Entrada datos,Authentication actor) {
    var certificado=certificados.emitir(datos,AccesoErp.actor(actor));
    return ResponseEntity.ok().cacheControl(CacheControl.noStore()).body(new Emision(certificado,certificados.cuenta(certificado.id())));
  }

  @PostMapping("/{id}/cuenta")
  ResponseEntity<IntegracionInstitucional.AccesoLaboral> cuenta(@PathVariable UUID id) {
    return ResponseEntity.ok().cacheControl(CacheControl.noStore()).body(certificados.cuenta(id));
  }

  @GetMapping("/{id}/pdf")
  ResponseEntity<byte[]> pdf(@PathVariable UUID id,@RequestParam(defaultValue="false") boolean descargar) {
    var disposicion=descargar ? ContentDisposition.attachment() : ContentDisposition.inline();
    return ResponseEntity.ok().cacheControl(CacheControl.noStore()).contentType(MediaType.APPLICATION_PDF)
      .header(HttpHeaders.CONTENT_DISPOSITION,disposicion.filename("certificado-de-trabajo.pdf").build().toString())
      .header("X-Content-Type-Options","nosniff").body(certificados.pdf(id,null));
  }

  @PostMapping("/{id}/publicar")
  CertificadosTrabajo.Fila publicar(@PathVariable UUID id,Authentication actor) {
    return certificados.publicar(id,AccesoErp.actor(actor));
  }

  @PostMapping("/{id}/descartar")
  ResponseEntity<Void> descartar(@PathVariable UUID id,@RequestBody Descarte datos,Authentication actor) {
    if (!"DESCARTAR".equals(datos.confirmacion())) throw new IllegalArgumentException("Escribe DESCARTAR para confirmar");
    certificados.descartar(id,AccesoErp.actor(actor));
    return ResponseEntity.noContent().cacheControl(CacheControl.noStore()).build();
  }

  @ExceptionHandler(CertificadosTrabajo.RevisarIdentidad.class)
  ResponseEntity<Revision> revisar(CertificadosTrabajo.RevisarIdentidad error) {
    return ResponseEntity.status(org.springframework.http.HttpStatus.CONFLICT).cacheControl(CacheControl.noStore())
        .body(new Revision(error.getMessage(),error.candidatas));
  }

  @ExceptionHandler(org.springframework.web.server.ResponseStatusException.class)
  ResponseEntity<java.util.Map<String,String>> error(org.springframework.web.server.ResponseStatusException error) {
    String mensaje=error.getReason()==null?"El certificado no está disponible":error.getReason();
    return ResponseEntity.status(error.getStatusCode()).cacheControl(CacheControl.noStore())
        .body(java.util.Map.of("mensaje",mensaje));
  }

  @ExceptionHandler(IllegalArgumentException.class)
  ResponseEntity<java.util.Map<String,String>> datosInvalidos(IllegalArgumentException error) {
    return ResponseEntity.badRequest().cacheControl(CacheControl.noStore())
        .body(java.util.Map.of("mensaje",error.getMessage()==null?"Datos del certificado inválidos":error.getMessage()));
  }

  @ExceptionHandler(org.springframework.dao.DataIntegrityViolationException.class)
  ResponseEntity<java.util.Map<String,String>> registroEnConflicto() {
    return ResponseEntity.status(org.springframework.http.HttpStatus.CONFLICT).cacheControl(CacheControl.noStore())
        .body(java.util.Map.of("mensaje","La identificación o la vigencia de la condición requiere revisión en Personas"));
  }
}
