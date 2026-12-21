package pe.boston.erp.documentos;

import static org.junit.jupiter.api.Assertions.*;
import static org.junit.jupiter.api.Assumptions.assumeTrue;

import java.awt.Color;
import java.awt.image.BufferedImage;
import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import javax.imageio.ImageIO;
import org.apache.pdfbox.Loader;
import org.apache.pdfbox.text.PDFTextStripper;
import org.junit.jupiter.api.Test;
import pe.boston.erp.documentos.domain.DiagnosticoPdf;
import pe.boston.erp.documentos.domain.FirmadoSiagiePdf;
import pe.boston.erp.documentos.domain.FirmadoSiagiePdf.Ajuste;
import pe.boston.erp.documentos.domain.FirmadoSiagiePdf.Bloque;

class FirmadoSiagiePdfTest {
  private final FirmadoSiagiePdf firmado=new FirmadoSiagiePdf();

  @Test void conservaTextoYRechazaAjustesFueraDeLaZona() throws Exception {
    byte[] original=DiagnosticoPdfTest.ficticio();
    assertConservaTexto(original,firmar(original));
    var zona=new DiagnosticoPdf().leer(original).tutor().getFirst();
    assertThrows(FirmadoSiagiePdf.Geometria.class,() -> firmado.firmar(original,
        List.of(new Bloque(zona,List.of(png()),new Ajuste(.9f,0,.5f,1)))));
    assertThrows(FirmadoSiagiePdf.Geometria.class,() -> firmado.firmar(original,
        List.of(new Bloque(zona,List.of(png()),null),new Bloque(zona,List.of(png()),null))));
  }

  @Test void cuatroVariantesNoModificanInformacionFueraDeLasFirmas() throws Exception {
    String rutas=System.getenv("BBS_MUESTRAS_SIAGIE");
    assumeTrue(rutas!=null && !rutas.isBlank());
    String[] entradas=rutas.split("\\|");
    assertEquals(4,entradas.length);
    for (int i=0;i<entradas.length;i++) {
      byte[] original=Files.readAllBytes(Path.of(entradas[i]));
      byte[] copia=firmar(original);
      assertConservaTexto(original,copia);
      System.out.printf("Muestra %d: render antes/después y texto verificados%n",i+1);
    }
  }

  private byte[] firmar(byte[] original) throws IOException {
    var diagnostico=new DiagnosticoPdf().leer(original);
    return firmado.firmar(original,List.of(new Bloque(diagnostico.tutor().getFirst(),List.of(png()),null),
        new Bloque(diagnostico.direccion().getFirst(),List.of(png()),null)));
  }

  private static void assertConservaTexto(byte[] original,byte[] copia) throws IOException {
    try (var a=Loader.loadPDF(original); var b=Loader.loadPDF(copia)) {
      assertEquals(a.getNumberOfPages(),b.getNumberOfPages());
      assertEquals(new PDFTextStripper().getText(a),new PDFTextStripper().getText(b),
          "La firma gráfica preserva el texto de cada página");
    }
  }

  static byte[] png() throws IOException {
    var imagen=new BufferedImage(120,40,BufferedImage.TYPE_INT_ARGB);
    var g=imagen.createGraphics();
    g.setColor(new Color(20,68,133));
    g.drawOval(6,6,101,23);
    g.drawLine(7,31,109,16);
    g.dispose();
    try (var salida=new ByteArrayOutputStream()) { ImageIO.write(imagen,"png",salida); return salida.toByteArray(); }
  }
}
