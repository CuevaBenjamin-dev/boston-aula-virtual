package pe.boston.erp.documentos.application;

import java.io.IOException;
import java.util.List;
import java.util.Optional;
import java.util.UUID;
import org.springframework.http.HttpStatus;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Service;
import org.springframework.web.server.ResponseStatusException;
import pe.boston.erp.documentos.infrastructure.AlmacenDocumentosPrivados;
import software.amazon.awssdk.core.exception.SdkException;

@Service
public class PlanLectorPropio {
  private static final String BUCKET = "bbs-plan-lector-privado";
  private static final int MAXIMO_PDF = 8 * 1024 * 1024;

  private final JdbcTemplate db;
  private final AlmacenDocumentosPrivados almacen;

  public PlanLectorPropio(JdbcTemplate db, AlmacenDocumentosPrivados almacen) {
    this.db = db;
    this.almacen = almacen;
  }

  public List<Plan> listar(UUID estudiante) {
    return asignacion(estudiante).stream().toList();
  }

  public byte[] leer(UUID estudiante) {
    Plan plan = asignacion(estudiante)
        .orElseThrow(() -> new ResponseStatusException(HttpStatus.NOT_FOUND));
    try {
      byte[] bytes = almacen.leer(BUCKET, "2027/" + clave(plan), MAXIMO_PDF);
      if (bytes.length > 0 && bytes.length <= MAXIMO_PDF) return bytes;
    } catch (IOException | SdkException error) {
      throw new ResponseStatusException(HttpStatus.SERVICE_UNAVAILABLE, "Plan Lector temporalmente no disponible", error);
    }
    throw new ResponseStatusException(HttpStatus.SERVICE_UNAVAILABLE, "Plan Lector temporalmente no disponible");
  }

  private Optional<Plan> asignacion(UUID estudiante) {
    return db.query("""
        SELECT s.nivel, s.grado
        FROM mat_matriculas m JOIN ofe_secciones s ON s.id = m.seccion_id
        WHERE m.persona_id = ? AND m.anio = 2026 AND m.estado IN ('VIGENTE', 'FINALIZADA')
        ORDER BY (m.estado = 'VIGENTE') DESC, m.confirmado_en DESC, m.id
        LIMIT 1
        """, (fila, numero) -> new Plan(fila.getString("nivel"), fila.getInt("grado")), estudiante)
        .stream().findFirst().filter(plan -> clave(plan) != null);
  }

  private static String clave(Plan plan) {
    if ("PRIMARIA".equals(plan.nivel()) && plan.grado() >= 1 && plan.grado() <= 6) {
      return plan.grado() <= 4 ? "primaria-" + plan.grado() + ".pdf" : "primaria-5-6.pdf";
    }
    if ("SECUNDARIA".equals(plan.nivel()) && plan.grado() >= 1 && plan.grado() <= 4) {
      return "secundaria-" + plan.grado() + ".pdf";
    }
    return null;
  }

  public record Plan(String nivel, int grado) {}
}
