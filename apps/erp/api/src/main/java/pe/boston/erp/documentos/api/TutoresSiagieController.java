package pe.boston.erp.documentos.api;

import java.util.List;
import java.util.UUID;
import org.springframework.http.CacheControl;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.security.core.Authentication;
import org.springframework.web.bind.annotation.*;
import org.springframework.web.server.ResponseStatusException;
import pe.boston.erp.plataforma.AccesoErp;
import pe.boston.erp.plataforma.BusquedaTexto;

@RestController
@RequestMapping("/api/erp/v1/documentos/siagie/tutores-provisionales")
public class TutoresSiagieController {
  public record Tutor(UUID id, String nombres, String apellidos) {}
  public record Tutoria(int anio, String nivel, int grado, String seccion) {}
  public record Ficha(Tutor tutor, List<Tutoria> tutorias, String cuenta) {}
  private final JdbcTemplate db;

  public TutoresSiagieController(JdbcTemplate db) { this.db=db; }

  @GetMapping
  public ResponseEntity<List<Tutor>> buscar(@RequestParam String buscar, Authentication auth) {
    autorizar(auth);
    String termino=buscar.strip();
    if (termino.length()>120) throw new ResponseStatusException(HttpStatus.BAD_REQUEST,"Búsqueda demasiado larga");
    if (termino.length()<2) return privado(List.of());
    String coincidencia="position("+BusquedaTexto.sql("?")+" in "+BusquedaTexto.sql("nombres||' '||apellidos")+")>0";
    String inversa="position("+BusquedaTexto.sql("?")+" in "+BusquedaTexto.sql("apellidos||' '||nombres")+")>0";
    return privado(db.query("""
      SELECT id,nombres,apellidos FROM doc_siagie_tutores
      WHERE persona_id IS NULL AND (%s OR %s) ORDER BY apellidos,nombres,id LIMIT 15
      """.formatted(coincidencia,inversa),
      (r,n)->new Tutor(r.getObject(1,UUID.class),r.getString(2),r.getString(3)),termino,termino));
  }

  @GetMapping("/{id}")
  public ResponseEntity<Ficha> ficha(@PathVariable UUID id, Authentication auth) {
    autorizar(auth);
    var fichas=db.query("""
      SELECT t.id,t.nombres,t.apellidos,e.estado FROM doc_siagie_tutores t
      LEFT JOIN doc_siagie_cuentas c ON c.persona_id=t.id AND c.tipo='DOCENTE'
      LEFT JOIN erp_solicitudes_externas e ON e.id=c.id
      WHERE t.persona_id IS NULL AND t.id=?
      """,(r,n)->new Ficha(new Tutor(r.getObject(1,UUID.class),r.getString(2),r.getString(3)),
      List.of(),r.getString(4)),id);
    if (fichas.isEmpty()) throw new ResponseStatusException(HttpStatus.NOT_FOUND,"Tutor provisional no encontrado");
    var tutorias=db.query("""
      SELECT s.anio,s.nivel,s.grado,s.nombre FROM doc_siagie_tutorias a JOIN ofe_secciones s ON s.id=a.seccion_id
      WHERE a.tutor_id=? ORDER BY s.anio DESC,s.nivel,s.grado,s.nombre
      """,(r,n)->new Tutoria(r.getInt(1),r.getString(2),r.getInt(3),r.getString(4)),id);
    var ficha=fichas.getFirst();
    return privado(new Ficha(ficha.tutor(),tutorias,ficha.cuenta()));
  }

  private static void autorizar(Authentication auth) {
    try { AccesoErp.actor(auth); }
    catch (SecurityException e) { throw new ResponseStatusException(HttpStatus.FORBIDDEN); }
  }

  private static <T> ResponseEntity<T> privado(T dato) {
    return ResponseEntity.ok().cacheControl(CacheControl.noStore()).body(dato);
  }
}
