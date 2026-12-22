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
import org.apache.pdfbox.contentstream.operator.Operator;
import org.apache.pdfbox.pdfparser.PDFStreamParser;
import org.apache.pdfbox.pdmodel.PDDocument;
import org.apache.pdfbox.pdmodel.PDPage;
import org.apache.pdfbox.pdmodel.PDPageContentStream;
import org.apache.pdfbox.pdmodel.common.PDRectangle;
import org.apache.pdfbox.pdmodel.graphics.image.PDImageXObject;
import org.apache.pdfbox.text.PDFTextStripper;
import org.junit.jupiter.api.Test;
import pe.boston.erp.documentos.domain.DiagnosticoPdf;
import pe.boston.erp.documentos.domain.DiagnosticoPdf.Zona;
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

  @Test void mueveLaParejaCompletaSiLasLineasEstanPegadasAlBorde() throws Exception {
    var bloques=bloquesConPocoEspacio(null);
    byte[] original=documento(false);
    byte[] firmadoAnterior=firmado.firmar(original,bloques);
    try (var copia=Loader.loadPDF(firmadoAnterior)) {
      assertEquals(2,copia.getNumberOfPages());
      assertTrue(new PDFTextStripper().getText(copia).isBlank());
      var recursos=copia.getPage(0).getResources();
      int imagenes=0;
      for (var nombre:recursos.getXObjectNames())
        if (recursos.getXObject(nombre) instanceof PDImageXObject) imagenes++;
      assertEquals(2,imagenes);
      var operadores=new PDFStreamParser(copia.getPage(0)).parse().stream()
          .filter(Operator.class::isInstance).map(Operator.class::cast).map(Operator::getName).toList();
      assertEquals(2,operadores.stream().filter("Do"::equals).count());
      assertTrue(List.of("q","Q","cm","Do").containsAll(operadores));
      assertNull(copia.getPage(1).getResources());
    }
  }

  @Test void mandaARevisionSiNoHayEspacioYRechazaAjustesQueReducenLasFirmas() throws Exception {
    assertThrows(FirmadoSiagiePdf.Geometria.class,() -> firmado.firmar(documento(true),bloquesConPocoEspacio(null)));
    assertThrows(FirmadoSiagiePdf.Geometria.class,() -> firmado.firmar(documento(false),
        bloquesConPocoEspacio(new Ajuste(0,0,1,.5f))));
  }

  private List<Bloque> bloquesConPocoEspacio(Ajuste ajuste) throws IOException {
    return List.of(new Bloque(new Zona(2,0,595,842,100,5,125,18,"ESPACIO_LIMITADO"),List.of(png()),ajuste),
        new Bloque(new Zona(2,0,595,842,325,5,125,18,"ESPACIO_LIMITADO"),List.of(png()),null));
  }

  private byte[] documento(boolean lleno) throws IOException {
    try (var original=new PDDocument(); var salida=new ByteArrayOutputStream()) {
      for (int i=0;i<2;i++) {
        var pagina=new PDPage(PDRectangle.A4);
        original.addPage(pagina);
        if (!lleno) continue;
        try (var contenido=new PDPageContentStream(original,pagina)) {
          contenido.addRect(0,0,pagina.getCropBox().getWidth(),pagina.getCropBox().getHeight());
          contenido.fill();
        }
      }
      original.save(salida);
      return salida.toByteArray();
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
