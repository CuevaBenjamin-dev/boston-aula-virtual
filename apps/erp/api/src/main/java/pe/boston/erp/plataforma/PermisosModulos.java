package pe.boston.erp.plataforma;

import java.util.List;
import java.util.Set;
import java.util.UUID;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

@Service
public class PermisosModulos {
  static final List<String> ROLES=List.of("ADMINISTRADOR","DIRECCION","COORDINACION","RECURSOS_HUMANOS");
  static final List<String> MODULOS=List.of("inicio","personas","oferta","matriculas",
      "asignaciones","asistencia","documentos","atencion","solicitudes");
  private final JdbcTemplate db;

  PermisosModulos(JdbcTemplate db) { this.db=db; }

  List<String> modulos(String rol) {
    if (rol==null || !ROLES.contains(rol)) return List.of();
    return db.queryForList("SELECT modulo FROM erp_rol_modulo WHERE rol=? ORDER BY modulo",String.class,rol);
  }

  boolean permite(String rol,String modulo) {
    return modulo!=null && modulos(rol).contains(modulo);
  }

  @Transactional
  public void guardar(String rol, Set<String> modulos,String actor) {
    if (!ROLES.contains(rol) || modulos==null || !MODULOS.containsAll(modulos))
      throw new IllegalArgumentException("Selecciona un rol y módulos válidos");
    db.query("SELECT pg_advisory_xact_lock(hashtext(?))",r -> {}, "erp-rol-modulo:"+rol);
    db.update("DELETE FROM erp_rol_modulo WHERE rol=?",rol);
    for (var modulo:modulos) db.update("INSERT INTO erp_rol_modulo VALUES (?,?)",rol,modulo);
    db.update("INSERT INTO erp_rol_modulo_evento(id,rol,modulos,actor) VALUES (?,?,string_to_array(?,','),?)",
        UUID.randomUUID(),rol,String.join(",",modulos),actor);
  }

  static String moduloHttp(String ruta) {
    String prefijo="/api/erp/v1/";
    if (!ruta.startsWith(prefijo)) return null;
    String relativa=ruta.substring(prefijo.length());
    if (relativa.equals("resumen")) return "inicio";
    if (relativa.equals("administracion/solicitudes-acceso")
        || relativa.startsWith("administracion/solicitudes-acceso/")) return "solicitudes";
    String raiz=relativa.split("/",2)[0];
    return MODULOS.contains(raiz) && !Set.of("inicio","solicitudes").contains(raiz)?raiz:null;
  }
}
