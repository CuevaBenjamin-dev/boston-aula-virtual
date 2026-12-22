package pe.boston.erp.documentos.api;

import java.io.IOException;
import java.time.LocalDate;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.format.annotation.DateTimeFormat;
import org.springframework.http.CacheControl;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.security.core.Authentication;
import org.springframework.web.bind.annotation.*;
import org.springframework.web.multipart.MultipartFile;
import org.springframework.web.server.ResponseStatusException;
import pe.boston.erp.documentos.application.RegistroFirmas;
import pe.boston.erp.documentos.application.RegistroFirmas.*;
import pe.boston.erp.documentos.application.UsoFirmas;
import pe.boston.erp.documentos.application.UsoFirmas.*;
import pe.boston.erp.documentos.domain.PngDocumental;
import pe.boston.erp.plataforma.AccesoErp;

@RestController
@RequestMapping("/api/erp/v1/documentos/firmas")
public class FirmasDocumentalesController {
  public record Etiqueta(String etiqueta) {}
  public record Motivo(String motivo) {}
  public record TutorPlaneado(List<Tutoria> tutorias,List<TutoriaExistente> referenciaSiagie) {}
  private final RegistroFirmas firmas;
  private final UsoFirmas uso;
  public FirmasDocumentalesController(RegistroFirmas firmas,UsoFirmas uso) { this.firmas=firmas; this.uso=uso; }

  @GetMapping("/identidades")
  public ResponseEntity<List<Identidad>> identidades(@RequestParam String buscar,Authentication auth) {
    actor(auth);
    return privado(firmas.buscarIdentidades(buscar));
  }

  @GetMapping("/titulares")
  public ResponseEntity<List<Titular>> titulares(Authentication auth) {
    actor(auth);
    return privado(firmas.titulares());
  }

  @PostMapping("/titulares")
  public ResponseEntity<Titular> registrar(@RequestBody Identidad entrada,Authentication auth) {
    if ("INSTITUCIONAL".equals(entrada.origen())) {
      String actor=direccion(auth);
      if (entrada.referencia()!=null || entrada.nombre()!=null)
        throw new ResponseStatusException(HttpStatus.BAD_REQUEST,"Dirección institucional se registra sin nombre ni ficha personal.");
      return privado(firmas.registrarDireccion(actor));
    }
    return privado(firmas.registrar(actor(auth),entrada));
  }

  @PostMapping("/titulares/{id}/conciliar")
  public ResponseEntity<Titular> conciliar(@PathVariable UUID id,@RequestBody Identidad entrada,Authentication auth) {
    return privado(firmas.conciliar(actor(auth),id,entrada));
  }

  @GetMapping("/titulares/{id}/imagenes")
  public ResponseEntity<List<Firma>> imagenes(@PathVariable UUID id,Authentication auth) {
    actor(auth);
    return privado(firmas.firmas(id));
  }

  @PostMapping(value="/titulares/{id}/imagenes",consumes=MediaType.MULTIPART_FORM_DATA_VALUE)
  public ResponseEntity<Imagen> registrarImagen(@PathVariable UUID id,@RequestParam String tipo,@RequestParam String etiqueta,
      @RequestParam @DateTimeFormat(iso=DateTimeFormat.ISO.DATE) LocalDate desde,
      @RequestParam(required=false) @DateTimeFormat(iso=DateTimeFormat.ISO.DATE) LocalDate hasta,
      @RequestPart("archivo") MultipartFile archivo,Authentication auth) throws IOException {
    return privado(firmas.registrarImagen(actor(auth),id,tipo,etiqueta,desde,hasta,leer(archivo)));
  }

  @PutMapping("/imagenes/{id}")
  public ResponseEntity<Void> renombrar(@PathVariable UUID id,@RequestBody Etiqueta datos,Authentication auth) {
    firmas.renombrar(actor(auth),id,datos.etiqueta());
    return ResponseEntity.noContent().cacheControl(CacheControl.noStore()).build();
  }

  @GetMapping("/imagenes/{id}/versiones")
  public ResponseEntity<List<Version>> versiones(@PathVariable UUID id,Authentication auth) {
    actor(auth);
    return privado(firmas.versiones(id));
  }

  @PostMapping(value="/imagenes/{id}/versiones",consumes=MediaType.MULTIPART_FORM_DATA_VALUE)
  public ResponseEntity<Version> guardarVersion(@PathVariable UUID id,
      @RequestParam @DateTimeFormat(iso=DateTimeFormat.ISO.DATE) LocalDate desde,
      @RequestParam(required=false) @DateTimeFormat(iso=DateTimeFormat.ISO.DATE) LocalDate hasta,
      @RequestPart("archivo") MultipartFile archivo,Authentication auth) throws IOException {
    return privado(firmas.guardarVersion(actor(auth),id,desde,hasta,leer(archivo)));
  }

  @GetMapping("/versiones/{id}/imagen")
  public ResponseEntity<byte[]> imagen(@PathVariable UUID id,Authentication auth) {
    byte[] contenido=firmas.imagen(actor(auth),id);
    return ResponseEntity.ok().contentType(MediaType.IMAGE_PNG).cacheControl(CacheControl.noStore())
      .header("Cross-Origin-Resource-Policy","same-origin").header("X-Content-Type-Options","nosniff")
      .body(contenido);
  }

  @GetMapping("/tutorias")
  public ResponseEntity<TutorPlaneado> tutorias(@RequestParam int anio,Authentication auth) {
    actor(auth);
    return privado(new TutorPlaneado(uso.tutorias(anio),uso.referenciaSiagie(anio)));
  }

  @PostMapping("/tutorias")
  public ResponseEntity<Tutoria> asignar(@RequestBody NuevaTutoria datos,Authentication auth) {
    return privado(uso.asignar(actor(auth),datos));
  }

  @PostMapping("/tutorias/{id}/relevo")
  public ResponseEntity<Tutoria> relevar(@PathVariable UUID id,@RequestBody Relevo datos,Authentication auth) {
    return privado(uso.relevar(actor(auth),id,datos));
  }

  @GetMapping("/versiones/{id}/autorizaciones")
  public ResponseEntity<List<Autorizacion>> autorizaciones(@PathVariable UUID id,Authentication auth) {
    actor(auth);
    return privado(uso.autorizaciones(id));
  }

  @PostMapping("/versiones/{id}/autorizaciones")
  public ResponseEntity<Autorizacion> autorizar(@PathVariable UUID id,@RequestBody Autorizar datos,Authentication auth) {
    String responsable=actor(auth);
    if (AccesoErp.coordinacion(auth) && !("TUTORIA".equals(datos.funcion()) && "LIBRETA_SIAGIE".equals(datos.tipoDocumental())))
      throw new ResponseStatusException(HttpStatus.FORBIDDEN,"Coordinación puede autorizar firmas de tutoría para libretas SIAGIE.");
    return privado(uso.autorizar(responsable,id,datos));
  }

  @PostMapping("/autorizaciones/{id}/revocar")
  public ResponseEntity<Void> revocar(@PathVariable UUID id,@RequestBody Motivo datos,Authentication auth) {
    uso.revocar(direccion(auth),id,datos.motivo());
    return ResponseEntity.noContent().cacheControl(CacheControl.noStore()).build();
  }

  private static byte[] leer(MultipartFile archivo) throws IOException {
    try (var stream=archivo.getInputStream()) {
      return stream.readNBytes(PngDocumental.LIMITE_BYTES+1);
    }
  }
  private static String actor(Authentication auth) {
    try { return AccesoErp.actor(auth); }
    catch (SecurityException error) { throw new ResponseStatusException(HttpStatus.FORBIDDEN,"Se requiere acceso institucional."); }
  }
  private static String direccion(Authentication auth) {
    String actor=actor(auth);
    if (AccesoErp.coordinacion(auth))
      throw new ResponseStatusException(HttpStatus.FORBIDDEN,"La operación requiere el rol Dirección.");
    return actor;
  }
  private static <T> ResponseEntity<T> privado(T dato) {
    return ResponseEntity.ok().cacheControl(CacheControl.noStore()).body(dato);
  }
  @ExceptionHandler(ResponseStatusException.class)
  ResponseEntity<Map<String,String>> error(ResponseStatusException e) {
    return ResponseEntity.status(e.getStatusCode()).cacheControl(CacheControl.noStore())
      .body(Map.of("mensaje",e.getReason()));
  }
  @ExceptionHandler(IllegalArgumentException.class)
  ResponseEntity<Map<String,String>> datosInvalidos(IllegalArgumentException e) {
    return ResponseEntity.badRequest().cacheControl(CacheControl.noStore()).body(Map.of("mensaje",e.getMessage()));
  }
  @ExceptionHandler(DataIntegrityViolationException.class)
  ResponseEntity<Map<String,String>> conflicto() {
    return ResponseEntity.status(HttpStatus.CONFLICT).cacheControl(CacheControl.noStore())
      .body(Map.of("mensaje","El registro se superpone con otro del mismo ámbito o ya existe."));
  }
}
