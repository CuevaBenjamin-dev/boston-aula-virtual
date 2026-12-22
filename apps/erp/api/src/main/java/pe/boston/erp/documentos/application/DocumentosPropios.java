package pe.boston.erp.documentos.application;

import java.io.IOException;
import java.time.OffsetDateTime;
import java.util.List;
import java.util.UUID;
import org.springframework.http.HttpStatus;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Service;
import org.springframework.web.server.ResponseStatusException;
import pe.boston.erp.documentos.infrastructure.OriginalesSiagie;
import software.amazon.awssdk.core.exception.SdkException;

@Service
public class DocumentosPropios {
  public record Edicion(UUID id, int anio, String nivel, int grado, String seccion, int numero, OffsetDateTime publicadaEn) {}
  private record Objeto(String hash, int bytes) {}
  private final JdbcTemplate db;
  private final OriginalesSiagie s3;

  public DocumentosPropios(JdbcTemplate db, OriginalesSiagie s3) {
    this.db=db;
    this.s3=s3;
  }

  public List<Edicion> listar(UUID estudiante) {
    return db.query("""
      SELECT v.id,g.anio,g.nivel,g.grado,g.seccion,v.numero,v.publicado_en
      FROM doc_siagie_publicacion_vigente v JOIN doc_siagie_ediciones e ON e.id=v.id
      JOIN doc_siagie_proceso p ON p.lote_id=e.lote_id AND p.posicion=e.posicion
      JOIN doc_siagie_grupos g ON g.id=p.grupo_id
      WHERE v.estudiante_id=? ORDER BY g.anio DESC,v.publicado_en DESC,v.id
      """,(rs,n)->new Edicion(rs.getObject(1,UUID.class),rs.getInt(2),rs.getString(3),rs.getInt(4),
        rs.getString(5),rs.getInt(6),rs.getObject(7,OffsetDateTime.class)),estudiante);
  }

  public byte[] leer(UUID estudiante, UUID edicion) {
    var objetos=db.query("""
      SELECT e.sha256,e.bytes FROM doc_siagie_publicacion_vigente v
      JOIN doc_siagie_ediciones e ON e.id=v.id WHERE v.estudiante_id=? AND v.id=?
      """,(rs,n)->new Objeto(rs.getString(1).strip(),rs.getInt(2)),estudiante,edicion);
    if (objetos.isEmpty()) throw new ResponseStatusException(HttpStatus.NOT_FOUND,"Documento no disponible");
    var objeto=objetos.getFirst();
    try {
      byte[] pdf=s3.leer(OriginalesSiagie.claveEdicion(edicion),objeto.bytes());
      if (pdf.length != objeto.bytes() || !LotesSiagie.huella(pdf).equals(objeto.hash()))
        throw new IOException("La edición no coincide con su huella");
      return pdf;
    } catch (IOException | SdkException error) {
      throw new ResponseStatusException(HttpStatus.SERVICE_UNAVAILABLE,"Documento temporalmente no disponible");
    }
  }
}
