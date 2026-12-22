package pe.boston.erp.documentos.infrastructure;

import java.io.IOException;
import java.util.UUID;
import org.springframework.stereotype.Component;

@Component
public class OriginalesSiagie {
  private static final String BUCKET = "erp-documentos-privados";
  private final AlmacenDocumentosPrivados almacen;

  public OriginalesSiagie(AlmacenDocumentosPrivados almacen) { this.almacen=almacen; }

  public void guardar(String clave, byte[] bytes) {
    almacen.guardar(BUCKET,clave,"application/pdf",bytes);
  }

  public byte[] leer(String clave, int maximo) throws IOException {
    return almacen.leer(BUCKET,clave,maximo);
  }

  public void descartarEdicion(UUID id) {
    almacen.descartarCarga(BUCKET,claveEdicion(id));
  }

  public static String claveEdicion(UUID id) { return "siagie/ediciones/"+id+".pdf"; }
}
