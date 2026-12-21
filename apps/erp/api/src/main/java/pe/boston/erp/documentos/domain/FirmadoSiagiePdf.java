package pe.boston.erp.documentos.domain;

import java.awt.image.BufferedImage;
import java.io.ByteArrayInputStream;
import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import javax.imageio.ImageIO;
import org.apache.pdfbox.Loader;
import org.apache.pdfbox.pdmodel.PDDocument;
import org.apache.pdfbox.pdmodel.PDPage;
import org.apache.pdfbox.pdmodel.PDPageContentStream;
import org.apache.pdfbox.pdmodel.graphics.image.LosslessFactory;
import org.apache.pdfbox.rendering.ImageType;
import org.apache.pdfbox.rendering.PDFRenderer;
import org.apache.pdfbox.util.Matrix;
import pe.boston.erp.documentos.domain.DiagnosticoPdf.Zona;

public final class FirmadoSiagiePdf {
  public static final int LIMITE_BYTES=22_000_000;
  private static final float ESCALA=1.5f;
  private static final Ajuste COMPLETO=new Ajuste(0,0,1,1);
  public record Ajuste(float x,float y,float ancho,float alto) {
    public boolean valido() {
      return x>=0 && y>=0 && ancho>0 && alto>0 && x+ancho<=1 && y+alto<=1;
    }
  }
  public record Bloque(Zona zona,List<byte[]> imagenes,Ajuste ajuste) {}
  public static final class Geometria extends IOException {
    public Geometria(String mensaje) { super(mensaje); }
  }
  private record Rect(float x,float y,float w,float h) {
    boolean coincide(Rect otro) {
      return x<otro.x+otro.w && otro.x<x+w && y<otro.y+otro.h && otro.y<y+h;
    }
    boolean contiene(int px,int py) {
      return px>=(int)Math.floor(x*ESCALA)-1 && px<=(int)Math.ceil((x+w)*ESCALA)+1
          && py>=(int)Math.floor(y*ESCALA)-1 && py<=(int)Math.ceil((y+h)*ESCALA)+1;
    }
  }
  private record Marca(Rect rect,BufferedImage imagen) {}

  public static boolean utilizable(Zona zona) {
    return "CANDIDATA".equals(zona.estado()) || "ESPACIO_LIMITADO".equals(zona.estado());
  }

  public static String estructura(String version,int paginas,Zona zona) {
    return String.format(Locale.ROOT,"%s/%d/%d/%d/%.0f/%.0f/%.0f/%.0f/%.0f/%.0f",
        version,paginas,zona.pagina(),zona.rotacion(),zona.anchoPagina(),zona.altoPagina(),
        zona.x(),zona.y(),zona.ancho(),zona.alto());
  }

  public byte[] firmar(byte[] original,List<Bloque> bloques) throws IOException {
    try (var pdf=Loader.loadPDF(original)) {
      if (pdf.isEncrypted() || !pdf.getSignatureDictionaries().isEmpty())
        throw new Geometria("El original protegido o firmado digitalmente requiere revisión");
      Map<Integer,List<Marca>> marcas=new HashMap<>();
      for (Bloque bloque:bloques) colocar(pdf,bloque,marcas);
      try (var salida=new ByteArrayOutputStream()) {
        Map<Integer,BufferedImage> previas=new HashMap<>();
        for (var entrada:marcas.entrySet()) {
          int pagina=entrada.getKey();
          var anterior=raster(pdf,pagina);
          previas.put(pagina,anterior);
          for (Marca marca:entrada.getValue()) comprobarEspacio(anterior,marca.rect());
          try (var contenido=new PDPageContentStream(pdf,pdf.getPage(pagina),PDPageContentStream.AppendMode.APPEND,true,true)) {
            for (Marca marca:entrada.getValue())
              contenido.drawImage(LosslessFactory.createFromImage(pdf,marca.imagen()),matriz(pdf.getPage(pagina),marca.rect()));
          }
        }
        pdf.save(salida);
        if (salida.size()>LIMITE_BYTES) throw new Geometria("La copia supera el tamaño permitido");
        byte[] copia=salida.toByteArray();
        try (var finalizado=Loader.loadPDF(copia)) {
          if (finalizado.getNumberOfPages()!=pdf.getNumberOfPages()) throw new Geometria("La copia cambió la paginación");
          for (var entrada:marcas.entrySet())
            comprobarRender(previas.get(entrada.getKey()),raster(finalizado,entrada.getKey()),entrada.getValue());
        }
        return copia;
      }
    }
  }

  public byte[] vista(byte[] original,int pagina) throws IOException {
    try (var pdf=Loader.loadPDF(original); var salida=new ByteArrayOutputStream()) {
      if (pagina<1 || pagina>pdf.getNumberOfPages()) throw new Geometria("Página fuera del original");
      ImageIO.write(raster(pdf,pagina-1),"png",salida);
      return salida.toByteArray();
    }
  }

  private static void colocar(PDDocument pdf,Bloque bloque,Map<Integer,List<Marca>> marcas) throws IOException {
    Zona zona=bloque.zona();
    int pagina=zona.pagina()-1;
    if (!utilizable(zona) || pagina<0 || pagina>=pdf.getNumberOfPages()
        || bloque.imagenes().isEmpty() || bloque.imagenes().size()>2)
      throw new Geometria("No hay una zona de firma inequívoca");
    Ajuste a=bloque.ajuste()==null?COMPLETO:bloque.ajuste();
    if (!a.valido()) throw new Geometria("El ajuste debe permanecer dentro de la zona libre");
    float x=zona.x()+a.x()*zona.ancho(),y=zona.y()+a.y()*zona.alto();
    float w=a.ancho()*zona.ancho(),h=a.alto()*zona.alto();
    List<Marca> enPagina=marcas.computeIfAbsent(pagina,i -> new ArrayList<>());
    float celda=w/bloque.imagenes().size();
    for (int i=0;i<bloque.imagenes().size();i++) {
      BufferedImage png=ImageIO.read(new ByteArrayInputStream(bloque.imagenes().get(i)));
      if (png==null) throw new Geometria("La imagen de firma no se puede leer");
      float escala=Math.min((celda-4)/png.getWidth(),(h-4)/png.getHeight());
      float ancho=escala*png.getWidth(),alto=escala*png.getHeight();
      if (ancho<14 || alto<8) throw new Geometria("El espacio disponible no admite una firma legible");
      var rect=new Rect(x+i*celda+(celda-ancho)/2,y+h-alto-2,ancho,alto);
      if (enPagina.stream().anyMatch(m -> rect.coincide(m.rect())))
        throw new Geometria("Las zonas de firma se superponen");
      enPagina.add(new Marca(rect,png));
    }
  }

  private static BufferedImage raster(PDDocument pdf,int pagina) throws IOException {
    var renderer=new PDFRenderer(pdf);
    renderer.setSubsamplingAllowed(true);
    return renderer.renderImage(pagina,ESCALA,ImageType.RGB);
  }

  private static void comprobarEspacio(BufferedImage antes,Rect r) throws Geometria {
    int x0=(int)Math.floor(r.x()*ESCALA),y0=(int)Math.floor(r.y()*ESCALA);
    int x1=(int)Math.ceil((r.x()+r.w())*ESCALA),y1=(int)Math.ceil((r.y()+r.h())*ESCALA);
    if (x0<0 || y0<0 || x1>antes.getWidth() || y1>antes.getHeight())
      throw new Geometria("La firma queda fuera de la página");
    for (int y=y0;y<y1;y++) for (int x=x0;x<x1;x++) {
      int rgb=antes.getRGB(x,y);
      if (((rgb>>16)&255)<205 || ((rgb>>8)&255)<205 || (rgb&255)<205)
        throw new Geometria("La zona elegida contiene información del original");
    }
  }

  private static void comprobarRender(BufferedImage antes,BufferedImage despues,List<Marca> marcas) throws Geometria {
    if (antes.getWidth()!=despues.getWidth() || antes.getHeight()!=despues.getHeight())
      throw new Geometria("La copia cambió las dimensiones de la página");
    var cambios=new int[marcas.size()];
    for (int y=0;y<antes.getHeight();y++) for (int x=0;x<antes.getWidth();x++) {
      if (antes.getRGB(x,y)==despues.getRGB(x,y)) continue;
      boolean dentro=false;
      for (int i=0;i<marcas.size();i++) {
        if (marcas.get(i).rect().contiene(x,y)) { cambios[i]++; dentro=true; }
      }
      if (!dentro) throw new Geometria("La copia modificó contenido fuera de las firmas");
    }
    for (int cantidad:cambios) if (cantidad<8) throw new Geometria("Una firma no resulta visible en la copia");
  }

  private static Matrix matriz(PDPage pagina,Rect r) {
    float[] origen=punto(pagina,r.x(),r.y()+r.h()),contrario=punto(pagina,r.x()+r.w(),r.y()+r.h());
    float[] arriba=punto(pagina,r.x(),r.y());
    return new Matrix(contrario[0]-origen[0],contrario[1]-origen[1],arriba[0]-origen[0],arriba[1]-origen[1],
        origen[0],origen[1]);
  }

  private static float[] punto(PDPage pagina,float x,float y) {
    var caja=pagina.getCropBox();
    float a=caja.getLowerLeftX(),b=caja.getLowerLeftY(),w=caja.getWidth(),h=caja.getHeight();
    return switch (pagina.getRotation()) {
      case 90 -> new float[]{a+y,b+x};
      case 180 -> new float[]{a+w-x,b+y};
      case 270 -> new float[]{a+w-y,b+h-x};
      default -> new float[]{a+x,b+h-y};
    };
  }
}
