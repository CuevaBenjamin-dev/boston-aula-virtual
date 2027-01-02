package pe.boston.aula;

import java.util.List;

record AccesoAula(String perfil,List<String> modulos) {
  static final String ATRIBUTO=AccesoAula.class.getName();

  boolean permite(String ruta,String metodo) {
    if ("/api/sesion".equals(ruta)) return "GET".equals(metodo);
    if (!ruta.startsWith("/api/aula/")) return false;
    String[] segmentos=ruta.substring("/api/aula/".length()).split("/");
    String modulo=switch (segmentos[0]) {
      case "documentos" -> "documentos";
      case "perfil" -> "cuenta";
      case "cuentas" -> segmentos.length==2 && "mi-clave".equals(segmentos[1]) ? "cuenta" : "";
      case "asistencia" -> "asistencia";
      case "cursos" -> segmentos.length>=3 && "clases".equals(segmentos[2]) ? "clases" : "academico";
      case "tareas","materiales","entregas","notas","preparaciones","archivos" -> "academico";
      case "clases" -> "clases";
      case "grabaciones" -> "grabaciones";
      case "notificaciones","mensajes" -> "notificaciones";
      default -> "";
    };
    return modulos.contains(modulo);
  }
}
