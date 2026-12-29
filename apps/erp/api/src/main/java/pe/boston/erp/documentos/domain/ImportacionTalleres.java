
package pe.boston.erp.documentos.domain;

import java.io.ByteArrayInputStream;
import java.io.IOException;
import java.io.InputStream;
import java.text.Normalizer;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.zip.ZipInputStream;
import org.apache.poi.ss.usermodel.CellType;
import org.apache.poi.ss.usermodel.DataFormatter;
import org.apache.poi.ss.usermodel.Row;
import org.apache.poi.xssf.usermodel.XSSFWorkbook;

public final class ImportacionTalleres {
  private static final List<String> ENCABEZADOS=List.of("nombre completo","talleres");
  private static final int MAX_FILAS=500;
  public record Fila(int numero,String nombre,List<String> talleres,String error) {}

  private ImportacionTalleres() {}

  public static String clave(String texto) {
    return Normalizer.normalize(texto == null ? "" : texto,Normalizer.Form.NFD)
        .replaceAll("\\p{M}+","").replaceAll("(?U)\\s+"," ").strip().toLowerCase(Locale.ROOT);
  }

  public static List<String> palabrasNombre(String texto) {
    return java.util.Arrays.stream(clave(texto).split("[ ,，]+"))
        .filter(palabra -> !palabra.isEmpty()).sorted().toList();
  }

  /** Ordena sugerencias usando diferencias pequeñas. El resultado nunca identifica a un estudiante. */
  public static int distanciaSugerencia(List<String> entrada,List<String> oficial) {
    var escritas=new ArrayList<String>();
    var registradas=new ArrayList<String>();
    int i=0,j=0,iguales=0;
    while (i<entrada.size() && j<oficial.size()) {
      int orden=entrada.get(i).compareTo(oficial.get(j));
      if (orden<0) escritas.add(entrada.get(i++));
      else if (orden>0) registradas.add(oficial.get(j++));
      else {
        if (entrada.get(i).length()>=3) iguales++;
        i++; j++;
      }
    }
    escritas.addAll(entrada.subList(i,entrada.size()));
    registradas.addAll(oficial.subList(j,oficial.size()));
    int diferencias=escritas.size()+registradas.size();
    if (iguales>=2 && diferencias>0 && diferencias<=2 && (escritas.isEmpty() || registradas.isEmpty()))
      return diferencias;
    if (iguales>=1 && diferencias==2 && escritas.size()==1 && registradas.size()==1
        && variacionMenor(escritas.getFirst(),registradas.getFirst())) return 1;
    if (iguales>=2 && diferencias==3 && !escritas.isEmpty() && !registradas.isEmpty()
        && escritas.stream().anyMatch(a -> registradas.stream().anyMatch(b -> variacionMenor(a,b)))) return 2;
    if (iguales>=2 && escritas.size()==2 && registradas.size()==2
        && (variacionesCompatibles(escritas.get(0),registradas.get(0),escritas.get(1),registradas.get(1))
          || variacionesCompatibles(escritas.get(0),registradas.get(1),escritas.get(1),registradas.get(0))))
      return 2;
    if (iguales>=3 && escritas.size()==1 && registradas.size()==1) return 3;
    return Integer.MAX_VALUE;
  }

  private static boolean variacionMenor(String a,String b) {
    if (Math.min(a.length(),b.length())<3 || Math.abs(a.length()-b.length())>1) return false;
    if (a.length()>b.length()) return variacionMenor(b,a);
    int i=0;
    while (i<a.length() && a.charAt(i)==b.charAt(i)) i++;
    if (a.length()!=b.length()) return a.substring(i).equals(b.substring(i+1));
    if (i==a.length()) return false;
    return a.substring(i+1).equals(b.substring(i+1))
        || (i+1<a.length() && a.charAt(i)==b.charAt(i+1) && a.charAt(i+1)==b.charAt(i)
            && a.substring(i+2).equals(b.substring(i+2)));
  }

  private static boolean variacionesCompatibles(String primera,String primeraOficial,String segunda,String segundaOficial) {
    return (variacionMenor(primera,primeraOficial) && palabraCercana(segunda,segundaOficial))
        || (variacionMenor(segunda,segundaOficial) && palabraCercana(primera,primeraOficial));
  }

  private static boolean palabraCercana(String a,String b) {
    return variacionMenor(a,b) || (Math.min(a.length(),b.length())>=5 && hastaDosEdiciones(a,0,b,0,2));
  }

  private static boolean hastaDosEdiciones(String a,int i,String b,int j,int restantes) {
    if (Math.abs((a.length()-i)-(b.length()-j))>restantes) return false;
    while (i<a.length() && j<b.length() && a.charAt(i)==b.charAt(j)) { i++; j++; }
    if (i==a.length() || j==b.length()) return true;
    if (restantes==0) return false;
    return hastaDosEdiciones(a,i+1,b,j+1,restantes-1)
        || hastaDosEdiciones(a,i+1,b,j,restantes-1)
        || hastaDosEdiciones(a,i,b,j+1,restantes-1);
  }

  public static List<Fila> leer(InputStream archivo) {
    try (var libro=new XSSFWorkbook(new ByteArrayInputStream(contenidoSeguro(archivo)))) {
      if (libro.getNumberOfSheets()!=1) throw new IllegalArgumentException("Usa un Excel con una sola hoja de datos.");
      var hoja=libro.getSheetAt(0);
      if (hoja.getLastRowNum()>MAX_FILAS) throw new IllegalArgumentException("El Excel admite hasta 500 filas de datos.");
      var formato=new DataFormatter(Locale.ROOT);
      var cabecera=hoja.getRow(0);
      if (errorEstructura(cabecera)!=null || !List.of(clave(valor(cabecera,0,formato)),
          clave(valor(cabecera,1,formato))).equals(ENCABEZADOS))
        throw new IllegalArgumentException("El Excel debe tener exactamente dos columnas: Nombre completo y Talleres.");
      var filas=new ArrayList<Fila>();
      int inscripciones=0;
      for (int indice=1;indice<=hoja.getLastRowNum();indice++) {
        var fila=hoja.getRow(indice);
        String nombre=valor(fila,0,formato), lista=valor(fila,1,formato);
        String error=errorEstructura(fila);
        if (error==null && nombre.isBlank() && lista.isBlank()) continue;
        if (lista.length()>1500) {
          filas.add(new Fila(indice+1,nombre,List.of(),"La lista de talleres supera el tamaño admitido."));
          continue;
        }
        var talleres=java.util.Arrays.stream(lista.split(",")).map(String::strip)
            .filter(taller->!clave(taller).isEmpty()).toList();
        inscripciones+=talleres.size();
        if (inscripciones>1000) throw new IllegalArgumentException("El Excel admite hasta 1000 inscripciones de taller.");
        if (error==null && (nombre.length()>420 || palabrasNombre(nombre).isEmpty())) error="Indica el nombre completo.";
        if (error==null && talleres.isEmpty()) error="Indica al menos un taller.";
        filas.add(new Fila(indice+1,nombre,talleres,error));
      }
      if (filas.isEmpty()) throw new IllegalArgumentException("El Excel no contiene datos.");
      return filas;
    } catch (IOException | org.apache.poi.ooxml.POIXMLException | org.apache.poi.openxml4j.exceptions.NotOfficeXmlFileException error) {
      throw new IllegalArgumentException("No se pudo leer el archivo XLSX.");
    }
  }

  private static byte[] contenidoSeguro(InputStream archivo) throws IOException {
    final int maximo=4*1024*1024;
    byte[] datos=archivo.readNBytes(maximo+1);
    if (datos.length>maximo) throw new IllegalArgumentException("El Excel supera 4 MiB.");
    try (var zip=new ZipInputStream(new ByteArrayInputStream(datos))) {
      int entradas=0, total=0;
      byte[] buffer=new byte[8192];
      while (zip.getNextEntry()!=null) {
        if (++entradas>160) throw new IllegalArgumentException("El Excel es demasiado complejo.");
        for (int leido=zip.read(buffer);leido!=-1;leido=zip.read(buffer)) {
          total+=leido;
          if (total>16*1024*1024) throw new IllegalArgumentException("El contenido del Excel supera el límite de lectura.");
        }
      }
      if (entradas==0) throw new IllegalArgumentException("El archivo no es un XLSX válido.");
    }
    return datos;
  }

  private static String valor(Row fila,int indice,DataFormatter formato) {
    var celda=fila==null?null:fila.getCell(indice);
    return celda==null || celda.getCellType()==CellType.FORMULA || celda.getCellType()==CellType.ERROR
        ? "" : formato.formatCellValue(celda).strip();
  }

  private static String errorEstructura(Row fila) {
    if (fila==null) return null;
    for (var celda:fila) {
      if (celda.getColumnIndex()>=ENCABEZADOS.size() && celda.getCellType()!=CellType.BLANK)
        return "La fila contiene datos fuera de las dos columnas permitidas.";
      if (celda.getCellType()==CellType.FORMULA || celda.getCellType()==CellType.ERROR)
        return "Usa valores escritos, sin fórmulas ni errores de Excel.";
    }
    return null;
  }
}
