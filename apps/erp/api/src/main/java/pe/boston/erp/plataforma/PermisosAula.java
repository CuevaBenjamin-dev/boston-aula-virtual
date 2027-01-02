package pe.boston.erp.plataforma;

import java.util.List;
import java.util.Set;
import java.util.UUID;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

@Service
class PermisosAula {
  record Modulo(String ruta,String nombre) {}
  record Perfil(String rol,List<String> modulos,List<Modulo> disponibles) {}
  record Acceso(boolean habilitado,String perfil,List<String> modulos) {}
  static final List<String> PERFILES=List.of("ESTUDIANTE","DOCENTE_ACTIVO","DOCENTE_INACTIVO");
  private static final List<Modulo> BASICOS=List.of(new Modulo("inicio","Inicio"),
      new Modulo("documentos","Mis documentos"),new Modulo("cuenta","Mi cuenta"));
  private static final List<Modulo> ACADEMICOS=List.of(
      new Modulo("academico","Cursos, materiales y tareas"),new Modulo("clases","Clases virtuales"),
      new Modulo("grabaciones","Grabaciones"),new Modulo("asistencia","Asistencia"),
      new Modulo("notificaciones","Bandeja de mensajes"));
  private final JdbcTemplate db;
  PermisosAula(JdbcTemplate db) { this.db=db; }

  Perfil perfil(String perfil) {
    if (!PERFILES.contains(perfil)) throw new IllegalArgumentException("Perfil de Aula inválido");
    var disponibles="DOCENTE_INACTIVO".equals(perfil) ? BASICOS :
        java.util.stream.Stream.concat(BASICOS.stream(),ACADEMICOS.stream()).toList();
    var claves=disponibles.stream().map(Modulo::ruta).toList();
    var modulos=db.queryForList("SELECT modulo FROM erp_aula_perfil_modulo WHERE perfil=? ORDER BY modulo",String.class,perfil);
    return new Perfil(perfil,modulos.stream().filter(claves::contains).toList(),disponibles);
  }

  @Transactional
  Perfil guardar(String perfil,Set<String> modulos,String actor) {
    var anterior=perfil(perfil);
    if (modulos==null || !anterior.disponibles().stream().map(Modulo::ruta).toList().containsAll(modulos))
      throw new IllegalArgumentException("Módulos fuera del perfil");
    db.query("SELECT pg_advisory_xact_lock(hashtext(?))",r -> {},"aula-permisos:"+perfil);
    db.update("DELETE FROM erp_aula_perfil_modulo WHERE perfil=?",perfil);
    for (var modulo:modulos) db.update("INSERT INTO erp_aula_perfil_modulo VALUES (?,?)",perfil,modulo);
    db.update("INSERT INTO erp_aula_perfil_modulo_evento(id,perfil,modulos,actor) VALUES (?,?,string_to_array(?,','),?)",
        UUID.randomUUID(),perfil,String.join(",",modulos),actor);
    return perfil(perfil);
  }

  Acceso acceso(UUID id,String tipo) {
    if (!Set.of("ESTUDIANTE","DOCENTE").contains(tipo)) throw new IllegalArgumentException("Tipo de cuenta inválido");
    var datos=db.query("""
      SELECT EXISTS (SELECT FROM per_eliminaciones WHERE persona_id=?),
             EXISTS (SELECT FROM per_condiciones WHERE persona_id=? AND tipo='DOCENTE' AND periodo @> now())
      """,(r,n)->List.of(r.getBoolean(1),r.getBoolean(2)),id,id).getFirst();
    if (datos.getFirst()) return new Acceso(false,null,List.of());
    String perfil="ESTUDIANTE".equals(tipo) ? tipo : datos.get(1) ? "DOCENTE_ACTIVO" : "DOCENTE_INACTIVO";
    return new Acceso(true,perfil,perfil(perfil).modulos());
  }
}
