package pe.boston.erp.documentos.domain;

import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.util.HexFormat;
import org.apache.pdfbox.pdmodel.PDDocument;
import org.apache.pdfbox.pdmodel.PDPage;
import org.apache.pdfbox.pdmodel.PDPageContentStream;
import org.apache.pdfbox.pdmodel.common.PDRectangle;
import org.apache.pdfbox.pdmodel.font.PDType1Font;
import org.apache.pdfbox.pdmodel.font.Standard14Fonts;
import org.apache.pdfbox.pdmodel.graphics.image.PDImageXObject;

public final class CertificadoTallerPdf {
  public static final int ANIO_MODELO = 2026;
  public static final int MAX_PDF = 2 * 1024 * 1024;
  private static final String MODELO = "b8816aca1fdb20552cb8cc771cff2d00e45d27fb5bc8ec492db0ad0b5044243b";
  private static final float ANCHO = 1064.9f, ALTO = 765.4f;
  private static final float X = ANCHO / 1272, Y = ALTO / 915;
  private static final int AZUL = 0x00245b, TINTA = 0x161616, ORO = 0xe9a513;

  private CertificadoTallerPdf() {}

  public static void validarModelo(byte[] modelo) {
    if (!MODELO.equals(huella(modelo)))
      throw new IllegalArgumentException("Selecciona el PDF modelo original de Certificados de talleres 2026.");
  }

  public static byte[] generar(byte[] firma,String nombre,String nivel,int grado,String seccion,String taller) throws IOException {
    if (firma == null || firma.length == 0) throw new IllegalArgumentException("Se requiere la firma privada de Dirección.");
    return render(firma,nombre,nivel,grado,seccion,taller);
  }

  /** Prueba de composición fuera del flujo de emisión. */
  public static byte[] vistaSinFirma(String nombre,String nivel,int grado,String seccion,String taller) throws IOException {
    return render(null,nombre,nivel,grado,seccion,taller);
  }

  private static byte[] render(byte[] firma,String nombre,String nivel,int grado,String seccion,String taller) throws IOException {
    try (var pdf = new PDDocument(); var salida = new ByteArrayOutputStream()) {
      var pagina = new PDPage(new PDRectangle(ANCHO, ALTO));
      pdf.addPage(pagina);
      pdf.getDocumentInformation().setTitle("Certificado - Boston Bilingual School");
      var serif = new PDType1Font(Standard14Fonts.FontName.TIMES_BOLD);
      var sans = new PDType1Font(Standard14Fonts.FontName.HELVETICA);
      var negrita = new PDType1Font(Standard14Fonts.FontName.HELVETICA_BOLD);
      try (var c = new PDPageContentStream(pdf,pagina)) {
        marco(c);
        marca(c,serif);
        texto(c,serif,"CERTIFICADO",637,278,74,74,487,AZUL);
        adorno(c,265,351,256);
        adorno(c,1010,921,256);
        texto(c,negrita,"Otorgado a:",637,335,36,36,380,AZUL);
        linea(c,231,409,1044,409,3,TINTA);
        nombre(c,negrita,nombre);
        texto(c,negrita,"estudiante de",281,468,34,34,211,TINTA);
        linea(c,397,469,780,469,3,TINTA);
        String nivelImpreso = switch(nivel) {
          case "PRIMARIA" -> "Primaria";
          case "SECUNDARIA" -> "Secundaria";
          default -> throw new IllegalArgumentException("Nivel académico incompatible con el certificado.");
        };
        texto(c,negrita,grado+".º de "+nivelImpreso+", sección "+seccion,589,458,24,17,369,TINTA);
        texto(c,negrita,", por haber culminado",947,468,34,34,330,TINTA);
        texto(c,negrita,"satisfactoriamente el taller de",451,518,34,34,485,TINTA);
        linea(c,700,519,1050,519,3,TINTA);
        texto(c,negrita,taller,875,508,24,16,333,TINTA);
        texto(c,sans,"desarrollado del 16/05/2026 al 02/12/2026.",637,570,34,34,810,TINTA);
        texto(c,sans,"Trujillo, 30 de diciembre de 2026.",980,634,25,25,410,TINTA);
        linea(c,423,757,850,757,4,TINTA);
        texto(c,negrita,"Directora",637,788,29,29,325,TINTA);
        texto(c,sans,"Boston Bilingual School",637,821,28,28,410,TINTA);
        if (firma != null) {
          var sello = PDImageXObject.createFromByteArray(pdf,firma,"Firma y sello institucional");
          float escala = 1.65f*Math.min(312*X/sello.getWidth(),107*Y/sello.getHeight());
          float ancho = sello.getWidth()*escala;
          c.drawImage(sello,612*X-ancho/2,arriba(805),ancho,sello.getHeight()*escala);
        }
      }
      pdf.save(salida);
      if (salida.size() > MAX_PDF) throw new IOException("El certificado supera el tamaño admitido");
      return salida.toByteArray();
    }
  }

  private static void marco(PDPageContentStream c) throws IOException {
    trazo(c,0xb7b7b7); c.setLineWidth(.9f);
    c.addRect(12*X,arriba(898),1248*X,889*Y); c.stroke();
    trazo(c,ORO); c.setLineWidth(4.4f*X);
    c.addRect(42*X,arriba(865),1185*X,829*Y); c.stroke();
    // Las bandas de esquina son curvas Bézier anidadas sobre un único rectángulo blanco.
    esquina(c,0xf98609,855,1102,1191,384);
    esquina(c,0xffeed7,962,1130,1234,381);
    esquina(c,0xc70911,968,1134,1239,380);
    esquina(c,0xeeba45,1043,1157,1222,332);
    esquina(c,AZUL,1050,1165,1227,331);
    esquinaInferior(c,0xffa014,9,528,12,65,220);
    esquinaInferior(c,0xf5bc39,9,528,14,64,190);
    esquinaInferior(c,0xe30810,9,591,16,67,182);
    esquinaInferior(c,0xffcf5a,9,662,19,64,125);
    esquinaInferior(c,AZUL,9,680,22,60,117);
  }

  private static void esquina(PDPageContentStream c,int color,float inicio,float control1,float control2,float fin) throws IOException {
    relleno(c,color);
    c.moveTo(inicio*X,arriba(9));
    c.curveTo(control1*X,arriba(111),control2*X,arriba(155),1260*X,arriba(fin));
    c.lineTo(1260*X,arriba(9)); c.closePath(); c.fill();
  }

  private static void esquinaInferior(PDPageContentStream c,int color,float izquierda,float inicio,float control1,float control2,
      float fin) throws IOException {
    relleno(c,color);
    c.moveTo(izquierda*X,arriba(inicio));
    c.curveTo(control1*X,arriba(700),control2*X,arriba(825),fin*X,arriba(897));
    c.lineTo(izquierda*X,arriba(897)); c.closePath(); c.fill();
  }

  private static void marca(PDPageContentStream c,PDType1Font serif) throws IOException {
    String[] letras = {"B","B","S"};
    int[] tonos = {0x00346d,0xc60818,0xf98c00};
    int[] agua = {0xe9edf6,0xfae7e7,0xfcf5e8};
    for (int i=0;i<letras.length;i++) {
      float centro = 553 + 83*i;
      cajaRedonda(c,centro-40,61,80,82,10,tonos[i]);
      texto(c,serif,letras[i],centro,132,88,88,78,0xffffff);
      texto(c,serif,letras[i],473+146*i,520,212,212,161,agua[i]);
    }
    texto(c,serif,"Boston Bilingual School",637,181,37,37,465,AZUL);
    linea(c,453,194,822,194,2.8f,0xc50818);
  }

  private static void cajaRedonda(PDPageContentStream c,float x,float y,float w,float h,float r,int color) throws IOException {
    float d = r * .55228475f;
    relleno(c,color); c.moveTo((x+r)*X,arriba(y));
    c.lineTo((x+w-r)*X,arriba(y)); c.curveTo((x+w-r+d)*X,arriba(y),(x+w)*X,arriba(y+r-d),(x+w)*X,arriba(y+r));
    c.lineTo((x+w)*X,arriba(y+h-r)); c.curveTo((x+w)*X,arriba(y+h-r+d),(x+w-r+d)*X,arriba(y+h),(x+w-r)*X,arriba(y+h));
    c.lineTo((x+r)*X,arriba(y+h)); c.curveTo((x+r-d)*X,arriba(y+h),x*X,arriba(y+h-r+d),x*X,arriba(y+h-r));
    c.lineTo(x*X,arriba(y+r)); c.curveTo(x*X,arriba(y+r-d),(x+r-d)*X,arriba(y),(x+r)*X,arriba(y));
    c.closePath(); c.fill();
  }

  private static void adorno(PDPageContentStream c,float punta,float borde,float y) throws IOException {
    relleno(c,ORO); c.moveTo(punta*X,arriba(y));
    c.lineTo(borde*X,arriba(y-3)); c.lineTo(borde*X,arriba(y+3));
    c.closePath(); c.fill();
  }

  private static void linea(PDPageContentStream c,float x,float y,float finX,float finY,float grosor,int color) throws IOException {
    trazo(c,color); c.setLineWidth(grosor*X);
    c.moveTo(x*X,arriba(y)); c.lineTo(finX*X,arriba(finY)); c.stroke();
  }

  private static void nombre(PDPageContentStream c,PDType1Font fuente,String valor) throws IOException {
    String nombre = valor.strip().replaceAll("[\\s\\p{Z}]+"," ");
    if (anchura(fuente,nombre)*22 <= 792) {
      texto(c,fuente,nombre,637,396,32,22,792,TINTA);
      return;
    }
    int corte = -1;
    float mejor = Float.MAX_VALUE;
    for (int i = nombre.indexOf(' '); i >= 0; i = nombre.indexOf(' ',i+1)) {
      float ocupacion = Math.max(anchura(fuente,nombre.substring(0,i)),anchura(fuente,nombre.substring(i+1)));
      if (ocupacion < mejor) { mejor = ocupacion; corte = i; }
    }
    if (corte < 0 || mejor*16 > 792) throw new IllegalArgumentException("El nombre no cabe en el espacio del certificado.");
    float tamano = Math.min(24,792/mejor);
    texto(c,fuente,nombre.substring(0,corte),637,373,tamano,16,792,TINTA);
    texto(c,fuente,nombre.substring(corte+1),637,401,tamano,16,792,TINTA);
  }

  private static float anchura(PDType1Font fuente,String valor) throws IOException {
    try { return fuente.getStringWidth(valor)/1000; }
    catch (IllegalArgumentException error) {
      throw new IllegalArgumentException("El texto contiene caracteres incompatibles con la tipografía del certificado.");
    }
  }

  private static void texto(PDPageContentStream c,PDType1Font fuente,String valor,float centro,float base,
      float limiteSuperior,float minimo,float limite,int color) throws IOException {
    float unidades = anchura(fuente,valor);
    float tamano = Math.min(limiteSuperior,limite/unidades);
    if (limiteSuperior != minimo && tamano < minimo) throw new IllegalArgumentException("Un texto supera el espacio del certificado.");
    relleno(c,color); c.beginText(); c.setFont(fuente,tamano*X);
    c.newLineAtOffset((centro-unidades*tamano/2)*X,arriba(base)); c.showText(valor); c.endText();
  }

  private static float arriba(float y) { return ALTO-y*Y; }
  private static float componente(int color,int bits) { return ((color >> bits) & 255)/255f; }
  private static void relleno(PDPageContentStream c,int color) throws IOException {
    c.setNonStrokingColor(componente(color,16),componente(color,8),componente(color,0));
  }
  private static void trazo(PDPageContentStream c,int color) throws IOException {
    c.setStrokingColor(componente(color,16),componente(color,8),componente(color,0));
  }

  public static String huella(byte[] datos) {
    try { return HexFormat.of().formatHex(MessageDigest.getInstance("SHA-256").digest(datos)); }
    catch (NoSuchAlgorithmException e) { throw new IllegalStateException(e); }
  }
}
