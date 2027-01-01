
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

  private static List<String> tokens(String texto) {
    return java.util.Arrays.stream(clave(texto).split("[^\\p{L}\\p{N}]+"))
        .filter(palabra -> !palabra.isEmpty()).toList();
  }

  public static List<String> palabrasNombre(String texto) {
    return tokens(texto).stream().sorted().toList();
  }

  public static boolean varianteMinima(String declarado,String oficial) {
    var entrada=new ArrayList<>(tokens(declarado));
    var registro=new ArrayList<>(tokens(oficial));
    if (entrada.size()!=registro.size() || entrada.isEmpty()) return false;
    entrada.removeIf(registro::remove);
    if (entrada.isEmpty()) return true;
    if (entrada.size()!=1) return false;
    String a=entrada.getFirst(), b=registro.getFirst();
    return Math.min(a.length(),b.length())>=4 && distancia(a,b)==1;
  }

  public record Afinidad(int puntuacion,List<String> evidencias) {}
  private record Palabra(String texto,boolean apellido) {}
  private record Par(int entrada,int oficial,int peso,int ediciones) {}

  /** Pondera coincidencias por palabra y por componente del nombre oficial. Solo genera sugerencias. */
  public static Afinidad comparar(String original,String nombres,String apellidos) {
    var entrada=tokens(original);
    var oficial=new ArrayList<Palabra>();
    tokens(apellidos).forEach(t->oficial.add(new Palabra(t,true)));
    tokens(nombres).forEach(t->oficial.add(new Palabra(t,false)));
    if (entrada.isEmpty() || oficial.isEmpty()) return new Afinidad(0,List.of());

    var pares=new ArrayList<Par>();
    for (int i=0;i<entrada.size();i++) for (int j=0;j<oficial.size();j++) {
      String a=entrada.get(i), b=oficial.get(j).texto();
      if (a.equals(b)) {
        pares.add(new Par(i,j,a.length()>=3?10:2,0));
      } else if (Math.min(a.length(),b.length())>=3 && a.length()<=40 && b.length()<=40) {
        int limite=Math.min(a.length(),b.length())>=5?2:1;
        if (Math.abs(a.length()-b.length())>limite) continue;
        int distancia=distancia(a,b);
        if (distancia<=limite) pares.add(new Par(i,j,distancia==1?7:5,distancia));
      }
    }
    pares.sort(java.util.Comparator.comparingInt(Par::peso).reversed()
        .thenComparing(p->!oficial.get(p.oficial()).apellido()));
    var usadas=new boolean[entrada.size()];
    var vinculadas=new boolean[oficial.size()];
    var evidencias=new ArrayList<String>();
    int apellidosExactos=0,nombresExactos=0,apellidosCercanos=0,nombresCercanos=0,peso=0;
    var diferencias=new ArrayList<String>();
    for (var par:pares) {
      if (usadas[par.entrada()] || vinculadas[par.oficial()]) continue;
      usadas[par.entrada()]=true;
      vinculadas[par.oficial()]=true;
      peso+=par.peso();
      var palabra=oficial.get(par.oficial());
      if (par.ediciones()==0 && palabra.texto().length()>=3) {
        if (palabra.apellido()) apellidosExactos++; else nombresExactos++;
      } else if (par.ediciones()>0) {
        if (palabra.apellido()) apellidosCercanos++; else nombresCercanos++;
        diferencias.add(entrada.get(par.entrada())+" → "+palabra.texto()
            +" ("+par.ediciones()+(par.ediciones()==1?" edición)":" ediciones)"));
      }
    }
    int exactas=apellidosExactos+nombresExactos;
    int nombresVinculados=nombresExactos+nombresCercanos;
    int apellidosVinculados=apellidosExactos+apellidosCercanos;
    // Dos palabras sustanciales exactas, al menos una de cada componente o dos apellidos
    // con apoyo en un prenombre. Un nombre común o dos apellidos solos no bastan.
    boolean evidencia=exactas>=2 && apellidosVinculados>=1 && nombresVinculados>=1
        && (apellidosVinculados>=2 || nombresVinculados>=2);
    if (apellidosExactos>0) evidencias.add(apellidosExactos+" coincidencias exactas en palabras de apellidos");
    if (nombresExactos>0) evidencias.add(nombresExactos+" coincidencias exactas en palabras de nombres");
    if (!diferencias.isEmpty()) evidencias.add("Diferencias de escritura: "+String.join(", ",diferencias));
    var omitidas=new ArrayList<String>();
    var adicionales=new ArrayList<String>();
    for (int k=0;k<oficial.size();k++) if (!vinculadas[k]) omitidas.add(oficial.get(k).texto());
    for (int k=0;k<entrada.size();k++) if (!usadas[k]) adicionales.add(entrada.get(k));
    if (!omitidas.isEmpty()) evidencias.add("Solo en ERP: "+String.join(", ",omitidas));
    if (!adicionales.isEmpty()) evidencias.add("Solo en Excel: "+String.join(", ",adicionales));
    if (omiteOrden(entrada,tokens(nombres+" "+apellidos))) evidencias.add("El orden de las palabras es diferente.");
    int cobertura=20*peso/(entrada.size()+oficial.size());
    return new Afinidad(evidencia && adicionales.size()<=2 && cobertura>=42
        ? cobertura+4*apellidosExactos+2*nombresExactos : 0,List.copyOf(evidencias));
  }

  private static boolean omiteOrden(List<String> a,List<String> b) {
    var comun=new ArrayList<>(b);
    var orden=new ArrayList<String>();
    for (String palabra:a) if (comun.remove(palabra)) orden.add(palabra);
    var pendientes=new ArrayList<>(orden);
    return !orden.equals(b.stream().filter(pendientes::remove).toList());
  }

  private static int distancia(String a,String b) {
    int[][] d=new int[a.length()+1][b.length()+1];
    for (int i=0;i<=a.length();i++) d[i][0]=i;
    for (int j=0;j<=b.length();j++) d[0][j]=j;
    for (int i=1;i<=a.length();i++) for (int j=1;j<=b.length();j++) {
      char x=a.charAt(i-1), y=b.charAt(j-1);
      d[i][j]=Math.min(Math.min(d[i-1][j]+1,d[i][j-1]+1),d[i-1][j-1]+(x==y?0:1));
      if (i>1 && j>1 && x==b.charAt(j-2) && a.charAt(i-2)==y) d[i][j]=Math.min(d[i][j],d[i-2][j-2]+1);
    }
    return d[a.length()][b.length()];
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
