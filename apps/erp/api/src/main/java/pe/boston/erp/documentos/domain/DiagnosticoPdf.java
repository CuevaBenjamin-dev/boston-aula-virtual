package pe.boston.erp.documentos.domain;

import java.awt.image.BufferedImage;
import java.io.IOException;
import java.text.Normalizer;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashSet;
import java.util.HashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.regex.Pattern;
import org.apache.pdfbox.Loader;
import org.apache.pdfbox.cos.COSStream;
import org.apache.pdfbox.pdmodel.PDPage;
import org.apache.pdfbox.pdmodel.PDResources;
import org.apache.pdfbox.pdmodel.graphics.form.PDFormXObject;
import org.apache.pdfbox.pdmodel.graphics.image.PDImageXObject;
import org.apache.pdfbox.rendering.ImageType;
import org.apache.pdfbox.rendering.PDFRenderer;
import org.apache.pdfbox.text.PDFTextStripper;
import org.apache.pdfbox.text.TextPosition;

public final class DiagnosticoPdf {
  private static final int MAX_PAGINAS = 40;
  private static final long MAX_DECODED_BYTES = 12_000_000;
  private static final long MAX_IMAGE_PIXELS = 12_000_000;
  private static final long MAX_DOCUMENT_PIXELS = 24_000_000;
  private static final int MAX_GLYPHS = 160_000;
  private static final float ESCALA = 1.5f;
  private static final Pattern TUTOR = Pattern.compile("firma\\s+del\\s+docente\\s+o\\s+tutor");
  private static final Pattern DIRECTOR = Pattern.compile("firma\\s+y\\s+sello\\s+del\\s+director");
  private static final List<String> ORDINALES = List.of("primero","segundo","tercero","cuarto","quinto","sexto");

  public record Datos(Integer anio, String dre, String ugel, String institucion, String codigoModular,
                      String nivel, Integer grado, String seccion, String estudiante, String codigoSiagie,
                      String dni, String tutor, String emision, String version) {}
  public record Zona(int pagina, int rotacion, float anchoPagina, float altoPagina,
                     float x, float y, float ancho, float alto, String estado) {}
  public record Resultado(Datos datos, int paginas, List<Zona> tutor, List<Zona> direccion, boolean firmaDigital) {
    public boolean firmasLocalizadas() {
      return !firmaDigital && tutor.size() == 1 && direccion.size() == 1
          && "CANDIDATA".equals(tutor.getFirst().estado()) && "CANDIDATA".equals(direccion.getFirst().estado());
    }
  }

  public Resultado leer(byte[] bytes) throws IOException {
    try (var pdf = Loader.loadPDF(bytes)) {
      if (pdf.isEncrypted() || pdf.getNumberOfPages() < 1 || pdf.getNumberOfPages() > MAX_PAGINAS)
        throw new IOException("PDF fuera de los límites de diagnóstico");
      var presupuesto = new Presupuesto();
      int paginasReales = 0;
      for (PDPage pagina : pdf.getPages()) {
        if (++paginasReales > MAX_PAGINAS) throw complejo();
        var caja = pagina.getCropBox();
        if (!(caja.getWidth() >= 1 && caja.getHeight() >= 1 && caja.getWidth() <= 1500 && caja.getHeight() <= 1500))
          throw complejo();
        try (var contenido = pagina.getContents()) { presupuesto.contar(contenido); }
        presupuesto.recursos(pagina.getResources(),0);
      }
      var extractor = new Posiciones();
      String texto = extractor.getText(pdf).replace('\u00a0',' ').replace('\u202f',' ');
      if (texto.isBlank()) throw new IOException("PDF sin texto extraíble");
      var renderer = new PDFRenderer(pdf);
      renderer.setSubsamplingAllowed(true);
      List<Zona> tutor = new ArrayList<>(), direccion = new ArrayList<>();
      for (int i = 0; i < pdf.getNumberOfPages(); i++) {
        var rotulos = rotulos(extractor.paginas.getOrDefault(i + 1,List.of()));
        if (rotulos.isEmpty()) continue;
        PDPage pagina = pdf.getPage(i);
        var raster = renderer.renderImage(i, ESCALA, ImageType.GRAY);
        for (var r : rotulos) {
          (r.patron() == TUTOR ? tutor : direccion).add(zona(raster, r, i + 1, pagina.getRotation()));
        }
      }
      return new Resultado(datos(texto), pdf.getNumberOfPages(), List.copyOf(tutor),
          List.copyOf(direccion), !pdf.getSignatureDictionaries().isEmpty());
    }
  }

  private static IOException complejo() {
    return new IOException("PDF fuera de los límites de diagnóstico");
  }

  private static final class Presupuesto {
    private final Set<COSStream> vistos = java.util.Collections.newSetFromMap(new java.util.IdentityHashMap<>());
    private final Set<COSStream> activos = java.util.Collections.newSetFromMap(new java.util.IdentityHashMap<>());
    private long bytes, pixeles;
    private int entradas;

    void contar(java.io.InputStream contenido) throws IOException {
      byte[] bloque = new byte[8192];
      for (int n; (n = contenido.read(bloque)) != -1;) {
        bytes += n;
        if (bytes > MAX_DECODED_BYTES) throw complejo();
      }
    }

    void recursos(PDResources recursos, int profundidad) throws IOException {
      if (recursos == null) return;
      if (profundidad > 12) throw complejo();
      for (var nombre : recursos.getXObjectNames()) {
        if (++entradas > 1000) throw complejo();
        var objeto = recursos.getXObject(nombre);
        if (objeto == null) continue;
        var stream = objeto.getCOSObject();
        if (activos.contains(stream)) throw complejo();
        if (!vistos.add(stream)) continue;
        if (objeto instanceof PDImageXObject imagen) {
          long area = (long) imagen.getWidth() * imagen.getHeight();
          if (area < 1 || area > MAX_IMAGE_PIXELS || (pixeles += area) > MAX_DOCUMENT_PIXELS) throw complejo();
        } else if (objeto instanceof PDFormXObject formulario) {
          activos.add(stream);
          try (var contenido = formulario.getContents()) { contar(contenido); }
          recursos(formulario.getResources(), profundidad + 1);
          activos.remove(stream);
        }
      }
    }
  }

  static Datos datos(String texto) {
    String encabezado = texto.substring(0, Math.min(texto.length(), 2400));
    String plano = encabezado.replaceAll("\\s+", " ");
    String dn = campo(plano, "\\bDNI\\s*:\\s*([0-9]{8})(?!\\d)");
    String codigo = campo(plano, "C[oó]digo del estudiante\\s*:\\s*([0-9]{1,24})(?!\\d)");
    String tipo = campo(plano, "Nivel\\s*:\\s*(Primaria|Secundaria)");
    String grado = normalizar(campo(plano, "Grado\\s*:\\s*([\\p{L}0-9]+)"));
    int ordinal = ORDINALES.indexOf(grado) + 1;
    Integer numero = ordinal > 0 ? Integer.valueOf(ordinal) : grado.matches("[1-6]") ? Integer.valueOf(grado) : null;
    String anio = campo(plano, "(?:competencias del estudiante|a[ñn]o(?: escolar| acad[eé]mico)?)\\D{0,20}(20\\d{2})");
    String nombre = campo(plano, "Apellidos y nombres del\\s+(.*?)\\s+C[oó]digo del estudiante");
    String docente = campo(plano, "Apellidos y nombres del docente\\s+(.+?)\\s+(?:o\\s+)?tutor\\s*:");
    if (docente == null)
      docente = campo(texto, "(?m)^\\s*Apellidos y nombres del docente(?:\\s+o tutor)?\\s*:\\s*([^\\r\\n]+)");
    String fecha = campo(texto, "(?m)Fecha de emisi[oó]n\\s*:\\s*([^\\r\\n]+)");
    String version = campo(texto, "(?m)Versi[oó]n del SIAGIE\\s*:\\s*([\\d.]+)");
    return new Datos(anio == null ? null : Integer.valueOf(anio),
        campo(texto, "(?m)\\bDRE\\s*:\\s*(.*?)\\s+UGEL\\s*:"),
        campo(texto, "(?m)\\bUGEL\\s*:\\s*([^\\r\\n]+)"),
        campo(texto, "(?m)Instituci[oó]n educativa\\s*:\\s*([^\\r\\n]+)"),
        campo(plano, "Nivel\\s*:\\s*(?:Primaria|Secundaria)\\s+(?:C[oó]digo\\s+)?([0-9]{6,12}(?:-[0-9]+)?)"),
        tipo == null ? null : tipo.toUpperCase(Locale.ROOT), numero,
        campo(plano, "Secci[oó]n\\s*:\\s*([\\p{L}\\d]{1,6})(?![\\p{L}\\d])"),
        nombreValido(nombre == null ? null : nombre.replaceFirst("(?i)\\s*\\bestudiante\\s*:\\s*", "").strip()),
        codigo, dn, nombreValido(docente), fecha, version);
  }

  private static String nombreValido(String nombre) {
    return nombre != null && nombre.matches("[\\p{L}\\p{M} ,.’'\\-]{3,200}") ? nombre : null;
  }

  private static String campo(String texto, String patron) {
    var m = Pattern.compile(patron, Pattern.CASE_INSENSITIVE | Pattern.UNICODE_CASE).matcher(texto);
    if (!m.find()) return null;
    String valor = m.group(1).strip();
    return valor.isEmpty() || valor.length() > 200 ? null : valor;
  }

  public static String normalizar(String s) {
    return s == null ? "" : Normalizer.normalize(s, Normalizer.Form.NFD).replaceAll("\\p{M}", "")
        .toLowerCase(Locale.ROOT).strip().replaceAll("\\s+", " ");
  }

  private record Rotulo(Pattern patron, float izquierda, float derecha, float base, float altura) {}

  private static final class Posiciones extends PDFTextStripper {
    final Map<Integer,List<TextPosition>> paginas = new HashMap<>();
    private int glifos;

    Posiciones() throws IOException { setSortByPosition(true); }

    @Override protected void processTextPosition(TextPosition posicion) {
      if (++glifos > MAX_GLYPHS) throw new IllegalArgumentException("Límite de texto PDF");
      paginas.computeIfAbsent(getCurrentPageNo(),n -> new ArrayList<>()).add(posicion);
      super.processTextPosition(posicion);
    }
  }

  private static List<Rotulo> rotulos(List<TextPosition> glifos) {
    var orden = glifos.stream().filter(g -> g.getUnicode() != null).sorted(
        Comparator.comparingDouble(TextPosition::getY).thenComparingDouble(TextPosition::getX)).toList();
    List<Rotulo> resultado = new ArrayList<>();
    for (int i = 0; i < orden.size();) {
      int j = i + 1;
      while (j < orden.size() && orden.get(j).getY() - orden.get(i).getY() < 1.5) j++;
      var linea = orden.subList(i, j).stream().sorted(Comparator.comparingDouble(TextPosition::getX)).toList();
      StringBuilder frase = new StringBuilder();
      List<TextPosition> indices = new ArrayList<>();
      TextPosition anterior = null;
      for (var g : linea) {
        if (anterior != null && g.getX() - anterior.getX() - anterior.getWidth() > Math.max(1, g.getWidthOfSpace() * .5)) {
          frase.append(' ');
          indices.add(g);
        }
        String palabra = g.getUnicode().isBlank() ? " " : normalizar(g.getUnicode());
        frase.append(palabra);
        for (int n = 0; n < palabra.length(); n++) indices.add(g);
        anterior = g;
      }
      for (Pattern p : List.of(TUTOR, DIRECTOR)) {
        var m = p.matcher(frase);
        while (m.find()) {
          var a = indices.get(m.start());
          var b = indices.get(m.end() - 1);
          resultado.add(new Rotulo(p, a.getX(), b.getX() + b.getWidth(), a.getY(), a.getHeight()));
        }
      }
      i = j;
    }
    return resultado;
  }

  private static Zona zona(BufferedImage imagen, Rotulo rotulo, int pagina, int rotacion) {
    float anchoPagina = imagen.getWidth() / ESCALA;
    float altoPagina = imagen.getHeight() / ESCALA;
    int centro = Math.round((rotulo.izquierda() + rotulo.derecha()) * ESCALA / 2);
    int inicio = Math.min(imagen.getHeight() - 1, Math.round((rotulo.base() - rotulo.altura()) * ESCALA));
    int limite = Math.max(0, inicio - Math.round(Math.max(12, rotulo.altura() * 4) * ESCALA));
    int anchoMinimo = Math.round((rotulo.derecha() - rotulo.izquierda()) * .8f * ESCALA);
    int izquierda = 0, derecha = 0, yLinea = -1;
    Set<Integer> filas = new HashSet<>();
    if (centro > 0 && centro < imagen.getWidth()) {
      for (int y = inicio; y >= limite; y--) {
        if (!tinta(imagen, centro, y)) continue;
        int a = centro, b = centro;
        while (a > 0 && tinta(imagen, a - 1, y)) a--;
        while (b < imagen.getWidth() - 1 && tinta(imagen, b + 1, y)) b++;
        if (b - a < anchoMinimo || b - a > anchoMinimo * 4) continue;
        filas.add(y);
        if (yLinea < 0) {
          yLinea = y;
          izquierda = a;
          derecha = b;
        }
      }
    }
    if (yLinea < 0) return new Zona(pagina, rotacion, anchoPagina, altoPagina,
        rotulo.izquierda(), rotulo.base(), 0, 0, "LINEA_NO_LOCALIZADA");
    int borde = yLinea;
    while (filas.contains(borde - 1)) borde--;
    final int superior = borde;
    boolean dudosa = filas.stream().anyMatch(y -> y < superior);
    int libre = Math.max(0, borde - 2);
    while (libre > 0 && libre > borde - (derecha - izquierda)
        && filaLibre(imagen, izquierda + 1, derecha, libre - 1)) libre--;
    libre = Math.min(borde, libre + Math.round(3 * ESCALA));
    float alto = (borde - libre) / ESCALA;
    String estado = dudosa ? "LINEAS_AMBIGUAS" : alto < 24 ? "ESPACIO_LIMITADO" : "CANDIDATA";
    return new Zona(pagina, rotacion, anchoPagina, altoPagina, izquierda / ESCALA, libre / ESCALA,
        (derecha - izquierda) / ESCALA, alto, estado);
  }

  private static boolean filaLibre(BufferedImage imagen, int izquierda, int derecha, int y) {
    for (int x = izquierda; x < derecha; x++) if (tinta(imagen, x, y)) return false;
    return true;
  }

  private static boolean tinta(BufferedImage imagen, int x, int y) {
    return imagen.getRaster().getSample(x, y, 0) < 195;
  }
}
