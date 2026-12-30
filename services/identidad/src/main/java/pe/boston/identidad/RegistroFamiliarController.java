package pe.boston.identidad;

import java.util.Map;
import java.util.UUID;
import org.springframework.http.CacheControl;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.*;

@RestController
class RegistroFamiliarController {
  private final RegistroFamiliar servicio;

  RegistroFamiliarController(RegistroFamiliar servicio) { this.servicio=servicio; }

  @PostMapping(path="/api/identidad/familiar/solicitudes",consumes=MediaType.APPLICATION_JSON_VALUE)
  ResponseEntity<?> enviar(@RequestBody RegistroFamiliar.Envio envio) {
    return privado(servicio.enviar(envio));
  }

  record Consulta(UUID comprobante) {}
  @PostMapping(path="/api/identidad/familiar/seguimiento",consumes=MediaType.APPLICATION_JSON_VALUE)
  ResponseEntity<?> consultar(@RequestBody Consulta consulta) {
    return privado(servicio.recibo(consulta.comprobante(),false));
  }

  @GetMapping("/api/identidad/integracion/v1/familiar")
  ResponseEntity<?> pendientes(@RequestParam(defaultValue="0") int pagina) {
    return privado(Map.of("total",servicio.cantidad(),"solicitudes",servicio.pendientes(Math.clamp(pagina,0,10000))));
  }

  @GetMapping("/api/identidad/integracion/v1/familiar/resueltas")
  ResponseEntity<?> resueltas(@RequestParam(defaultValue="0") int pagina) {
    return privado(Map.of("total",servicio.cantidadResueltas(),"solicitudes",servicio.resueltas(Math.clamp(pagina,0,10000))));
  }

  @GetMapping("/api/identidad/integracion/v1/familiar/{id}/apoderado")
  ResponseEntity<?> apoderado(@PathVariable UUID id) { return privado(servicio.apoderado(id)); }

  @GetMapping("/api/identidad/integracion/v1/familiar/conteo")
  ResponseEntity<?> conteo() { return privado(servicio.conteo()); }

  @GetMapping("/api/identidad/integracion/v1/familiar/{id}")
  ResponseEntity<?> detalle(@PathVariable UUID id) { return privado(servicio.estudiantes(id)); }

  @PutMapping("/api/identidad/integracion/v1/familiar/{id}")
  ResponseEntity<?> decidir(@PathVariable UUID id,@RequestBody RegistroFamiliar.Decision decision) {
    return privado(servicio.decidir(id,decision));
  }

  private static ResponseEntity<?> privado(Object contenido) {
    return ResponseEntity.ok().cacheControl(CacheControl.noStore()).body(contenido);
  }
}
