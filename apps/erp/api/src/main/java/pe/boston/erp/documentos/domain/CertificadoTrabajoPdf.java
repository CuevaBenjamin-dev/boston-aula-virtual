package pe.boston.erp.documentos.domain;

import java.io.ByteArrayInputStream;
import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.time.LocalDate;
import java.time.Month;
import java.time.format.TextStyle;
import java.util.List;
import java.util.Locale;
import org.apache.pdfbox.Loader;
import org.apache.pdfbox.pdmodel.PDPageContentStream;
import org.apache.pdfbox.pdmodel.font.PDFont;
import org.apache.pdfbox.pdmodel.font.PDType0Font;
import org.apache.pdfbox.pdmodel.graphics.image.PDImageXObject;

public final class CertificadoTrabajoPdf {
  public record Modelo(byte[] firma,byte[] times,byte[] arial,byte[] negrita,byte[] cursiva) {}
  public record Datos(String nombres,String apellidos,String dni,boolean femenino,String cargo,
                      LocalDate inicio,LocalDate fin,LocalDate emision,String firmante) {}
  private record Tramo(PDFont fuente,String texto) {}
  private static final Locale ES=Locale.forLanguageTag("es-PE");
  private static final int AZUL=0x002052;

  private CertificadoTrabajoPdf() {}

  public static byte[] generar(Datos d,Modelo modelo) throws IOException {
    try (var recurso=CertificadoTrabajoPdf.class.getResourceAsStream("/documentos/trabajo/base.pdf");
         var pdf=Loader.loadPDF(recurso.readAllBytes());
         var salida=new ByteArrayOutputStream()) {
      var pagina=pdf.getPage(0);
      float alto=pagina.getMediaBox().getHeight(), centro=pagina.getMediaBox().getWidth()/2;
      var times=PDType0Font.load(pdf,new ByteArrayInputStream(modelo.times()),true);
      var arial=PDType0Font.load(pdf,new ByteArrayInputStream(modelo.arial()),true);
      var negrita=PDType0Font.load(pdf,new ByteArrayInputStream(modelo.negrita()),true);
      var cursiva=PDType0Font.load(pdf,new ByteArrayInputStream(modelo.cursiva()),true);
      var firma=PDImageXObject.createFromByteArray(pdf,modelo.firma(),"Firma");
      try (var c=new PDPageContentStream(pdf,pagina,PDPageContentStream.AppendMode.APPEND,true,true)) {
        escribir(c,centro,alto-309,28,475,0,new Tramo(times,d.nombres().toUpperCase(ES)));
        escribir(c,centro,alto-348,28,475,0,new Tramo(times,d.apellidos().toUpperCase(ES)));
        escribir(c,60.4f,alto-414,14.5f,472,-1,
            new Tramo(arial,d.femenino()?"Identificada con ":"Identificado con "),
            new Tramo(negrita,"DNI N° "+d.dni()),new Tramo(arial," ha prestado servicios en el cargo de"));
        String anoInicial=d.inicio().getYear()==d.fin().getYear()?"":" del "+d.inicio().getYear();
        escribir(c,60.4f,alto-436,14.5f,472,-1,new Tramo(negrita,d.cargo().toUpperCase(ES)),
            new Tramo(arial," desde el mes de "),new Tramo(negrita,mes(d.inicio().getMonth())+anoInicial),
            new Tramo(arial," al mes de "),new Tramo(negrita,mes(d.fin().getMonth())),
            new Tramo(arial," del "),new Tramo(negrita,d.fin().getYear()+"."));
        escribir(c,60.4f,alto-471,14.5f,472,-1,new Tramo(arial,
            "Extendemos la presente Constancia para los fines que "+(d.femenino()?"la interesada":"el interesado")));
        escribir(c,60.4f,alto-493,14.5f,472,-1,new Tramo(arial,"estime conveniente."));
        escribir(c,532,alto-525,14,472,1,new Tramo(negrita,"Trujillo, "),
            new Tramo(arial,d.emision().getDayOfMonth()+" de "+mes(d.emision().getMonth())+" del "+d.emision().getYear()));
        float escala=Math.min(180f/firma.getWidth(),94f/firma.getHeight());
        float ancho=firma.getWidth()*escala, altoFirma=firma.getHeight()*escala;
        c.drawImage(firma,centro-ancho/2,alto-662,ancho,altoFirma);
        escribir(c,centro,alto-709,13.5f,360,0,new Tramo(cursiva,d.firmante()));
      }
      pdf.getDocumentInformation().setTitle("Certificado de trabajo BBS");
      pdf.save(salida);
      return salida.toByteArray();
    }
  }

  private static String mes(Month mes) {
    String nombre=mes.getDisplayName(TextStyle.FULL,ES);
    return nombre.substring(0,1).toUpperCase(ES)+nombre.substring(1);
  }

  private static void escribir(PDPageContentStream c,float referencia,float y,float inicial,float maximo,
                               int alineacion,Tramo... tramos) throws IOException {
    float unidades=0;
    for (var tramo:tramos) unidades+=tramo.fuente().getStringWidth(tramo.texto())/1000;
    float tam=Math.min(inicial,maximo/unidades);
    float x=referencia-(alineacion==0?unidades*tam/2:alineacion==1?unidades*tam:0);
    c.setNonStrokingColor(new java.awt.Color(AZUL));
    c.beginText();
    c.newLineAtOffset(x,y);
    for (var tramo:List.of(tramos)) {
      c.setFont(tramo.fuente(),tam);
      c.showText(tramo.texto());
    }
    c.endText();
  }
}
