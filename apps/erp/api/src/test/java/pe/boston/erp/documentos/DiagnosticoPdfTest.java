package pe.boston.erp.documentos;

import static org.junit.jupiter.api.Assertions.*;
import static org.junit.jupiter.api.Assumptions.assumeTrue;

import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Arrays;
import org.apache.pdfbox.pdmodel.PDDocument;
import org.apache.pdfbox.pdmodel.PDPage;
import org.apache.pdfbox.pdmodel.PDPageContentStream;
import org.apache.pdfbox.pdmodel.common.PDRectangle;
import org.apache.pdfbox.pdmodel.font.PDType1Font;
import org.apache.pdfbox.pdmodel.font.Standard14Fonts;
import org.junit.jupiter.api.Test;
import pe.boston.erp.documentos.domain.DiagnosticoPdf;

class DiagnosticoPdfTest {
  @Test void reconoceCerosYEncuentraLasFirmasEnUnaPaginaIntermedia() throws IOException {
    var r = new DiagnosticoPdf().leer(ficticio());
    assertEquals(3,r.paginas());
    assertEquals("00000000000001",r.datos().codigoSiagie());
    assertEquals("00123456",r.datos().dni());
    assertEquals("0000001-0",r.datos().codigoModular());
    assertEquals(2,r.tutor().getFirst().pagina());
    assertEquals(2,r.direccion().getFirst().pagina());
    assertTrue(r.firmasLocalizadas());
    var ocupado = new DiagnosticoPdf().leer(ficticio(true));
    assertFalse(ocupado.firmasLocalizadas());
    assertEquals("ESPACIO_LIMITADO",ocupado.tutor().getFirst().estado());
  }

  @Test void rechazaPdfIlegible() {
    assertThrows(IOException.class,()->new DiagnosticoPdf().leer("%PDF-1.7 dañado".getBytes()));
  }

  @Test void rechazaContenidoComprimidoQueExcedeElPresupuestoDecodificado() throws IOException {
    try (var pdf = new PDDocument(); var archivo = new ByteArrayOutputStream()) {
      var pagina = new PDPage(PDRectangle.A4);
      pdf.addPage(pagina);
      var contenido = new org.apache.pdfbox.pdmodel.common.PDStream(pdf);
      try (var out = contenido.createOutputStream(org.apache.pdfbox.cos.COSName.FLATE_DECODE)) {
        byte[] bloque = new byte[8192];
        java.util.Arrays.fill(bloque,(byte)' ');
        for (int i = 0; i < 1500; i++) out.write(bloque);
      }
      pagina.setContents(contenido);
      pdf.save(archivo);
      assertTrue(archivo.size() < 100_000);
      IOException error = assertThrows(IOException.class, () -> new DiagnosticoPdf().leer(archivo.toByteArray()));
      assertEquals("PDF fuera de los límites de diagnóstico",error.getMessage());
    }
  }

  @Test void cuatroOriginalesPrivadosCuandoSeProporcionanLocalmente() throws IOException {
    String origen = System.getenv("BBS_MUESTRAS_SIAGIE");
    assumeTrue(origen != null && !origen.isBlank());
    String[] rutas = origen.split("\\|",-1);
    assertEquals(4,rutas.length);
    int[] paginas = {4,6,5,6};
    int[] paginaFirma = {4,6,5,5};
    int[] grados = {1,2,4,5};
    for (int i=0; i<rutas.length; i++) {
      var r = new DiagnosticoPdf().leer(Files.readAllBytes(Path.of(rutas[i])));
      String etiqueta = "Muestra "+(i+1);
      assertEquals(paginas[i],r.paginas(),etiqueta);
      assertEquals(2026,r.datos().anio(),etiqueta);
      assertEquals(grados[i],r.datos().grado(),etiqueta);
      assertTrue(r.datos().dni() != null && r.datos().codigoSiagie() != null
          && r.datos().estudiante() != null && r.datos().tutor() != null
          && r.datos().codigoModular() != null,etiqueta+" debe tener la identificación disponible");
      assertTrue(Arrays.asList(r.datos().dre(),r.datos().ugel(),r.datos().institucion(),
          r.datos().emision(),r.datos().version()).stream().allMatch(java.util.Objects::nonNull),
          etiqueta+" debe tener el encabezado y la emisión disponibles");
      assertEquals(1,r.tutor().size(),etiqueta);
      assertEquals(1,r.direccion().size(),etiqueta);
      assertEquals(paginaFirma[i],r.tutor().getFirst().pagina(),etiqueta);
      assertEquals(paginaFirma[i],r.direccion().getFirst().pagina(),etiqueta);
      assertTrue(r.tutor().getFirst().ancho()>0 && r.direccion().getFirst().ancho()>0,etiqueta+" debe detectar las dos líneas");
      System.out.printf("%s: %s / %s%n",etiqueta,r.tutor().getFirst().estado(),r.direccion().getFirst().estado());
    }
  }

  static byte[] ficticio() throws IOException { return ficticio(false); }

  private static byte[] ficticio(boolean ocupado) throws IOException {
    return ficticio(ocupado,"00123456","00000000000001","PRIMERO","A","EJEMPLO FICTICIO","PERSONA FICTICIA");
  }

  static byte[] ficticio(boolean ocupado,String dni,String codigo,String grado,String seccion,String estudiante,String tutor) throws IOException {
    try (var pdf = new PDDocument(); var salida = new ByteArrayOutputStream()) {
      for (int i=0;i<3;i++) pdf.addPage(new PDPage(PDRectangle.A4));
      try (var c = new PDPageContentStream(pdf,pdf.getPage(0))) {
        texto(c,100,800,"INFORME DE PROGRESO DE COMPETENCIAS DEL ESTUDIANTE 2026");
        texto(c,100,780,"DRE: Ensayo  UGEL: Ensayo");
        texto(c,100,760,"Nivel: Primaria  0000001-0");
        texto(c,100,740,"Institución educativa: Centro ficticio");
        texto(c,100,720,"Grado: "+grado+"  Sección: "+seccion);
        texto(c,100,700,"Apellidos y nombres del "+estudiante+" estudiante:");
        texto(c,100,680,"Código del estudiante: "+codigo+"  DNI: "+dni);
        texto(c,100,660,"Apellidos y nombres del docente "+tutor+" o tutor:");
        texto(c,100,640,"Fecha de emisión: viernes, 18 de diciembre de 2026");
        texto(c,100,620,"Versión del SIAGIE: 2026.1");
      }
      try (var c = new PDPageContentStream(pdf,pdf.getPage(1))) {
        texto(c,116,503,"Firma del Docente o Tutor(a)");
        texto(c,319,503,"Firma y sello del Director(a)");
        c.setLineWidth(1);
        c.moveTo(100,516); c.lineTo(257,516);
        c.moveTo(304,516); c.lineTo(468,516);
        if (ocupado) { c.moveTo(120,523); c.lineTo(160,532); }
        c.stroke();
      }
      pdf.save(salida);
      return salida.toByteArray();
    }
  }

  private static void texto(PDPageContentStream c, int x, int y, String texto) throws IOException {
    c.beginText();
    c.setFont(new PDType1Font(Standard14Fonts.FontName.HELVETICA),9);
    c.newLineAtOffset(x,y);
    c.showText(texto);
    c.endText();
  }
}
