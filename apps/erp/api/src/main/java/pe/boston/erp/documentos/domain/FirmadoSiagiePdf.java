package pe.boston.erp.documentos.domain;

import java.awt.image.BufferedImage;
import java.io.ByteArrayInputStream;
import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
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
  public static final int POLITICA_GEOMETRIA=3;
  private static final float ESCALA=1.5f;
  private static final float ANCHO_FIRMA=115;
  private static final float ALTO_FIRMA=98;
  private static final float SEPARACION=12;
  private static final float MARGEN=16;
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
    boolean contiene(int px,int py) {
      return px>=(int)Math.floor(x*ESCALA)-1 && px<=(int)Math.ceil((x+w)*ESCALA)+1
          && py>=(int)Math.floor(y*ESCALA)-1 && py<=(int)Math.ceil((y+h)*ESCALA)+1;
    }
  }
  private record Marca(Rect rect,BufferedImage imagen) {}
  private record Imagen(BufferedImage png,float ancho,float alto) {}
  private record Pareja(int pagina,List<Marca> marcas) {}

  public static boolean utilizable(Zona zona) {
    return "CANDIDATA".equals(zona.estado()) || "ESPACIO_LIMITADO".equals(zona.estado());
  }

  public static String estructura(String version,int paginas,Zona zona) {
    return String.format(Locale.ROOT,"v%d/%s/%d/%d/%d/%.0f/%.0f/%.0f/%.0f/%.0f/%.0f",
        POLITICA_GEOMETRIA,version,paginas,zona.pagina(),zona.rotacion(),zona.anchoPagina(),zona.altoPagina(),
        zona.x(),zona.y(),zona.ancho(),zona.alto());
  }

  public byte[] firmar(byte[] original,List<Bloque> bloques) throws IOException {
    try (var pdf=Loader.loadPDF(original)) {
      if (pdf.isEncrypted() || !pdf.getSignatureDictionaries().isEmpty())
        throw new Geometria("El original protegido o firmado digitalmente requiere revisión");
      if (bloques.size()!=2) throw new Geometria("Se requieren las firmas de tutoría y Dirección");
      var pareja=colocar(pdf,bloques.getFirst(),bloques.getLast());
      int pagina=pareja.pagina();
      var hoja=pdf.getPage(pagina);
      var anterior=raster(pdf,pagina);
      var areas=pareja.marcas().stream().map(Marca::rect).toList();
      for (Rect area:areas) comprobarEspacio(anterior,area);
      try (var salida=new ByteArrayOutputStream()) {
        try (var contenido=new PDPageContentStream(pdf,hoja,PDPageContentStream.AppendMode.APPEND,true,true)) {
          for (Marca marca:pareja.marcas())
            contenido.drawImage(LosslessFactory.createFromImage(pdf,marca.imagen()),matriz(hoja,marca.rect()));
        }
        pdf.save(salida);
        if (salida.size()>LIMITE_BYTES) throw new Geometria("La copia supera el tamaño permitido");
        byte[] copia=salida.toByteArray();
        try (var finalizado=Loader.loadPDF(copia)) {
          if (finalizado.getNumberOfPages()!=pdf.getNumberOfPages()) throw new Geometria("La copia cambió la paginación");
          comprobarRender(anterior,raster(finalizado,pagina),areas);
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

  private static Pareja colocar(PDDocument pdf,Bloque tutor,Bloque direccion) throws IOException {
    Zona a=tutor.zona(), b=direccion.zona();
    int pagina=a.pagina()-1;
    if (pagina<0 || pagina>=pdf.getNumberOfPages() || b.pagina()!=a.pagina()
        || a.x()+a.ancho()>b.x() || a.ancho()<=0 || b.ancho()<=0
        || Math.abs((a.y()+a.alto())-(b.y()+b.alto()))>4)
      throw new Geometria("No hay dos líneas originales alineadas e inequívocas");
    if (tutor.imagenes().size()!=1 || direccion.imagenes().isEmpty() || direccion.imagenes().size()>2)
      throw new Geometria("Faltan imágenes de tutoría o Dirección");
    var imagenTutor=imagenes(tutor);
    var imagenDireccion=imagenes(direccion);
    var hoja=raster(pdf,pagina);
    if (utilizable(a) && utilizable(b) && pdf.getPage(pagina).getUserUnit()==1) {
      try {
        Rect espacioTutor=espacio(tutor), espacioDir=espacio(direccion);
        float base=Math.min(espacioTutor.y()+espacioTutor.h(),espacioDir.y()+espacioDir.h())-2;
        var marcas=new ArrayList<>(marcas(imagenTutor,espacioTutor,base));
        marcas.addAll(marcas(imagenDireccion,espacioDir,base));
        for (Marca marca:marcas) comprobarEspacio(hoja,marca.rect());
        return new Pareja(pagina,marcas);
      } catch (Geometria e) {
        if (tutor.ajuste()!=null || direccion.ajuste()!=null) throw e;
      }
    }
    if (tutor.ajuste()!=null || direccion.ajuste()!=null)
      throw new Geometria("El ajuste no conserva el tamaño y la alineación en las líneas originales");
    // La página anterior conserva la posición relativa respecto al cierre de la libreta.
    int anterior=pagina-1;
    if (anterior>=0 && pdf.getPage(anterior).getUserUnit()==1) {
      var alternativa=buscarEspacio(raster(pdf,anterior),anterior,imagenTutor,imagenDireccion);
      if (alternativa!=null) return alternativa;
    }
    if (pdf.getPage(pagina).getUserUnit()==1) {
      var alternativa=buscarEspacio(hoja,pagina,imagenTutor,imagenDireccion);
      if (alternativa!=null) return alternativa;
    }
    for (int p=pagina-2;p>=0;p--) {
      if (pdf.getPage(p).getUserUnit()!=1) continue;
      var alternativa=buscarEspacio(raster(pdf,p),p,imagenTutor,imagenDireccion);
      if (alternativa!=null) return alternativa;
    }
    throw new Geometria("No hay espacio seguro para ambas firmas a tamaño legible. Requiere revisión");
  }

  private static Rect espacio(Bloque bloque) throws Geometria {
    Zona zona=bloque.zona();
    if (bloque.ajuste()==null) return new Rect(zona.x(),0,zona.ancho(),zona.y()+zona.alto());
    Ajuste a=bloque.ajuste();
    if (!a.valido()) throw new Geometria("El ajuste debe permanecer dentro de la zona libre");
    return new Rect(zona.x()+a.x()*zona.ancho(),zona.y()+a.y()*zona.alto(),
        a.ancho()*zona.ancho(),a.alto()*zona.alto());
  }

  private static List<Imagen> imagenes(Bloque bloque) throws IOException {
    int cantidad=bloque.imagenes().size();
    float anchoCelda=(ANCHO_FIRMA-(cantidad-1)*4)/cantidad;
    var resultado=new ArrayList<Imagen>();
    for (byte[] archivo:bloque.imagenes()) {
      BufferedImage png=ImageIO.read(new ByteArrayInputStream(archivo));
      if (png==null || !png.getColorModel().hasAlpha())
        throw new Geometria("La firma debe ser una imagen transparente válida");
      float escala=Math.min(anchoCelda/png.getWidth(),ALTO_FIRMA/png.getHeight());
      resultado.add(new Imagen(png,escala*png.getWidth(),escala*png.getHeight()));
    }
    return resultado;
  }

  private static List<Marca> marcas(List<Imagen> imagenes,Rect espacio,float base) throws Geometria {
    if (espacio.w()<ANCHO_FIRMA || base>espacio.y()+espacio.h())
      throw new Geometria("El espacio no admite el ancho normal de las firmas");
    var resultado=new ArrayList<Marca>();
    float x=espacio.x()+(espacio.w()-ANCHO_FIRMA)/2;
    float anchoCelda=(ANCHO_FIRMA-(imagenes.size()-1)*4)/imagenes.size();
    for (Imagen imagen:imagenes) {
      if (base-imagen.alto()<espacio.y())
        throw new Geometria("El espacio no admite el alto normal de las firmas");
      resultado.add(new Marca(new Rect(x+(anchoCelda-imagen.ancho())/2,base-imagen.alto(),
          imagen.ancho(),imagen.alto()),imagen.png()));
      x+=anchoCelda+4;
    }
    return resultado;
  }

  private static Pareja buscarEspacio(BufferedImage hoja,int pagina,List<Imagen> tutor,List<Imagen> direccion)
      throws Geometria {
    float ancho=ANCHO_FIRMA*2+SEPARACION;
    float altoTutor=tutor.getFirst().alto();
    float altoDireccion=direccion.stream().map(Imagen::alto).max(Float::compare).orElseThrow();
    float alto=Math.max(altoTutor,altoDireccion);
    float anchoHoja=hoja.getWidth()/ESCALA, altoHoja=hoja.getHeight()/ESCALA;
    if (anchoHoja<ancho+2*MARGEN || altoHoja<alto+2*MARGEN) return null;
    var tinta=new Tinta(hoja);
    float centro=(anchoHoja-ancho)/2;
    for (float base=altoHoja-MARGEN;base>=MARGEN+alto;base-=3) {
      for (float d=0;centro-d>=MARGEN;d+=4) {
        for (float x:d==0?new float[]{centro}:new float[]{centro-d,centro+d}) {
          float derecha=x+ANCHO_FIRMA+SEPARACION;
          if (!tinta.libre(new Rect(x-3,base-altoTutor-3,ANCHO_FIRMA+6,altoTutor+6))
              || !tinta.libre(new Rect(derecha-3,base-altoDireccion-3,ANCHO_FIRMA+6,altoDireccion+6)))
            continue;
          var marcas=new ArrayList<>(marcas(tutor,new Rect(x,base-altoTutor,ANCHO_FIRMA,altoTutor),base));
          marcas.addAll(marcas(direccion,new Rect(derecha,base-altoDireccion,ANCHO_FIRMA,altoDireccion),base));
          return new Pareja(pagina,marcas);
        }
      }
    }
    return null;
  }

  private static final class Tinta {
    private final int ancho;
    private final int[] sumas;

    Tinta(BufferedImage imagen) {
      ancho=imagen.getWidth()+1;
      sumas=new int[Math.multiplyExact(ancho,imagen.getHeight()+1)];
      for (int y=0;y<imagen.getHeight();y++) {
        int fila=0;
        for (int x=0;x<imagen.getWidth();x++) {
          if (contieneTinta(imagen.getRGB(x,y))) fila++;
          sumas[(y+1)*ancho+x+1]=sumas[y*ancho+x+1]+fila;
        }
      }
    }

    boolean libre(Rect r) {
      int x0=(int)Math.floor(r.x()*ESCALA), y0=(int)Math.floor(r.y()*ESCALA);
      int x1=(int)Math.ceil((r.x()+r.w())*ESCALA), y1=(int)Math.ceil((r.y()+r.h())*ESCALA);
      return sumas[y1*ancho+x1]-sumas[y1*ancho+x0]-sumas[y0*ancho+x1]+sumas[y0*ancho+x0]==0;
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
      if (contieneTinta(antes.getRGB(x,y)))
        throw new Geometria("La zona elegida contiene información del original");
    }
  }

  private static boolean contieneTinta(int rgb) {
    return ((rgb>>16)&255)<250 || ((rgb>>8)&255)<250 || (rgb&255)<250;
  }

  private static void comprobarRender(BufferedImage antes,BufferedImage despues,List<Rect> areas) throws Geometria {
    if (antes.getWidth()!=despues.getWidth() || antes.getHeight()!=despues.getHeight())
      throw new Geometria("La copia cambió las dimensiones de la página");
    var cambios=new int[areas.size()];
    for (int y=0;y<antes.getHeight();y++) for (int x=0;x<antes.getWidth();x++) {
      if (antes.getRGB(x,y)==despues.getRGB(x,y)) continue;
      boolean dentro=false;
      for (int i=0;i<areas.size();i++) {
        if (areas.get(i).contiene(x,y)) { cambios[i]++; dentro=true; }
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
