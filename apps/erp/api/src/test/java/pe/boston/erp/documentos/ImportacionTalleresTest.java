package pe.boston.erp.documentos;

import static org.junit.jupiter.api.Assertions.*;

import org.junit.jupiter.api.Test;
import pe.boston.erp.documentos.domain.ImportacionTalleres;

class ImportacionTalleresTest {
  @Test void normalizaPuntuacionYOrdenSinPerderPalabrasRepetidas() {
    assertEquals(ImportacionTalleres.palabrasNombre("Ana Ana Luz Salas-Ponce"),
        ImportacionTalleres.palabrasNombre("Ponce, Luz ÁNA · Salas Ana"));
    assertNotEquals(ImportacionTalleres.palabrasNombre("Ana Ana Luz Salas Ponce"),
        ImportacionTalleres.palabrasNombre("Ana Luz Salas Ponce"));
  }

  @Test void ponderaCoberturaCompuestosYPrefijosSinSugerirSoloPorApellidosComunes() {
    for (String escrito : java.util.List.of("Salaz Ponce, María Elna", "Ponce Salas, María", "Salas Ponce, Maria Elenas")) {
      var candidato=ImportacionTalleres.comparar(escrito,"María Elena Luz","Salas Ponce");
      assertTrue(candidato.puntuacion()>0,escrito);
      assertFalse(candidato.evidencias().isEmpty());
    }
    assertEquals(0,ImportacionTalleres.comparar("Salas Ponce, Tomas","María Elena","Salas Ponce").puntuacion());
    assertEquals(0,ImportacionTalleres.comparar("María Elena, Ficticia","María Elena Luz","Salas Ponce").puntuacion());
  }
}
