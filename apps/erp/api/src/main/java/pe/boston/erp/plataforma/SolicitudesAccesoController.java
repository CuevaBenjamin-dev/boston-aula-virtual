package pe.boston.erp.plataforma;

import com.fasterxml.jackson.databind.JsonNode;
import java.text.Normalizer;
import java.time.Instant;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import org.springframework.http.CacheControl;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.web.bind.annotation.*;
import org.springframework.security.core.Authentication;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.transaction.annotation.Transactional;
import pe.boston.erp.personas.PersonasParaMatriculas;
import pe.boston.erp.personas.PersonasParaMatriculas.Autorizacion;
import pe.boston.erp.personas.PersonasParaMatriculas.NuevoApoderado;
import org.springframework.web.server.ResponseStatusException;

@RestController
@RequestMapping("/api/erp/v1/administracion/solicitudes-acceso")
class SolicitudesAccesoController {
  record Decision(int anio,Boolean aprobar,Set<String> actualizaciones) {}
  record Matricula(UUID id,int anio,String estado) {}
  record Persona(UUID id,String nombre) {}
  record Estudiante(String dni,String estado,String declarado,Persona ficha,String coincidencia,List<Matricula> matriculas,
      int libretas2026,String cuenta,boolean elegible,boolean previamenteActivada) {}
  record Vinculo(String estudiante,boolean verificado,String nombres,String apellidos,String telefono,
      String parentesco,String autorizador,String medio,String referencia) {}
  private final PersonasParaMatriculas personas;
  private final IntegracionInstitucional identidad;
  private final JdbcTemplate db;

  SolicitudesAccesoController(IntegracionInstitucional identidad,JdbcTemplate db,PersonasParaMatriculas personas) {
    this.identidad=identidad; this.db=db; this.personas=personas;
  }

  @GetMapping
  ResponseEntity<?> listar(@RequestParam(defaultValue="0") int pagina) {
    return privadaJson(identidad.registroFamiliar("?pagina="+Math.clamp(pagina,0,10000),null));
  }

  @GetMapping("/resueltas")
  ResponseEntity<?> resueltas(@RequestParam(defaultValue="0") int pagina) {
    return privadaJson(identidad.registroFamiliar("/resueltas?pagina="+Math.clamp(pagina,0,10000),null));
  }

  @GetMapping("/{id}/apoderado")
  ResponseEntity<?> apoderado(@PathVariable UUID id,Authentication actor) {
    var dni=dniApoderado(id);
    return privada(java.util.Collections.singletonMap("ficha",
        personas.buscarPorDocumento("DNI","PE",dni,actor)));
  }

  @PostMapping("/{id}/apoderamiento")
  @Transactional
  ResponseEntity<?> vincular(@PathVariable UUID id,@RequestBody Vinculo vinculo,Authentication actor) {
    if (!vinculo.verificado()) throw new ResponseStatusException(HttpStatus.BAD_REQUEST,"Confirma la verificación institucional");
    var estudiante=contrastar(id).stream().filter(e -> e.dni().equals(vinculo.estudiante()) && e.ficha()!=null
        && List.of("HABILITADA","PERSONALIZADA").contains(e.estado())).findFirst()
        .orElseThrow(() -> new ResponseStatusException(HttpStatus.CONFLICT,"Se requiere un estudiante aprobado con ficha única"));
    UUID titular=estudiante.ficha().id();
    String dni=dniApoderado(id);
    UUID adulto=personas.buscarPorDocumento("DNI","PE",dni,actor);
    if (titular.equals(adulto)) throw new ResponseStatusException(HttpStatus.BAD_REQUEST,"El apoderado debe ser otra persona");
    String parentesco=vinculo.parentesco()==null || vinculo.parentesco().isBlank()?null:vinculo.parentesco().strip();
    var autorizacion=parentesco!=null?null:new Autorizacion(vinculo.autorizador(),vinculo.medio(),Instant.now(),vinculo.referencia());
    if (adulto==null) {
      adulto=personas.registrarApoderado(titular,new NuevoApoderado(vinculo.nombres(),vinculo.apellidos(),vinculo.telefono(),
          null,"DNI","PE",dni,parentesco==null,parentesco,autorizacion),actor);
    } else {
      personas.vincularApoderadoDeclarado(titular,adulto,parentesco,autorizacion,actor);
    }
    return privada(Map.of("ficha",adulto));
  }

  private String dniApoderado(UUID id) {
    String dni=identidad.registroFamiliar("/"+id+"/apoderado",null).path("apoderado_dni").asText();
    if (!dni.matches("[0-9]{8}")) throw new ResponseStatusException(HttpStatus.CONFLICT,"La solicitud no tiene DNI del apoderado");
    return dni;
  }

  @ExceptionHandler(IllegalArgumentException.class)
  ResponseEntity<?> entradaInvalida(IllegalArgumentException error) {
    return ResponseEntity.badRequest().cacheControl(CacheControl.noStore()).body(Map.of("mensaje",error.getMessage()));
  }

  @ExceptionHandler(DataIntegrityViolationException.class)
  ResponseEntity<?> conflictoDeVigencia() {
    return ResponseEntity.status(HttpStatus.CONFLICT).cacheControl(CacheControl.noStore())
        .body(Map.of("mensaje","El vínculo o el documento coincide con otro registro. Revisa Personas."));
  }

  @GetMapping("/conteo")
  ResponseEntity<?> conteo() { return privadaJson(identidad.registroFamiliar("/conteo",null)); }

  @GetMapping("/{id}")
  ResponseEntity<?> detalle(@PathVariable UUID id) { return privada(contrastar(id)); }

  @PutMapping("/{id}")
  ResponseEntity<?> decidir(@PathVariable UUID id,@RequestBody Decision decision,Authentication actor) {
    if (decision.aprobar()==null || decision.anio()!=2026 && decision.anio()!=2027)
      throw new ResponseStatusException(HttpStatus.BAD_REQUEST);
    Map<String,UUID> elegibles=new LinkedHashMap<>();
    if (decision.aprobar()) {
      for (Estudiante e:contrastar(id)) if (e.elegible() && (decision.anio()==2026 || e.dni().matches("[0-9]{8}")))
        elegibles.put(e.dni(),e.ficha().id());
      if (elegibles.isEmpty()) throw new ResponseStatusException(HttpStatus.CONFLICT,
          "La solicitud no contiene estudiantes con acceso documental elegible");
    }
    var datos=new LinkedHashMap<String,Object>(Map.of("anio",decision.anio(),"aprobar",decision.aprobar(),"elegibles",elegibles));
    if (decision.aprobar() && decision.actualizaciones()!=null) {
      if (!elegibles.keySet().containsAll(decision.actualizaciones()))
        throw new ResponseStatusException(HttpStatus.CONFLICT,"La confirmación incluye un estudiante no elegible");
      datos.put("actualizaciones",decision.actualizaciones());
    }
    if (actor!=null) datos.put("operador",actor.getName());
    return privadaJson(identidad.registroFamiliar("/"+id,datos));
  }

  private List<Estudiante> contrastar(UUID id) {
    List<Estudiante> estudiantes=new ArrayList<>();
    for (JsonNode dato:identidad.registroFamiliar("/"+id,null)) {
      estudiantes.add(contrastar(dato));
    }
    return estudiantes;
  }

  private Estudiante contrastar(JsonNode dato) {
    String dni=dato.path("dni").asText(), nombre=dato.path("nombre").asText(), cuenta=dato.path("cuenta").asText();
    var fichas=db.query("""
        SELECT p.id,p.nombres||' '||p.apellidos FROM per_personas p
        WHERE EXISTS (SELECT 1 FROM per_documentos d WHERE d.persona_id=p.id
          AND d.tipo_codigo='DNI' AND d.pais_emisor='PE' AND d.numero_normalizado=? AND d.periodo @> now())
        OR EXISTS (SELECT 1 FROM doc_siagie_estudiantes h JOIN doc_siagie_cuentas c ON c.persona_id=h.persona_id
          WHERE h.persona_id=p.id AND h.codigo_siagie=? AND c.tipo='ESTUDIANTE' AND c.usuario=h.codigo_siagie)
        """,(r,n)->new Persona(r.getObject(1,UUID.class),r.getString(2)),dni,dni);
    if (fichas.size()!=1) return new Estudiante(dni,dato.path("estado").asText(),nombre,null,fichas.isEmpty()?"SIN_FICHA":"DNI_AMBIGUO",
        List.of(),0,cuenta,false,false);
    Persona ficha=fichas.getFirst();
    List<Matricula> matriculas=db.query("""
        SELECT id,anio,estado FROM mat_matriculas WHERE persona_id=? AND anio IN (2026,2027) ORDER BY anio,id
        """,(r,n)->new Matricula(r.getObject(1,UUID.class),r.getInt(2),r.getString(3)),ficha.id());
    int libretas=db.queryForObject("""
        SELECT count(*) FROM doc_siagie_publicacion_vigente v JOIN doc_siagie_ediciones e ON e.id=v.id
        JOIN doc_archivos_siagie a USING(lote_id,posicion)
        WHERE v.estudiante_id=? AND a.diagnostico->'pdf'->'datos'->>'anio'='2026'
        """,Integer.class,ficha.id());
    String coincidencia=coincidenciaNombre(nombre,ficha.nombre());
    boolean historica=matriculas.stream().anyMatch(m -> m.anio()==2026 && List.of("VIGENTE","FINALIZADA").contains(m.estado()));
    if (!"SIN_CUENTA".equals(cuenta) && !ficha.id().toString().equals(dato.path("persona").asText()))
      cuenta="CONFLICTO";
    boolean elegible=historica
        && !List.of("BLOQUEADA","CONFLICTO").contains(cuenta) && (dni.matches("[0-9]{8}") || !"SIN_CUENTA".equals(cuenta));
    return new Estudiante(dni,dato.path("estado").asText(),nombre,ficha,coincidencia,matriculas,libretas,cuenta,elegible,dato.path("previamente_activada").asBoolean());
  }

  static String coincidenciaNombre(String declarado,String registrado) {
    String parcial=normalizar(declarado), completo=normalizar(registrado);
    if (!parcial.isEmpty() && parcial.equals(completo)) return "COINCIDE";
    var palabras=new ArrayList<>(List.of(completo.split(" ")));
    String[] declaradas=parcial.split(" ");
    if (declaradas.length>=2 && declaradas.length<palabras.size()
        && Arrays.stream(declaradas).allMatch(palabras::remove)) return "NOMBRE_ABREVIADO";
    return "NOMBRE_DISTINTO";
  }

  static String normalizar(String nombre) {
    return String.join(" ",Arrays.stream(Normalizer.normalize(nombre,Normalizer.Form.NFD)
        .replaceAll("\\p{M}","").toLowerCase(Locale.ROOT).replaceAll("[^\\p{L}]+"," ").trim().split(" +"))
        .sorted().toList());
  }

  private static ResponseEntity<?> privada(Object datos) {
    return ResponseEntity.ok().cacheControl(CacheControl.noStore()).body(datos);
  }

  private static ResponseEntity<String> privadaJson(JsonNode datos) {
    return ResponseEntity.ok().cacheControl(CacheControl.noStore()).contentType(MediaType.APPLICATION_JSON)
        .body(datos.toString());
  }
}
