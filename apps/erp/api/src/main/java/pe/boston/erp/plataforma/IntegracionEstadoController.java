package pe.boston.erp.plataforma;

import java.util.List;
import java.util.UUID;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.security.core.Authentication;
import org.springframework.web.bind.annotation.*;

@RestController
@RequestMapping("/api/erp/v1/integracion")
public class IntegracionEstadoController {
  public record Estado(UUID id,String sistema,String accion,String estado,String motivo,String actualizadoEn) {}
  private final JdbcTemplate db;
  private final PermisosModulos permisos;
  public IntegracionEstadoController(JdbcTemplate db,PermisosModulos permisos) { this.db=db; this.permisos=permisos; }

  private void exigirModulo(Authentication auth,String tipo) {
    String modulo=switch(tipo) {
      case "MATRICULA" -> "matriculas";
      case "ASIGNACION","CURSO" -> "asignaciones";
      case "PERSONA" -> "personas";
      case "SIAGIE_CUENTA" -> "documentos";
      default -> null;
    };
    if (!permisos.permite(AccesoErp.rol(auth),modulo))
      throw new org.springframework.security.access.AccessDeniedException("Módulo no autorizado");
  }

  @GetMapping("/estado") public List<Estado> estado(@RequestParam String tipo,@RequestParam UUID id,Authentication auth) {
    AccesoErp.actor(auth);
    if (!List.of("MATRICULA","ASIGNACION","PERSONA").contains(tipo))
      throw new IllegalArgumentException("Tipo de integración inválido");
    exigirModulo(auth,tipo);
    return db.query("""
      SELECT id,sistema,accion,estado,motivo,actualizado_en::text FROM erp_solicitudes_externas
      WHERE (entidad_tipo=? AND entidad_id=?)
        OR (?='MATRICULA' AND sistema='IDENTIDAD' AND entidad_tipo='SIAGIE_CUENTA' AND id IN (
          SELECT c.id FROM mat_matriculas m JOIN doc_siagie_cuentas c
            ON c.persona_id=m.persona_id AND c.tipo='ESTUDIANTE'
          WHERE m.id=? AND m.origen_siagie_2026
        ))
      ORDER BY creado_en DESC LIMIT 20
      """,(r,n)->new Estado(r.getObject(1,UUID.class),r.getString(2),r.getString(3),
        r.getString(4),r.getString(5),r.getString(6)),tipo,id,tipo,id);
  }
  @PostMapping("/{id}/reintentar") public void reintentar(@PathVariable UUID id,Authentication auth) {
    AccesoErp.actor(auth);
    String tipo=db.query("SELECT entidad_tipo FROM erp_solicitudes_externas WHERE id=?",
        (r,n)->r.getString(1),id).stream().findFirst().orElse("");
    exigirModulo(auth,tipo);
    int filas=db.update("""
      UPDATE erp_solicitudes_externas SET estado='ERROR',proximo_intento=NULL,
        motivo='Reintento solicitado por Coordinación o Dirección',actualizado_en=now()
      WHERE id=? AND estado='INTERVENCION'
      """,id);
    if(filas!=1) throw new IllegalArgumentException("Solicitud no requiere intervención");
  }
}
