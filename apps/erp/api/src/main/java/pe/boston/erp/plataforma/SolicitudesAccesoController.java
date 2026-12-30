package pe.boston.erp.plataforma;

import com.fasterxml.jackson.databind.JsonNode;
import java.text.Normalizer;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.UUID;
import org.springframework.http.CacheControl;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.web.bind.annotation.*;
import org.springframework.web.server.ResponseStatusException;

@RestController
@RequestMapping("/api/erp/v1/administracion/solicitudes-acceso")
class SolicitudesAccesoController {
  record Decision(int anio,Boolean aprobar) {}
  record Matricula(UUID id,int anio,String estado) {}
  record Persona(UUID id,String nombre) {}
  record Estudiante(String dni,String declarado,Persona ficha,String coincidencia,List<Matricula> matriculas,
      int libretas2026,String cuenta,boolean elegible) {}
  private final IntegracionInstitucional identidad;
  private final JdbcTemplate db;

  SolicitudesAccesoController(IntegracionInstitucional identidad,JdbcTemplate db) {
    this.identidad=identidad; this.db=db;
  }

  @GetMapping
  ResponseEntity<?> listar(@RequestParam(defaultValue="0") int pagina) {
    return privadaJson(identidad.registroFamiliar("?pagina="+Math.clamp(pagina,0,10000),null));
  }

  @GetMapping("/conteo")
  ResponseEntity<?> conteo() { return privadaJson(identidad.registroFamiliar("/conteo",null)); }

  @GetMapping("/{id}")
  ResponseEntity<?> detalle(@PathVariable UUID id) { return privada(contrastar(id)); }

  @PutMapping("/{id}")
  ResponseEntity<?> decidir(@PathVariable UUID id,@RequestBody Decision decision) {
    if (decision.aprobar()==null || decision.anio()!=2026 && decision.anio()!=2027)
      throw new ResponseStatusException(HttpStatus.BAD_REQUEST);
    Map<String,UUID> elegibles=new LinkedHashMap<>();
    if (decision.aprobar()) {
      for (Estudiante e:contrastar(id)) if (e.elegible() && (decision.anio()==2026 || e.dni().matches("[0-9]{8}")))
        elegibles.put(e.dni(),e.ficha().id());
      if (elegibles.isEmpty()) throw new ResponseStatusException(HttpStatus.CONFLICT,
          "La solicitud no contiene estudiantes con acceso documental elegible");
    }
    return privadaJson(identidad.registroFamiliar("/"+id,
        Map.of("anio",decision.anio(),"aprobar",decision.aprobar(),"elegibles",elegibles)));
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
    if (fichas.size()!=1) return new Estudiante(dni,nombre,null,fichas.isEmpty()?"SIN_FICHA":"DNI_AMBIGUO",
        List.of(),0,cuenta,false);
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
    boolean elegible=!"NOMBRE_DISTINTO".equals(coincidencia) && historica
        && !List.of("BLOQUEADA","CONFLICTO").contains(cuenta) && (dni.matches("[0-9]{8}") || !"SIN_CUENTA".equals(cuenta));
    return new Estudiante(dni,nombre,ficha,coincidencia,matriculas,libretas,cuenta,elegible);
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
