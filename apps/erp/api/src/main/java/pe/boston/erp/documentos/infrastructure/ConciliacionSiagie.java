package pe.boston.erp.documentos.infrastructure;

import java.util.Arrays;
import java.util.List;
import java.util.UUID;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Component;
import org.springframework.transaction.annotation.Transactional;
import pe.boston.erp.documentos.domain.DiagnosticoPdf;
import pe.boston.erp.documentos.domain.DiagnosticoPdf.Datos;

@Component
public class ConciliacionSiagie {
  public record Hallazgo(String estado, UUID referencia) {}
  public record Resultado(Hallazgo estudiante, Hallazgo docente, Hallazgo seccion, Hallazgo matricula) {
    public boolean requiereRevision() {
      return List.of(estudiante, docente, seccion, matricula).stream()
          .anyMatch(h -> !h.estado().equals("COINCIDE"));
    }
  }

  private record Persona(UUID id, String nombre, boolean vigente) {}
  private record Matricula(UUID id, UUID seccion, String estado) {}
  private final JdbcTemplate db;

  public ConciliacionSiagie(JdbcTemplate db) { this.db = db; }

  @Transactional(readOnly = true)
  public Resultado consultar(Datos datos) {
    Hallazgo estudiante = estudiante(datos);
    Hallazgo seccion = seccion(datos);
    return new Resultado(estudiante, docente(datos), seccion, matricula(datos, estudiante, seccion));
  }

  private Hallazgo estudiante(Datos datos) {
    if (datos.estudiante()==null || datos.dni()==null && datos.codigoSiagie()==null) return estado("DATOS_INSUFICIENTES");
    List<Persona> personas;
    if (datos.dni()==null) {
      personas=db.query("""
          SELECT p.id,p.nombres||' '||p.apellidos,EXISTS (
            SELECT 1 FROM per_condiciones c WHERE c.persona_id=p.id AND c.tipo='ESTUDIANTE' AND c.periodo @> now())
          FROM doc_siagie_estudiantes h JOIN per_personas p ON p.id=h.persona_id
          WHERE h.codigo_siagie=? AND h.codigo_modular=?
          """,(r,n)->new Persona(r.getObject(1,UUID.class),r.getString(2),r.getBoolean(3)),
          datos.codigoSiagie(),datos.codigoModular());
    } else personas = db.query("""
        SELECT p.id,p.nombres||' '||p.apellidos,
            bool_or(d.periodo @> now()) AND EXISTS (
              SELECT 1 FROM per_condiciones c
              WHERE c.persona_id=p.id AND c.tipo='ESTUDIANTE' AND c.periodo @> now())
        FROM per_documentos d JOIN per_personas p ON p.id=d.persona_id
        WHERE d.tipo_codigo='DNI' AND d.pais_emisor='PE' AND d.numero_normalizado=?
        GROUP BY p.id
        """, (r,n) -> new Persona(r.getObject(1,UUID.class), r.getString(2), r.getBoolean(3)), datos.dni());
    if (personas.isEmpty()) return estado("FALTANTE");
    if (personas.size() != 1) return estado("CONFLICTO_DNI");
    Persona p = personas.getFirst();
    if (!palabras(p.nombre()).equals(palabras(datos.estudiante()))) return estado("CONFLICTO_NOMBRE");
    return new Hallazgo(p.vigente() ? "COINCIDE" : "IDENTIDAD_O_CONDICION_NO_VIGENTE", p.id());
  }

  private Hallazgo docente(Datos datos) {
    if (datos.tutor() == null) return estado("DATOS_INSUFICIENTES");
    var candidatos = db.query("""
        SELECT p.id,p.nombres||' '||p.apellidos FROM per_personas p
        WHERE EXISTS(SELECT 1 FROM per_condiciones c WHERE c.persona_id=p.id AND c.tipo='DOCENTE')
        """, (r,n) -> new Persona(r.getObject(1,UUID.class), r.getString(2), false))
        .stream().filter(p -> palabras(p.nombre()).equals(palabras(datos.tutor()))).toList();
    if (candidatos.isEmpty()) return estado("FALTANTE");
    if (candidatos.size() > 1) return estado("HOMONIMOS");
    return new Hallazgo("CANDIDATO_POR_NOMBRE", candidatos.getFirst().id());
  }

  private Hallazgo seccion(Datos d) {
    if (d.anio() == null || d.nivel() == null || d.grado() == null || d.seccion() == null)
      return estado("DATOS_INSUFICIENTES");
    var secciones = db.query("""
        SELECT id FROM ofe_secciones WHERE anio=? AND nivel=? AND grado=? AND upper(nombre)=upper(?)
        """, (r,n) -> r.getObject(1,UUID.class), d.anio(), d.nivel(), d.grado(), d.seccion());
    return switch (secciones.size()) {
      case 0 -> estado("FALTANTE");
      case 1 -> new Hallazgo("COINCIDE", secciones.getFirst());
      default -> estado("COINCIDENCIA_MULTIPLE");
    };
  }

  private Hallazgo matricula(Datos d, Hallazgo estudiante, Hallazgo seccion) {
    if (!"COINCIDE".equals(estudiante.estado()) || d.anio() == null) return estado("DATOS_INSUFICIENTES");
    var matriculas = db.query("""
        SELECT id,seccion_id,estado FROM mat_matriculas
        WHERE persona_id=? AND anio=? AND estado<>'BORRADOR'
        """, (r,n) -> new Matricula(r.getObject(1,UUID.class), r.getObject(2,UUID.class), r.getString(3)),
        estudiante.referencia(), d.anio());
    if (matriculas.isEmpty()) return estado("FALTANTE");
    if (matriculas.size() != 1) return estado("COINCIDENCIA_MULTIPLE");
    var m = matriculas.getFirst();
    if ("RETIRADA".equals(m.estado())) return new Hallazgo("MATRICULA_RETIRADA", m.id());
    return new Hallazgo(m.seccion().equals(seccion.referencia()) ? "COINCIDE" : "CONFLICTO_SECCION", m.id());
  }

  private static Hallazgo estado(String s) { return new Hallazgo(s, null); }
  private static List<String> palabras(String nombre) {
    return Arrays.stream(DiagnosticoPdf.normalizar(nombre).split("[^\\p{L}\\p{Nd}]+"))
        .filter(s -> !s.isBlank()).sorted().toList();
  }
}
