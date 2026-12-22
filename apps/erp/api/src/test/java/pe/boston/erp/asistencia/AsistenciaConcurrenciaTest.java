package pe.boston.erp.asistencia;

import static org.junit.jupiter.api.Assertions.*;
import java.time.Clock;
import java.time.Instant;
import java.time.LocalDate;
import java.util.List;
import java.util.UUID;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.Executors;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.TimeoutException;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.test.context.TestConfiguration;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Import;
import org.springframework.context.annotation.Primary;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.test.context.DynamicPropertyRegistry;
import org.springframework.test.context.DynamicPropertySource;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.support.TransactionTemplate;
import org.testcontainers.postgresql.PostgreSQLContainer;

@SpringBootTest(properties="spring.task.scheduling.enabled=false")
@Import(AsistenciaConcurrenciaTest.Reloj.class)
class AsistenciaConcurrenciaTest {
  static final PostgreSQLContainer postgres=new PostgreSQLContainer("postgres:18.6-alpine");
  static { postgres.start(); }
  @DynamicPropertySource static void db(DynamicPropertyRegistry r) {
    r.add("spring.datasource.url",postgres::getJdbcUrl);
    r.add("spring.datasource.username",postgres::getUsername);
    r.add("spring.datasource.password",postgres::getPassword);
    r.add("spring.security.oauth2.client.registration.boston-erp.client-secret",()->"test-local");
  }
  @TestConfiguration static class Reloj {
    @Bean @Primary Clock fijo(){return Clock.fixed(Instant.parse("2027-03-03T16:00:00Z"),AsistenciaService.LIMA);}
  }
  @Autowired JdbcTemplate db;
  @Autowired AsistenciaService ast;
  @Autowired PlatformTransactionManager transacciones;

  @Test void dosOperadoresPublicanEnTransaccionesSeparadasSinDuplicarHecho() throws Exception {
    UUID seccion=UUID.randomUUID(),persona=UUID.randomUUID();
    LocalDate dia=LocalDate.of(2027,3,2);
    new TransactionTemplate(transacciones).execute(s->{
      db.update("INSERT INTO ofe_anios(anio,actor_sub) VALUES(2027,'test')");
      db.update("INSERT INTO ast_calendarios(anio,inicio,fin,dias_semana,habilitado_desde) VALUES(2027,'2027-03-01','2027-12-15',ARRAY[1,2,3,4,5],'2027-03-01')");
      db.update("INSERT INTO ofe_secciones(id,anio,nivel,grado,nombre) VALUES(?,2027,'PRIMARIA',3,'A')",seccion);
      db.update("INSERT INTO per_personas(id,nombres,apellidos,fecha_nacimiento,sexo,nacionalidad,direccion,telefono) VALUES(?,'Ana','Prueba','2015-01-01','X','PE','Prueba','999999999')",persona);
      db.update("INSERT INTO per_condiciones(id,persona_id,tipo) VALUES(gen_random_uuid(),?,'ESTUDIANTE')",persona);
      db.update("INSERT INTO per_documentos(id,persona_id,tipo_codigo,pais_emisor,numero,numero_normalizado,principal) VALUES(gen_random_uuid(),?,'DNI','PE','00000001','00000001',true)",persona);
      db.update("INSERT INTO mat_matriculas(id,persona_id,anio,seccion_id,estado,creado_por,confirmado_en) VALUES(gen_random_uuid(),?,2027,?,'VIGENTE','test',now())",persona,seccion);
      return null;
    });
    var primero=new AsistenciaService.Actor("coord","COORDINACION",null);
    var segundo=new AsistenciaService.Actor("direccion","DIRECCION",null);
    ast.avance(primero,seccion,dia,new AsistenciaService.Lote(0,"concurrente-a",
      List.of(new AsistenciaService.Marca(persona,"PRESENTE"))));
    ast.avance(segundo,seccion,dia,new AsistenciaService.Lote(0,"concurrente-b",
      List.of(new AsistenciaService.Marca(persona,"FALTA"))));
    assertEquals(2,db.queryForObject("SELECT count(*) FROM ast_borradores WHERE persona_id=? AND fecha=?",Long.class,persona,dia));
    int version=ast.jornada(seccion,dia,false).version();
    var salida=new CountDownLatch(1);
    boolean exitoA;
    try(var ejecutor=Executors.newFixedThreadPool(2)) {
      var a=ejecutor.submit(()->{salida.await();return publicar(primero,seccion,dia,version,"publicar-a");});
      var b=ejecutor.submit(()->{salida.await();return publicar(segundo,seccion,dia,version,"publicar-b");});
      salida.countDown();
      exitoA=a.get(15,TimeUnit.SECONDS);
      boolean exitoB=b.get(15,TimeUnit.SECONDS);
      assertNotEquals(exitoA,exitoB);
    }
    assertEquals(1,db.queryForObject("SELECT count(*) FROM ast_registros WHERE persona_id=? AND fecha=? AND valido",Long.class,persona,dia));
    assertEquals(1,db.queryForObject("SELECT count(*) FROM ast_borradores WHERE persona_id=? AND fecha=?",Long.class,persona,dia));

    var pendiente=exitoA?segundo:primero;
    var base=ast.calendario(2027);
    var sinMartes=new AsistenciaService.Calendario(2027,base.inicio(),base.fin(),List.of(1,3,4,5),null,null,0);
    int versionJornada=ast.jornada(seccion,dia,false).version();
    var calendarioBloqueado=new CountDownLatch(1);
    var permitirCambio=new CountDownLatch(1);
    var publicacionIniciada=new CountDownLatch(1);
    try(var ejecutor=Executors.newFixedThreadPool(2)) {
      var cambio=ejecutor.submit(()->new TransactionTemplate(transacciones).execute(s->{
        db.queryForObject("SELECT version FROM ast_calendarios WHERE anio=2027 FOR UPDATE",Integer.class);
        calendarioBloqueado.countDown();
        try { if(!permitirCambio.await(10,TimeUnit.SECONDS)) throw new IllegalStateException("Cambio no liberado"); }
        catch(InterruptedException e) { Thread.currentThread().interrupt();throw new IllegalStateException(e); }
        ast.actualizarCalendario(primero,sinMartes,base.version(),1,"Suspensión de prueba");
        return true;
      }));
      try {
        assertTrue(calendarioBloqueado.await(10,TimeUnit.SECONDS));
        var publicacion=ejecutor.submit(()->{
          publicacionIniciada.countDown();
          return publicar(pendiente,seccion,dia,versionJornada,"publicar-tras-calendario");
        });
        assertTrue(publicacionIniciada.await(10,TimeUnit.SECONDS));
        assertThrows(TimeoutException.class,()->publicacion.get(200,TimeUnit.MILLISECONDS));
        permitirCambio.countDown();
        assertTrue(cambio.get(15,TimeUnit.SECONDS));
        assertFalse(publicacion.get(15,TimeUnit.SECONDS));
      } finally { permitirCambio.countDown(); }
    }
    assertEquals(0,db.queryForObject("SELECT count(*) FROM ast_registros WHERE persona_id=? AND fecha=? AND valido",Long.class,persona,dia));
    assertEquals(0,db.queryForObject("SELECT count(*) FROM ast_borradores WHERE persona_id=? AND fecha=?",Long.class,persona,dia));
  }

  private boolean publicar(AsistenciaService.Actor actor,UUID seccion,LocalDate dia,int version,String clave) {
    try {
      ast.publicar(actor,seccion,dia,version,clave,false,"Regularización de prueba");
      return true;
    } catch(AsistenciaService.Conflicto e) {
      return false;
    }
  }
}
