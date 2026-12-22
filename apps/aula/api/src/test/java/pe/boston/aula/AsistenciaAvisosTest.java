package pe.boston.aula;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

import com.fasterxml.jackson.databind.ObjectMapper;
import org.flywaydb.core.Flyway;
import org.junit.jupiter.api.Test;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.jdbc.datasource.DriverManagerDataSource;
import org.testcontainers.postgresql.PostgreSQLContainer;
import pe.boston.aula.integraciones.ErpCliente;

class AsistenciaAvisosTest {
  @Test void migracionYReintentoConservanReferenciasSinDuplicar() throws Exception {
    try(var postgres=new PostgreSQLContainer("postgres:18.6-alpine")) {
      postgres.start();
      var fuente=new DriverManagerDataSource(postgres.getJdbcUrl(),postgres.getUsername(),postgres.getPassword());
      Flyway.configure().dataSource(fuente).locations("classpath:db/migration").load().migrate();
      var db=new JdbcTemplate(fuente);
      var erp=mock(ErpCliente.class);
      var id="00000000-0000-0000-0000-000000000001";
      var avisos=new ObjectMapper().readTree("""
        [{"clave":"marca:00000000-0000-0000-0000-000000000002:1","tipo":"ESTUDIANTE",
          "destinatario_id":"00000000-0000-0000-0000-000000000001","fecha":"2027-03-02","mensaje":"Falta"},
         {"clave":"salida:00000000-0000-0000-0000-000000000003","tipo":"ESTUDIANTE",
          "destinatario_id":"00000000-0000-0000-0000-000000000001","fecha":"2027-03-02","mensaje":"Salida"}]
        """);
      when(erp.avisos("GET","/avisos")).thenReturn(avisos);
      var distribuidor=new AsistenciaAvisos(erp,db);
      distribuidor.distribuir();distribuidor.distribuir();
      assertEquals(2,db.queryForObject("SELECT count(*) FROM notificaciones_asistencia WHERE destinatario_erp_id=?::uuid",
        Long.class,id));
      assertEquals(1,db.queryForObject("SELECT count(*) FROM notificaciones_asistencia WHERE registro_id=?::uuid",
        Long.class,"00000000-0000-0000-0000-000000000002"));
      assertEquals(1,db.queryForObject("SELECT count(*) FROM notificaciones_asistencia WHERE salida_id=?::uuid",
        Long.class,"00000000-0000-0000-0000-000000000003"));
    }
  }
}
