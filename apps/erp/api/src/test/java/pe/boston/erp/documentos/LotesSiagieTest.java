package pe.boston.erp.documentos;

import static org.junit.jupiter.api.Assertions.*;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.*;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.*;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.*;

import java.util.List;
import java.util.UUID;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.http.MediaType;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.test.context.DynamicPropertyRegistry;
import org.springframework.test.context.DynamicPropertySource;
import org.springframework.test.web.servlet.MockMvc;
import org.testcontainers.containers.GenericContainer;
import org.testcontainers.containers.wait.strategy.Wait;
import org.testcontainers.postgresql.PostgreSQLContainer;
import org.testcontainers.utility.DockerImageName;
import pe.boston.erp.documentos.application.LotesSiagie;
import tools.jackson.databind.ObjectMapper;

@SpringBootTest(properties={"bbs.documentos.siagie.worker=false","spring.task.scheduling.enabled=false"})
@AutoConfigureMockMvc
class LotesSiagieTest {
  private static final String API = "/api/erp/v1/documentos/siagie/lotes";
  private static final PostgreSQLContainer DB = new PostgreSQLContainer("postgres:18.6-alpine");
  private static final GenericContainer<?> S3 = new GenericContainer<>(DockerImageName.parse("chrislusf/seaweedfs:4.06"))
      .withCommand("server","-s3","-s3.port=8333","-dir=/data")
      .withEnv("AWS_ACCESS_KEY_ID","prueba-s3").withEnv("AWS_SECRET_ACCESS_KEY","prueba-local-s3")
      .withExposedPorts(8333).waitingFor(Wait.forListeningPort());

  @DynamicPropertySource static void entorno(DynamicPropertyRegistry r) {
    DB.start();
    S3.start();
    r.add("spring.datasource.url",DB::getJdbcUrl);
    r.add("spring.datasource.username",DB::getUsername);
    r.add("spring.datasource.password",DB::getPassword);
    r.add("BOSTON_S3_ENDPOINT",() -> "http://"+S3.getHost()+":"+S3.getMappedPort(8333));
    r.add("BOSTON_S3_ACCESS_KEY",() -> "prueba-s3");
    r.add("BOSTON_S3_SECRET_KEY",() -> "prueba-local-s3");
    r.add("spring.security.oauth2.client.registration.boston-erp.client-secret",() -> "prueba-local");
  }

  @Autowired MockMvc mvc;
  @Autowired JdbcTemplate db;
  @Autowired LotesSiagie lotes;
  @Autowired ObjectMapper json;

  @Test void mideLoteAutenticadoDeCincuentaConErroresIndependientes() throws Exception {
    var antes = conteos();
    String respuesta = mvc.perform(post(API).with(usuario("medicion","DIRECCION")).with(csrf())
        .contentType(MediaType.APPLICATION_JSON).content("{\"cantidad\":50}"))
        .andExpect(status().isCreated()).andReturn().getResponse().getContentAsString();
    UUID id = UUID.fromString(json.readTree(respuesta).path("id").asText());
    byte[] original = DiagnosticoPdfTest.ficticio();
    byte[][] cargas = new byte[50][];
    for (int i = 0; i < 46; i++) {
      try (var pdf = org.apache.pdfbox.Loader.loadPDF(original); var out = new java.io.ByteArrayOutputStream()) {
        pdf.getDocumentInformation().setSubject("Sintético "+i);
        pdf.save(out);
        cargas[i] = out.toByteArray();
      }
    }
    cargas[46] = cargas[0];
    cargas[47] = "%PDF-1.7 dañado".getBytes(java.nio.charset.StandardCharsets.UTF_8);
    cargas[48] = fueraDeLimite(41,595);
    cargas[49] = fueraDeLimite(1,1600);
    long inicioCarga = System.nanoTime();
    for (int i = 0; i < cargas.length; i++) {
      mvc.perform(put(API+"/"+id+"/archivos/"+(i+1)).with(usuario("medicion","DIRECCION")).with(csrf())
          .contentType(MediaType.APPLICATION_OCTET_STREAM).content(cargas[i])).andExpect(status().isNoContent());
    }
    long cargaMs = (System.nanoTime()-inicioCarga)/1_000_000;
    mvc.perform(post(API+"/"+id+"/diagnosticar").with(usuario("medicion","DIRECCION")).with(csrf()))
        .andExpect(status().isAccepted());
    mvc.perform(get(API+"/activo").with(usuario("medicion","DIRECCION")))
        .andExpect(status().isOk()).andExpect(jsonPath("$.id").value(id.toString()));
    mvc.perform(get(API+"/"+id).with(usuario("ajeno","COORDINACION"))).andExpect(status().isNotFound());
    mvc.perform(get(API+"/"+id).with(usuario("alumno","ESTUDIANTE"))).andExpect(status().isForbidden());
    var memoria = java.lang.management.ManagementFactory.getMemoryMXBean();
    var cpu = (com.sun.management.OperatingSystemMXBean) java.lang.management.ManagementFactory.getOperatingSystemMXBean();
    long baseHeap = memoria.getHeapMemoryUsage().getUsed(), picoHeap = baseHeap;
    long baseCpu = cpu.getProcessCpuTime(), inicio = System.nanoTime();
    for (int i = 0; i < 50; i++) {
      assertTrue(lotes.procesarUno());
      picoHeap = Math.max(picoHeap,memoria.getHeapMemoryUsage().getUsed());
    }
    long procesoMs = (System.nanoTime()-inicio)/1_000_000;
    long cpuMs = (cpu.getProcessCpuTime()-baseCpu)/1_000_000;
    mvc.perform(get(API+"/"+id).with(usuario("medicion","DIRECCION")))
        .andExpect(status().isOk()).andExpect(jsonPath("$.estado").value("TERMINADO"))
        .andExpect(jsonPath("$.terminados").value(50))
        .andExpect(jsonPath("$.archivos[46].estado").value("DUPLICADO"))
        .andExpect(jsonPath("$.archivos[47].estado").value("ERROR"))
        .andExpect(jsonPath("$.archivos[48].estado").value("ERROR"))
        .andExpect(jsonPath("$.archivos[49].estado").value("ERROR"));
    assertEquals(46,lotes.consultar("medicion",id).archivos().stream().filter(a -> a.estado().equals("REVISION")).count());
    assertEquals(antes,conteos());
    System.out.printf(java.util.Locale.ROOT,
        "SIAGIE_50 archivos=50 bytes=%d carga_ms=%d proceso_ms=%d cpu_jvm_ms=%d heap_base_mib=%.1f heap_pico_muestreado_mib=%.1f%n",
        java.util.Arrays.stream(cargas).mapToLong(a -> a.length).sum(),cargaMs,procesoMs,cpuMs,
        baseHeap/1048576.0,picoHeap/1048576.0);
  }

  private static byte[] fueraDeLimite(int paginas, int ancho) throws Exception {
    try (var pdf = new org.apache.pdfbox.pdmodel.PDDocument(); var out = new java.io.ByteArrayOutputStream()) {
      for (int i = 0; i < paginas; i++) pdf.addPage(new org.apache.pdfbox.pdmodel.PDPage(
          new org.apache.pdfbox.pdmodel.common.PDRectangle(ancho,842)));
      pdf.save(out);
      return out.toByteArray();
    }
  }

  @Test void procesaConS3AisladoConPermisosYNoMutaExpedientes() throws Exception {
    var antes = conteos();
    mvc.perform(post(API).with(csrf()).contentType(MediaType.APPLICATION_JSON).content("{\"cantidad\":1}"))
        .andExpect(status().isUnauthorized());
    mvc.perform(post(API).with(usuario("docente","DOCENTE")).with(csrf()).contentType(MediaType.APPLICATION_JSON)
        .content("{\"cantidad\":1}")).andExpect(status().isForbidden());
    mvc.perform(post(API).with(usuario("coord","COORDINACION")).contentType(MediaType.APPLICATION_JSON)
        .content("{\"cantidad\":1}")).andExpect(status().isForbidden());
    mvc.perform(post(API).with(usuario("coord","COORDINACION")).with(csrf()).contentType(MediaType.APPLICATION_JSON)
        .content("{\"cantidad\":51}")).andExpect(status().isBadRequest());
    UUID maximo = lotes.crear("coord",50).id();
    assertEquals(50,lotes.consultar("coord",maximo).archivos().size());
    db.update("UPDATE doc_lotes_siagie SET actualizado_en=now()-interval '2 hours' WHERE id=?",maximo);

    String respuesta = mvc.perform(post(API).with(usuario("coord","COORDINACION")).with(csrf())
        .contentType(MediaType.APPLICATION_JSON).content("{\"cantidad\":4}"))
        .andExpect(status().isCreated()).andExpect(header().string("Cache-Control","no-store"))
        .andReturn().getResponse().getContentAsString();
    UUID id = UUID.fromString(json.readTree(respuesta).path("id").asText());
    mvc.perform(get(API+"/"+id).with(usuario("otro","DIRECCION"))).andExpect(status().isNotFound());
    mvc.perform(post(API+"/"+id+"/diagnosticar").with(usuario("coord","COORDINACION")).with(csrf()))
        .andExpect(status().isConflict());

    byte[] correcto = DiagnosticoPdfTest.ficticio();
    byte[][] cargas = {correcto,correcto,"carga invalida".getBytes(),"%PDF-1.7 dañado".getBytes()};
    for (int i=0;i<cargas.length;i++) {
      mvc.perform(put(API+"/"+id+"/archivos/"+(i+1)).with(usuario("coord","COORDINACION")).with(csrf())
          .contentType(MediaType.APPLICATION_OCTET_STREAM).content(cargas[i])).andExpect(status().isNoContent());
    }
    mvc.perform(post(API+"/"+id+"/diagnosticar").with(usuario("coord","COORDINACION")).with(csrf()))
        .andExpect(status().isAccepted());
    mvc.perform(post(API).with(usuario("otro","DIRECCION")).with(csrf()).contentType(MediaType.APPLICATION_JSON)
        .content("{\"cantidad\":1}")).andExpect(status().isConflict());
    db.update("""
        UPDATE doc_archivos_siagie SET estado='PROCESANDO',ejecucion=?,intentos=1,
          actualizado_en=now()-interval '11 minutes' WHERE lote_id=? AND posicion=1
        """,UUID.randomUUID(),id);
    for (int i=0;i<3;i++) assertTrue(lotes.procesarUno());
    assertFalse(lotes.procesarUno());
    var lote = lotes.consultar("coord",id);
    assertEquals("TERMINADO",lote.estado());
    assertEquals(4,lote.terminados());
    assertEquals(List.of("REVISION","DUPLICADO","ERROR","ERROR"),lote.archivos().stream().map(LotesSiagie.Archivo::estado).toList());
    assertEquals("FALTANTE",lote.archivos().getFirst().diagnostico().at("/conciliacion/estudiante/estado").asText());
    assertEquals(antes,conteos());
    assertEquals(2,db.queryForObject("SELECT intentos FROM doc_archivos_siagie WHERE lote_id=? AND posicion=1",Integer.class,id));
    assertTrue(lotes.recientes("otro").isEmpty());
    assertNotNull(lotes.crear("coord",1).id());
  }

  private List<Long> conteos() {
    return List.of("per_personas","per_condiciones","mat_matriculas","ofe_secciones",
        "ofe_asignaturas","asi_asignaciones","ast_registros","erp_solicitudes_externas")
        .stream().map(tabla -> db.queryForObject("SELECT count(*) FROM "+tabla,Long.class)).toList();
  }

  private static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.OidcLoginRequestPostProcessor usuario(String sub,String rol) {
    return oidcLogin().idToken(t -> t.subject(sub).claim("tipo",rol));
  }
}
