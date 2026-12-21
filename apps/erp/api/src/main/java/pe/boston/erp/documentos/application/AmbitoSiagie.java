package pe.boston.erp.documentos.application;

import java.util.Set;
import java.util.UUID;
import org.springframework.jdbc.core.JdbcTemplate;
import pe.boston.erp.documentos.domain.DiagnosticoPdf.Datos;

public record AmbitoSiagie(int anio,String nivel,int grado,String seccion) {
  public boolean valido() {
    return anio>=2000 && anio<=2100 && nivel!=null && Set.of("PRIMARIA","SECUNDARIA").contains(nivel)
        && grado>=1 && grado<=("PRIMARIA".equals(nivel)?6:5) && seccion!=null && seccion.matches("[A-Z0-9]{1,6}");
  }

  public static AmbitoSiagie de(Datos d) {
    return new AmbitoSiagie(d.anio()==null?0:d.anio(),d.nivel(),d.grado()==null?0:d.grado(),
        d.seccion()==null?null:d.seccion().toUpperCase(java.util.Locale.ROOT));
  }

  UUID registrar(JdbcTemplate db,Integer esperados) {
    return db.queryForObject("""
        INSERT INTO doc_siagie_grupos(id,anio,nivel,grado,seccion,esperados) VALUES(?,?,?,?,?,?)
        ON CONFLICT(anio,nivel,grado,seccion) DO UPDATE SET esperados=coalesce(excluded.esperados,doc_siagie_grupos.esperados)
        RETURNING id
        """,UUID.class,UUID.randomUUID(),anio,nivel,grado,seccion,esperados);
  }
}
