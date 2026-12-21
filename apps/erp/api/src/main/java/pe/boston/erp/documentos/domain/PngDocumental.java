package pe.boston.erp.documentos.domain;

import java.awt.image.BufferedImage;
import java.io.ByteArrayInputStream;
import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.util.Arrays;
import javax.imageio.ImageIO;
import javax.imageio.stream.MemoryCacheImageInputStream;

public final class PngDocumental {
  public static final int LIMITE_BYTES=4*1024*1024;
  private static final int LIMITE_DIMENSION=2048;
  private static final byte[] CABECERA={(byte)137,80,78,71,13,10,26,10};

  private PngDocumental() {}

  public static byte[] preparar(byte[] entrada) {
    if (entrada.length<CABECERA.length || entrada.length>LIMITE_BYTES)
      throw new IllegalArgumentException("Selecciona un PNG de hasta 4 MiB.");
    if (!Arrays.equals(entrada,0,CABECERA.length,CABECERA,0,CABECERA.length))
      throw new IllegalArgumentException("Selecciona un archivo PNG válido.");
    var lectores=ImageIO.getImageReadersByFormatName("png");
    if (!lectores.hasNext()) throw new IllegalStateException("Lector PNG no disponible");
    var lector=lectores.next();
    try (var fuente=new MemoryCacheImageInputStream(new ByteArrayInputStream(entrada))) {
      lector.setInput(fuente,true,true);
      int ancho=lector.getWidth(0), alto=lector.getHeight(0);
      if (ancho<1 || alto<1 || ancho>LIMITE_DIMENSION || alto>LIMITE_DIMENSION)
        throw new IllegalArgumentException("La imagen debe medir como máximo 2048 × 2048 píxeles.");
      BufferedImage imagen=lector.read(0);
      var normalizada=new BufferedImage(ancho,alto,BufferedImage.TYPE_INT_ARGB);
      boolean transparente=false, visible=false;
      int[] fila=new int[ancho];
      for (int y=0;y<alto;y++) {
        imagen.getRGB(0,y,ancho,1,fila,0,ancho);
        for (int x=0;x<ancho;x++) {
          int alfa=fila[x]>>>24;
          transparente|=alfa==0;
          visible|=alfa>0;
          if (alfa==0) fila[x]=0;
        }
        normalizada.setRGB(0,y,ancho,1,fila,0,ancho);
      }
      if (!transparente || !visible)
        throw new IllegalArgumentException("El PNG debe tener fondo transparente y contenido visible.");
      try (var salida=new ByteArrayOutputStream()) {
        ImageIO.write(normalizada,"png",salida);
        if (salida.size()>LIMITE_BYTES)
          throw new IllegalArgumentException("La imagen validada supera 4 MiB.");
        return salida.toByteArray();
      }
    } catch (IOException error) {
      throw new IllegalArgumentException("No se pudo leer el PNG.",error);
    } finally { lector.dispose(); }
  }
}
