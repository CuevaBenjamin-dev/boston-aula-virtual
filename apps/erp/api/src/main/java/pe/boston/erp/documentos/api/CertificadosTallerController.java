
package pe.boston.erp.documentos.api;

import java.io.IOException;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import org.springframework.http.CacheControl;
import org.springframework.http.ContentDisposition;
import org.springframework.http.HttpHeaders;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.security.core.Authentication;
import org.springframework.web.bind.annotation.*;
import org.springframework.web.multipart.MultipartFile;
import org.springframework.web.server.ResponseStatusException;
import pe.boston.erp.documentos.application.CertificadosTaller;
import pe.boston.erp.documentos.application.CertificadosTaller.*;
import pe.boston.erp.documentos.domain.CertificadoTallerPdf;
import pe.boston.erp.documentos.domain.PngDocumental;
import pe.boston.erp.plataforma.AccesoErp;

@RestController
@RequestMapping("/api/erp/v1/documentos/certificados-talleres")
public class CertificadosTallerController {
  record Nuevo(int anio,UUID matricula,UUID taller) {}
  record Inscripcion(UUID matricula,UUID taller) {}
  record Lote(int anio,List<Inscripcion> inscripciones) {}
  record CorregirImportacion(int anio,int fila,UUID matricula,List<String> talleres) {}
  record Resultado(UUID id,String error) {}
  record Creado(Certificado certificado,String error,boolean duplicado) {}
  record Entrega(UUID id,UUID edicion) {}
  record Emision(int revision) {}
  record Publicacion(UUID edicion) {}
  record Correccion(int revision,String motivo) {}

  private final CertificadosTaller servicio;
  public CertificadosTallerController(CertificadosTaller servicio) { this.servicio=servicio; }

  @GetMapping("/periodos")
  public ResponseEntity<List<Integer>> periodos(Authentication auth) {
    actor(auth);
    return privado(servicio.periodos());
  }

  @GetMapping("/talleres")
  public ResponseEntity<List<Taller>> talleres(@RequestParam int anio,Authentication auth) {
    actor(auth);
    return privado(servicio.talleres(anio));
  }

  @GetMapping("/matriculas")
  public ResponseEntity<List<Matricula>> matriculas(@RequestParam int anio,@RequestParam String buscar,
      @RequestParam(required=false) String nivel,Authentication auth) {
    actor(auth);
    return privado(servicio.buscar(anio,buscar,nivel));
  }

  @GetMapping("/matriculas/aula")
  public ResponseEntity<List<Matricula>> matriculasAula(@RequestParam int anio,@RequestParam String nivel,
      @RequestParam int grado,@RequestParam(required=false) String seccion,@RequestParam(required=false) String buscar,
      Authentication auth) {
    actor(auth);
    return privado(servicio.matriculasAula(anio,nivel,grado,seccion,buscar));
  }

  @GetMapping("/resumen")
  public ResponseEntity<Resumen> resumen(@RequestParam int anio,Authentication auth) {
    actor(auth);
    return privado(servicio.resumen(anio));
  }

  @GetMapping("/secciones")
  public ResponseEntity<List<Seccion>> secciones(@RequestParam int anio,Authentication auth) {
    actor(auth);
    return privado(servicio.secciones(anio));
  }

  @GetMapping("/talleres-consulta")
  public ResponseEntity<List<OpcionTaller>> talleresConsulta(@RequestParam int anio,Authentication auth) {
    actor(auth);
    return privado(servicio.talleresConsulta(anio));
  }

  @PostMapping(value="/importar",consumes=MediaType.MULTIPART_FORM_DATA_VALUE)
  public ResponseEntity<List<RevisionFila>> importar(@RequestParam int anio,@RequestPart MultipartFile archivo,Authentication auth)
      throws IOException {
    actor(auth);
    if (archivo.getSize()==0 || archivo.getSize()>4L*1024*1024 ||
        archivo.getOriginalFilename()==null || !archivo.getOriginalFilename().toLowerCase(java.util.Locale.ROOT).endsWith(".xlsx"))
      throw new IllegalArgumentException("Selecciona un XLSX de hasta 4 MiB.");
    try (var datos=archivo.getInputStream()) { return privado(servicio.revisar(anio,datos)); }
  }

  @PostMapping("/importar/corregir")
  public ResponseEntity<List<RevisionFila>> corregirImportacion(@RequestBody CorregirImportacion datos,Authentication auth) {
    actor(auth);
    return privado(servicio.corregirImportacion(datos.anio(),datos.fila(),datos.matricula(),datos.talleres()));
  }

  @GetMapping("/plantilla")
  public ResponseEntity<Map<String,Boolean>> estadoPlantilla(@RequestParam int anio,Authentication auth) {
    actor(auth);
    return privado(Map.of("disponible",servicio.plantillaDisponible(anio)));
  }

  @PostMapping(value="/plantilla",consumes=MediaType.MULTIPART_FORM_DATA_VALUE)
  public ResponseEntity<Void> plantilla(@RequestPart MultipartFile modelo,@RequestPart MultipartFile firma,Authentication auth)
      throws IOException {
    String responsable=actor(auth);
    servicio.configurar(leer(modelo,CertificadoTallerPdf.MAX_PDF),leer(firma,PngDocumental.LIMITE_BYTES),responsable);
    return ResponseEntity.noContent().cacheControl(CacheControl.noStore()).build();
  }

  @GetMapping
  public ResponseEntity<Pagina> listar(@RequestParam int anio,@RequestParam(required=false) UUID taller,
      @RequestParam(required=false) String nivel,@RequestParam(required=false) Integer grado,
      @RequestParam(required=false) String seccion,@RequestParam(defaultValue="1") int pagina,Authentication auth) {
    actor(auth);
    return privado(servicio.certificados(anio,new Filtros(taller,nivel,grado,seccion),pagina));
  }

  @PostMapping
  public ResponseEntity<Certificado> crear(@RequestBody Nuevo entrada,Authentication auth) {
    return privado(servicio.crearListo(entrada.anio(),entrada.matricula(),entrada.taller(),actor(auth)));
  }

  @PostMapping("/crear-lote")
  public ResponseEntity<List<Creado>> crearLote(@RequestBody Lote lote,Authentication auth) {
    String actor=actor(auth);
    validarLote(lote.inscripciones());
    var resultados=new ArrayList<Creado>();
    for (var registro:lote.inscripciones()) {
      try {
        if (registro==null) throw new IllegalArgumentException("La inscripción está vacía.");
        resultados.add(new Creado(servicio.crearListo(lote.anio(),registro.matricula(),registro.taller(),actor),null,false));
      } catch (CertificadoDuplicado error) { resultados.add(new Creado(null,error.getReason(),true)); }
      catch (ResponseStatusException error) { resultados.add(new Creado(null,error.getReason(),false)); }
      catch (IllegalArgumentException error) { resultados.add(new Creado(null,error.getMessage(),false)); }
    }
    return privado(resultados);
  }

  @PostMapping({"/publicar-lote","/entregar-lote"})
  public ResponseEntity<List<Resultado>> publicarLote(@RequestBody List<Entrega> lote,Authentication auth) {
    String actor=actor(auth);
    validarLote(lote);
    var resultados=new ArrayList<Resultado>();
    for (var entrega:lote) {
      if (entrega==null || entrega.id()==null || entrega.edicion()==null) {
        resultados.add(new Resultado(null,"El certificado no está disponible."));
        continue;
      }
      try {
        servicio.publicar(entrega.id(),entrega.edicion(),actor);
        resultados.add(new Resultado(entrega.id(),null));
      } catch (ResponseStatusException error) { resultados.add(new Resultado(entrega.id(),error.getReason())); }
    }
    return privado(resultados);
  }

  private static void validarLote(List<?> lote) {
    if (lote==null || lote.isEmpty() || lote.size()>100)
      throw new IllegalArgumentException("Envía de 1 a 100 certificados.");
  }

  @PostMapping("/borradores")
  public ResponseEntity<List<Resultado>> borradores(@RequestBody Lote lote,Authentication auth) {
    String actor=actor(auth);
    if (lote.inscripciones()==null || lote.inscripciones().isEmpty() || lote.inscripciones().size()>100)
      throw new IllegalArgumentException("Envía de 1 a 100 inscripciones.");
    var resultados=new ArrayList<Resultado>();
    for (var registro:lote.inscripciones()) {
      if (registro==null) {
        resultados.add(new Resultado(null,"La inscripción está vacía."));
        continue;
      }
      try { resultados.add(new Resultado(servicio.crear(lote.anio(),registro.matricula(),registro.taller(),actor),null)); }
      catch (ResponseStatusException error) { resultados.add(new Resultado(null,error.getReason())); }
      catch (IllegalArgumentException error) { resultados.add(new Resultado(null,error.getMessage())); }
    }
    return privado(resultados);
  }

  @DeleteMapping("/{id}")
  public ResponseEntity<Void> eliminar(@PathVariable UUID id,Authentication auth) {
    servicio.eliminar(id,actor(auth));
    return ResponseEntity.noContent().cacheControl(CacheControl.noStore()).build();
  }

  @PostMapping("/{id}/emitir")
  public ResponseEntity<Map<String,UUID>> emitir(@PathVariable UUID id,@RequestBody Emision entrada,Authentication auth) {
    return privado(Map.of("edicion",servicio.emitir(id,entrada.revision(),actor(auth))));
  }

  @PostMapping("/{id}/publicar")
  public ResponseEntity<Void> publicar(@PathVariable UUID id,@RequestBody Publicacion entrada,Authentication auth) {
    servicio.publicar(id,entrada.edicion(),actor(auth));
    return ResponseEntity.noContent().cacheControl(CacheControl.noStore()).build();
  }

  @PostMapping("/{id}/corregir")
  public ResponseEntity<Void> corregir(@PathVariable UUID id,@RequestBody Correccion entrada,Authentication auth) {
    servicio.corregir(id,entrada.revision(),entrada.motivo(),actor(auth));
    return ResponseEntity.noContent().cacheControl(CacheControl.noStore()).build();
  }

  @GetMapping("/{id}/ediciones")
  public ResponseEntity<List<Edicion>> historial(@PathVariable UUID id,Authentication auth) {
    actor(auth);
    return privado(servicio.historial(id));
  }

  @GetMapping("/{id}/ediciones/{edicion}/pdf")
  public ResponseEntity<byte[]> pdf(@PathVariable UUID id,@PathVariable UUID edicion,Authentication auth) {
    actor(auth);
    return ResponseEntity.ok().cacheControl(CacheControl.noStore()).contentType(MediaType.APPLICATION_PDF)
        .header(HttpHeaders.CONTENT_DISPOSITION,ContentDisposition.inline().filename("certificado-taller.pdf").build().toString())
        .header("X-Content-Type-Options","nosniff").body(servicio.pdfErp(id,edicion));
  }

  @ExceptionHandler(IllegalArgumentException.class)
  ResponseEntity<Map<String,String>> invalido(IllegalArgumentException error) {
    return ResponseEntity.badRequest().cacheControl(CacheControl.noStore()).body(Map.of("mensaje",error.getMessage()));
  }

  @ExceptionHandler(ResponseStatusException.class)
  ResponseEntity<Map<String,String>> error(ResponseStatusException error) {
    return ResponseEntity.status(error.getStatusCode()).cacheControl(CacheControl.noStore()).body(Map.of("mensaje",error.getReason()));
  }

  private static byte[] leer(MultipartFile archivo,int maximo) throws IOException {
    if (archivo.isEmpty() || archivo.getSize()>maximo) throw new IllegalArgumentException("Archivo vacío o superior al límite.");
    try (var datos=archivo.getInputStream()) { return datos.readNBytes(maximo+1); }
  }

  private static String actor(Authentication auth) {
    try { return AccesoErp.actor(auth); }
    catch (SecurityException error) { throw new ResponseStatusException(HttpStatus.FORBIDDEN,"Se requiere acceso institucional."); }
  }
  private static <T> ResponseEntity<T> privado(T dato) {
    return ResponseEntity.ok().cacheControl(CacheControl.noStore()).body(dato);
  }
}
