package pe.boston.erp.documentos.api;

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
import pe.boston.erp.documentos.application.LotesSiagie;
import pe.boston.erp.documentos.application.ProcesamientoLibretas;
import pe.boston.erp.documentos.application.ProcesamientoLibretas.*;
import pe.boston.erp.plataforma.AccesoErp;

@RestController
@RequestMapping("/api/erp/v1/documentos/siagie/lotes/{lote}/libretas")
public class PublicacionSiagieController {
  private final LotesSiagie lotes;
  private final ProcesamientoLibretas libretas;
  public PublicacionSiagieController(LotesSiagie lotes,ProcesamientoLibretas libretas) {
    this.lotes=lotes; this.libretas=libretas;
  }

  @GetMapping
  ResponseEntity<List<Avance>> consultar(@PathVariable UUID lote,Authentication auth) {
    return privado(libretas.avances(propietario(lote,auth),lote));
  }

  @GetMapping("/grupos")
  ResponseEntity<List<Grupo>> grupos(@PathVariable UUID lote,Authentication auth) {
    return privado(libretas.grupos(propietario(lote,auth),lote));
  }

  @GetMapping("/tutorias-pendientes")
  ResponseEntity<List<?>> tutoriasPendientes(@PathVariable UUID lote,Authentication auth) {
    return privado(libretas.tutoriasPendientes(propietario(lote,auth),lote));
  }

  @PostMapping("/reanudar")
  ResponseEntity<Void> reanudar(@PathVariable UUID lote,Authentication auth) {
    libretas.reanudar(propietario(lote,auth),lote);
    return aceptado();
  }

  @GetMapping("/{posicion}/tutor")
  ResponseEntity<Object> candidato(@PathVariable UUID lote,@PathVariable int posicion,Authentication auth) {
    Object candidato=libretas.candidato(propietario(lote,auth),lote,posicion);
    return candidato==null?ResponseEntity.noContent().cacheControl(CacheControl.noStore()).build():privado(candidato);
  }

  @PostMapping("/{posicion}/tutor")
  ResponseEntity<Void> confirmarTutor(@PathVariable UUID lote,@PathVariable int posicion,
      @RequestBody ConfirmarTutor datos,Authentication auth) {
    String responsable=actor(auth);
    libretas.confirmarTutor(propietario(lote,auth),responsable,lote,posicion,datos);
    return aceptado();
  }

  @PostMapping("/{posicion}/correccion")
  ResponseEntity<Void> corregir(@PathVariable UUID lote,@PathVariable int posicion,
      @RequestBody Correccion datos,Authentication auth) {
    libretas.corregir(propietario(lote,auth),actor(auth),lote,posicion,datos);
    return aceptado();
  }

  @PostMapping("/{posicion}/reparar-geometria/{edicion}")
  ResponseEntity<Map<String,UUID>> repararGeometria(@PathVariable UUID lote,@PathVariable int posicion,
      @PathVariable UUID edicion,Authentication auth) {
    return privado(Map.of("id",libretas.repararGeometria(propietario(lote,auth),actor(auth),lote,posicion,edicion)));
  }

  @GetMapping("/{posicion}/ediciones")
  ResponseEntity<List<Edicion>> ediciones(@PathVariable UUID lote,@PathVariable int posicion,Authentication auth) {
    return privado(libretas.ediciones(propietario(lote,auth),lote,posicion));
  }

  @GetMapping("/ediciones/{edicion}/pdf")
  ResponseEntity<byte[]> copia(@PathVariable UUID lote,@PathVariable UUID edicion,Authentication auth) {
    return archivo(MediaType.APPLICATION_PDF,libretas.copia(propietario(lote,auth),edicion));
  }

  @GetMapping("/{posicion}/paginas/{numero}")
  ResponseEntity<byte[]> pagina(@PathVariable UUID lote,@PathVariable int posicion,@PathVariable int numero,Authentication auth) {
    return archivo(MediaType.IMAGE_PNG,libretas.pagina(propietario(lote,auth),lote,posicion,numero));
  }

  @PostMapping("/{posicion}/publicar/{edicion}")
  ResponseEntity<Void> publicar(@PathVariable UUID lote,@PathVariable int posicion,@PathVariable UUID edicion,Authentication auth) {
    libretas.confirmarPublicacion(propietario(lote,auth),actor(auth),lote,posicion,edicion);
    return aceptado();
  }

  private String propietario(UUID lote,Authentication auth) {
    return lotes.responsable(actor(auth),lote,!AccesoErp.coordinacion(auth));
  }
  private static String actor(Authentication auth) {
    try { return AccesoErp.actor(auth); }
    catch (SecurityException e) { throw new ResponseStatusException(HttpStatus.FORBIDDEN); }
  }
  private static <T> ResponseEntity<T> privado(T datos) {
    return ResponseEntity.ok().cacheControl(CacheControl.noStore()).body(datos);
  }
  private static ResponseEntity<Void> aceptado() {
    return ResponseEntity.noContent().cacheControl(CacheControl.noStore()).build();
  }
  private static ResponseEntity<byte[]> archivo(MediaType tipo,byte[] datos) {
    return ResponseEntity.ok().cacheControl(CacheControl.noStore()).contentType(tipo)
        .header("X-Content-Type-Options","nosniff").header("Cross-Origin-Resource-Policy","same-origin")
        .header("Content-Security-Policy","sandbox").body(datos);
  }
  @ExceptionHandler(ResponseStatusException.class)
  ResponseEntity<Map<String,String>> error(ResponseStatusException e) {
    return ResponseEntity.status(e.getStatusCode()).cacheControl(CacheControl.noStore())
        .body(Map.of("mensaje",e.getReason()==null?"No tienes acceso a la operación":e.getReason()));
  }
}
