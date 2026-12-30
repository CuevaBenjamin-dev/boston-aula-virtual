package pe.boston.erp.plataforma;

import static org.junit.jupiter.api.Assertions.assertEquals;

import static org.mockito.ArgumentMatchers.contains;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.header;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.fasterxml.jackson.databind.ObjectMapper;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentMatchers;
import org.springframework.http.MediaType;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.jdbc.core.RowMapper;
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

  @Test void permiteAprobarTrasValidarUnNombreDistintoYConservaElBloqueoDeCuenta() throws Exception {
    var identidad=mock(IntegracionInstitucional.class);
    var db=mock(JdbcTemplate.class);
    var json=new ObjectMapper();
    String dni="00007891", ruta="/"+UUID.randomUUID();
    String rutaErp="/api/erp/v1/administracion/solicitudes-acceso"+ruta;
    UUID persona=UUID.randomUUID();
    String detalle="""
        [{"dni":"%s","nombre":"Elenaa Cruz C","persona":"%s","cuenta":"%s"}]
        """;
    when(identidad.registroFamiliar(ruta,null))
        .thenReturn(json.readTree(detalle.formatted(dni,persona,"EN_RESGUARDO")));
    when(db.query(contains("FROM per_personas"),
        ArgumentMatchers.<RowMapper<SolicitudesAccesoController.Persona>>any(),eq(dni),eq(dni)))
        .thenReturn(List.of(new SolicitudesAccesoController.Persona(persona,"Elena Isabel Cruz Campos")));
    when(db.query(contains("FROM mat_matriculas"),
        ArgumentMatchers.<RowMapper<SolicitudesAccesoController.Matricula>>any(),eq(persona)))
        .thenReturn(List.of(new SolicitudesAccesoController.Matricula(UUID.randomUUID(),2026,"FINALIZADA")));
    when(db.queryForObject(contains("doc_siagie_publicacion_vigente"),eq(Integer.class),eq(persona))).thenReturn(1);
    var decision=Map.of("anio",2026,"aprobar",true,"elegibles",Map.of(dni,persona));
    when(identidad.registroFamiliar(ruta,decision)).thenReturn(json.valueToTree(Map.of(dni,"HABILITADA")));
    var mvc=MockMvcBuilders.standaloneSetup(new SolicitudesAccesoController(identidad,db)).build();
    mvc.perform(get(rutaErp)).andExpect(status().isOk())
        .andExpect(jsonPath("$[0].coincidencia").value("NOMBRE_DISTINTO"))
        .andExpect(jsonPath("$[0].elegible").value(true));
    mvc.perform(put(rutaErp).contentType(MediaType.APPLICATION_JSON).content("""
        {"aprobar":true,"anio":2026}
        """)).andExpect(status().isOk()).andExpect(jsonPath("$."+dni).value("HABILITADA"));
    when(identidad.registroFamiliar(ruta,null))
        .thenReturn(json.readTree(detalle.formatted(dni,persona,"BLOQUEADA")));
    mvc.perform(put(rutaErp).contentType(MediaType.APPLICATION_JSON).content("""
        {"aprobar":true,"anio":2026}
        """)).andExpect(status().isConflict());
    verify(identidad).registroFamiliar(ruta,decision);
  }
}
