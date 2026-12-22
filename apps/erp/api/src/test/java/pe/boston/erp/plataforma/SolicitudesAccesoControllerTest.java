package pe.boston.erp.plataforma;

import static org.junit.jupiter.api.Assertions.assertEquals;

import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.header;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.fasterxml.jackson.databind.ObjectMapper;
import org.junit.jupiter.api.Test;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.test.web.servlet.setup.MockMvcBuilders;

class SolicitudesAccesoControllerTest {
  @Test void distingueNombresAbreviadosDeNombresDistintos() {
    assertEquals("NOMBRE_ABREVIADO",SolicitudesAccesoController.coincidenciaNombre("Maria Diaz","María Isabel Díaz Pérez"));
    assertEquals("NOMBRE_DISTINTO",SolicitudesAccesoController.coincidenciaNombre("María León","María Isabel Díaz Pérez"));
    assertEquals("NOMBRE_DISTINTO",SolicitudesAccesoController.coincidenciaNombre("María María","María Isabel Díaz Pérez"));
    assertEquals("COINCIDE",SolicitudesAccesoController.coincidenciaNombre("Díaz María","Maria Diaz"));
  }
  @Test void devuelveElConteoDeIdentidadComoJsonPrivado() throws Exception {
    var identidad=mock(IntegracionInstitucional.class);
    when(identidad.registroFamiliar("?pagina=0",null))
        .thenReturn(new ObjectMapper().readTree("{\"total\":3,\"solicitudes\":[]}"));
    var mvc=MockMvcBuilders.standaloneSetup(new SolicitudesAccesoController(identidad,mock(JdbcTemplate.class))).build();
    mvc.perform(get("/api/erp/v1/administracion/solicitudes-acceso"))
        .andExpect(status().isOk())
        .andExpect(header().string("Cache-Control","no-store"))
        .andExpect(jsonPath("$.total").value(3))
        .andExpect(jsonPath("$.solicitudes").isArray());
  }
}
