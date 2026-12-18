package pe.boston.erp.documentos.api;

import jakarta.servlet.http.HttpServletRequest;
import java.io.IOException;
import java.util.UUID;
import org.springframework.http.CacheControl;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.security.core.Authentication;
import org.springframework.web.bind.annotation.*;
import org.springframework.web.server.ResponseStatusException;
import pe.boston.erp.documentos.application.LotesSiagie;
import pe.boston.erp.documentos.application.LotesSiagie.Lote;
import pe.boston.erp.plataforma.AccesoErp;

@RestController
@RequestMapping("/api/erp/v1/documentos/siagie/lotes")
public class SiagieController {
  public record Crear(int cantidad) {}

  private final LotesSiagie lotes;

  public SiagieController(LotesSiagie lotes) { this.lotes = lotes; }

  @PostMapping
  public ResponseEntity<Lote> crear(@RequestBody Crear datos, Authentication auth) {
    return privado(HttpStatus.CREATED, lotes.crear(actor(auth),datos.cantidad()));
  }

  @GetMapping("/activo")
  public ResponseEntity<Lote> activo(Authentication auth) {
    Lote lote = lotes.activo(actor(auth));
    return privado(lote == null ? HttpStatus.NO_CONTENT : HttpStatus.OK, lote);
  }

  @GetMapping
  public ResponseEntity<java.util.List<LotesSiagie.Resumen>> recientes(Authentication auth) {
    return privado(HttpStatus.OK, lotes.recientes(actor(auth)));
  }

  @GetMapping("/{id}")
  public ResponseEntity<Lote> consultar(@PathVariable UUID id, Authentication auth) {
    return privado(HttpStatus.OK, lotes.consultar(actor(auth),id));
  }

  @PutMapping(value="/{id}/archivos/{posicion}", consumes=MediaType.APPLICATION_OCTET_STREAM_VALUE)
  public ResponseEntity<Void> recibir(@PathVariable UUID id, @PathVariable int posicion,
      HttpServletRequest request, Authentication auth) throws IOException {
    String actor = actor(auth);
    lotes.recibir(actor,id,posicion,request.getInputStream().readNBytes(LotesSiagie.LIMITE_BYTES+1));
    return privado(HttpStatus.NO_CONTENT,null);
  }

  @PostMapping("/{id}/diagnosticar")
  public ResponseEntity<Lote> diagnosticar(@PathVariable UUID id, Authentication auth) {
    return privado(HttpStatus.ACCEPTED, lotes.iniciar(actor(auth),id));
  }

  private static String actor(Authentication auth) {
    try { return AccesoErp.actor(auth); }
    catch (SecurityException e) { throw new ResponseStatusException(HttpStatus.FORBIDDEN); }
  }

  private static <T> ResponseEntity<T> privado(HttpStatus estado, T dato) {
    return ResponseEntity.status(estado).cacheControl(CacheControl.noStore()).body(dato);
  }
}
