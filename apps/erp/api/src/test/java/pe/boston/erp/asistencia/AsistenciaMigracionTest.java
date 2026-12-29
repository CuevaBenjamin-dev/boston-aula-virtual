package pe.boston.erp.asistencia;

import static org.junit.jupiter.api.Assertions.*;
import java.util.UUID;
import org.flywaydb.core.Flyway;
import org.flywaydb.core.api.MigrationVersion;
import org.junit.jupiter.api.Test;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.jdbc.datasource.DriverManagerDataSource;
import org.springframework.jdbc.datasource.DataSourceTransactionManager;
import org.springframework.transaction.support.TransactionTemplate;
import org.testcontainers.postgresql.PostgreSQLContainer;

class AsistenciaMigracionTest {
  @Test void actualizaV17ConHechosYAdjuntosExistentesSinPerderlos() {
    try (var postgres=new PostgreSQLContainer("postgres:18.6-alpine")) {
      postgres.start();
      var origen=new DriverManagerDataSource(postgres.getJdbcUrl(),postgres.getUsername(),postgres.getPassword());
      Flyway.configure().dataSource(origen).locations("classpath:db/migration")
        .target(MigrationVersion.fromVersion("17")).load().migrate();
      var db=new JdbcTemplate(origen);
      UUID seccion=UUID.randomUUID(),persona=UUID.randomUUID(),matricula=UUID.randomUUID();
      UUID registro=UUID.randomUUID(),justificacion=UUID.randomUUID(),adjunto=UUID.randomUUID();
      new TransactionTemplate(new DataSourceTransactionManager(origen)).executeWithoutResult(estado->{
      db.update("INSERT INTO ofe_anios(anio,actor_sub) VALUES(2027,'test')");
      db.update("INSERT INTO ast_calendarios(anio,inicio,fin,dias_semana,habilitado_desde) VALUES(2027,'2027-03-01','2027-12-15',ARRAY[1,2,3,4,5],'2027-03-01')");
      db.update("INSERT INTO ofe_secciones(id,anio,nivel,grado,nombre) VALUES(?,2027,'PRIMARIA',3,'A')",seccion);
      db.update("INSERT INTO per_personas(id,nombres,apellidos,fecha_nacimiento,sexo,nacionalidad,direccion,telefono) VALUES(?,'Ana','Prueba','2015-01-01','X','PE','Prueba','999999999')",persona);
      db.update("INSERT INTO per_condiciones(id,persona_id,tipo) VALUES(gen_random_uuid(),?,'ESTUDIANTE')",persona);
      db.update("INSERT INTO per_documentos(id,persona_id,tipo_codigo,pais_emisor,numero,numero_normalizado,principal) VALUES(gen_random_uuid(),?,'DNI','PE','00000002','00000002',true)",persona);
      db.update("INSERT INTO mat_matriculas(id,persona_id,anio,seccion_id,estado,creado_por,confirmado_en) VALUES(?,?,2027,?,'VIGENTE','test',now())",matricula,persona,seccion);
      db.update("INSERT INTO ast_jornadas(seccion_id,fecha) VALUES(?,'2027-03-02')",seccion);
      db.update("INSERT INTO ast_borradores(seccion_id,fecha,persona_id,marca,actor_sub) VALUES(?,'2027-03-02',?,'FALTA','docente')",seccion,persona);
      db.update("INSERT INTO ast_registros(id,persona_id,matricula_id,seccion_id,fecha,marca,origen,actor_sub) VALUES(?,?,?,?,'2027-03-02','FALTA','HUMANO','docente')",registro,persona,matricula,seccion);
      db.update("INSERT INTO ast_justificaciones(id,registro_id,estudiante_id,marca_origen,estado,motivo) VALUES(?,?,?,'FALTA','APROBADA','Prueba')",justificacion,registro,persona);
      db.update("INSERT INTO ast_adjuntos(id,justificacion_id,nombre,tipo,objeto_key,tamano) VALUES(?,?,'sustento.pdf','application/pdf','prueba/sustento',123)",adjunto,justificacion);
      db.update("INSERT INTO ast_excepciones(id,fecha,lectivo,motivo,actor_sub) VALUES(gen_random_uuid(),'2027-03-03',false,'Suspensión','coord')");
      });

      var flyway=Flyway.configure().dataSource(origen).locations("classpath:db/migration")
        .target(MigrationVersion.fromVersion("20")).load();
      assertEquals(3,flyway.migrate().migrationsExecuted);
      flyway.validate();
      assertEquals(20,db.queryForObject("SELECT max(version::integer) FROM flyway_schema_history",Integer.class));
      assertEquals("docente",db.queryForObject("SELECT actor_sub FROM ast_borradores WHERE persona_id=?",String.class,persona));
      assertEquals("FALTA",db.queryForObject("SELECT marca FROM ast_registros WHERE id=?",String.class,registro));
      assertEquals("APROBADA",db.queryForObject("SELECT estado FROM ast_justificaciones WHERE id=?",String.class,justificacion));
      assertEquals(123L,db.queryForObject("SELECT tamano FROM ast_adjuntos WHERE id=?",Long.class,adjunto));
      assertNotNull(db.queryForObject("SELECT orden FROM ast_excepciones WHERE fecha='2027-03-03'",Long.class));
      assertEquals(1,db.queryForObject("SELECT count(*) FROM ast_excepcion_decisiones WHERE fecha='2027-03-03' AND motivo='Suspensión' AND actor_sub='coord'",Long.class));
      db.update("INSERT INTO ast_borradores(seccion_id,fecha,persona_id,marca,actor_sub) VALUES(?,'2027-03-02',?,'PRESENTE','coordinacion')",seccion,persona);
      assertEquals(2,db.queryForObject("SELECT count(*) FROM ast_borradores WHERE persona_id=?",Long.class,persona));
      db.update("UPDATE ast_adjuntos SET tamano=5000000 WHERE id=?",adjunto);
      assertEquals(5_000_000L,db.queryForObject("SELECT tamano FROM ast_adjuntos WHERE id=?",Long.class,adjunto));

      var certificados=Flyway.configure().dataSource(origen).locations("classpath:db/migration")
        .target(MigrationVersion.fromVersion("23")).load();
      assertEquals(3,certificados.migrate().migrationsExecuted);
      certificados.validate();
      assertEquals(23,db.queryForObject("SELECT max(version::integer) FROM flyway_schema_history",Integer.class));
      assertEquals("FALTA",db.queryForObject("SELECT marca FROM ast_registros WHERE id=?",String.class,registro));
      assertEquals(5_000_000L,db.queryForObject("SELECT tamano FROM ast_adjuntos WHERE id=?",Long.class,adjunto));
      assertEquals(2,db.queryForObject("SELECT count(*) FROM ast_borradores WHERE persona_id=?",Long.class,persona));
    }
  }
}
