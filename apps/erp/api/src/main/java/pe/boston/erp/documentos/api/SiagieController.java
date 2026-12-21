package pe.boston.erp.documentos.api;

import jakarta.servlet.http.HttpServletRequest;
import java.io.IOException;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import org.springframework.http.CacheControl;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.security.core.Authentication;
import org.springframework.web.bind.annotation.*;
import org.springframework.web.server.ResponseStatusException;
import pe.boston.erp.documentos.application.AmbitoSiagie;
import pe.boston.erp.documentos.application.IncorporacionSiagie;
import pe.boston.erp.documentos.application.IncorporacionSiagie.Configuracion;
import pe.boston.erp.documentos.application.IncorporacionSiagie.Incorporada;
import pe.boston.erp.documentos.application.IncorporacionSiagie.Resultado;
import pe.boston.erp.documentos.application.LotesSiagie;
import pe.boston.erp.documentos.application.LotesSiagie.Lote;
import pe.boston.erp.plataforma.AccesoErp;

@RestController
@RequestMapping("/api/erp/v1/documentos/siagie/lotes")
public class SiagieController {
  public record Crear(int cantidad,String modoPublicacion,AmbitoSiagie grupo,Integer esperados,Boolean correcciones) {}
  public record ConfirmarTutor(boolean aceptarTutor) {}

  private final LotesSiagie lotes;
  private final IncorporacionSiagie incorporacion;

  public SiagieController(LotesSiagie lotes, IncorporacionSiagie incorporacion) {
    this.lotes = lotes;
    this.incorporacion = incorporacion;
  }

  @GetMapping("/configuracion-incorporacion")
  public ResponseEntity<Configuracion> configuracion(Authentication auth) {
    actor(auth);
    return privado(HttpStatus.OK, incorporacion.configuracion());
  }

  @PutMapping("/configuracion-incorporacion")
  public ResponseEntity<Configuracion> configurar(@RequestBody Configuracion datos, Authentication auth) {
    String responsable=actor(auth);
    if (AccesoErp.coordinacion(auth))
      throw new ResponseStatusException(HttpStatus.FORBIDDEN,"Solo Dirección puede cambiar la configuración");
    return privado(HttpStatus.OK, incorporacion.configurar(responsable,datos.habilitado()));
  }

  @GetMapping("/{id}/incorporaciones")
  public ResponseEntity<List<Incorporada>> incorporaciones(@PathVariable UUID id, Authentication auth) {
    return privado(HttpStatus.OK, incorporacion.resultados(responsable(auth,id),id));
  }

  @PostMapping("/{id}/incorporar")
  public ResponseEntity<List<Resultado>> incorporarLote(@PathVariable UUID id, Authentication auth) {
    String responsable=actor(auth);
    soloDiagnostico(responsable,id);
    return privado(HttpStatus.OK, incorporacion.confirmar(responsable,id,null,false));
  }

  @PostMapping("/{id}/archivos/{posicion}/incorporar")
  public ResponseEntity<List<Resultado>> incorporarArchivo(@PathVariable UUID id, @PathVariable int posicion,
      @RequestBody ConfirmarTutor datos, Authentication auth) {
    String responsable=actor(auth);
    soloDiagnostico(responsable,id);
    return privado(HttpStatus.OK, incorporacion.confirmar(responsable,id,posicion,datos.aceptarTutor()));
  }

  @PostMapping
  public ResponseEntity<Lote> crear(@RequestBody Crear datos, Authentication auth) {
    return privado(HttpStatus.CREATED, lotes.crear(actor(auth),datos.cantidad(),datos.modoPublicacion(),
        datos.grupo(),datos.esperados(),Boolean.TRUE.equals(datos.correcciones())));
  }

  @GetMapping("/activo")
  public ResponseEntity<Lote> activo(Authentication auth) {
    Lote lote = lotes.activo(actor(auth));
    return privado(lote == null ? HttpStatus.NO_CONTENT : HttpStatus.OK, lote);
  }

  @GetMapping
  public ResponseEntity<java.util.List<LotesSiagie.Resumen>> recientes(Authentication auth) {
    return privado(HttpStatus.OK, lotes.recientes(actor(auth),!AccesoErp.coordinacion(auth)));
  }

  @GetMapping("/{id}")
  public ResponseEntity<Lote> consultar(@PathVariable UUID id, Authentication auth) {
    return privado(HttpStatus.OK, lotes.consultar(responsable(auth,id),id));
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

  private void soloDiagnostico(String actor,UUID id) {
    if (lotes.consultar(actor,id).modoPublicacion()!=null)
      throw new ResponseStatusException(HttpStatus.CONFLICT,"Este lote utiliza el procesamiento de libretas");
  }

  private String responsable(Authentication auth,UUID id) {
    return lotes.responsable(actor(auth),id,!AccesoErp.coordinacion(auth));
  }

  private static <T> ResponseEntity<T> privado(HttpStatus estado, T dato) {
    return ResponseEntity.status(estado).cacheControl(CacheControl.noStore()).body(dato);
  }

  @ExceptionHandler(ResponseStatusException.class)
  ResponseEntity<Map<String,String>> error(ResponseStatusException e) {
    return ResponseEntity.status(e.getStatusCode()).cacheControl(CacheControl.noStore()).body(
        Map.of("mensaje",e.getReason()==null?"No tienes acceso a la operación":e.getReason()));
  }
}
