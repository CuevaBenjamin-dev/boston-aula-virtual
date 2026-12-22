package pe.boston.erp.asistencia;

import static org.junit.jupiter.api.Assertions.assertArrayEquals;
import java.nio.charset.StandardCharsets;
import java.util.UUID;
import org.junit.jupiter.api.Test;
import org.testcontainers.containers.GenericContainer;
import org.testcontainers.containers.wait.strategy.Wait;
import org.testcontainers.utility.DockerImageName;

class AdjuntosAsistenciaTest {
  @Test void guardaYLeeBytesEnS3Aislado() {
    try(var s3=new GenericContainer<>(DockerImageName.parse("chrislusf/seaweedfs:4.06"))
        .withCommand("server","-s3","-s3.port=8333","-dir=/data")
        .withEnv("AWS_ACCESS_KEY_ID","prueba-local")
        .withEnv("AWS_SECRET_ACCESS_KEY","clave-prueba-local")
        .withExposedPorts(8333)
        .waitingFor(Wait.forListeningPort())) {
      s3.start();
      var almacenamiento=new AdjuntosAsistencia("http://"+s3.getHost()+":"+s3.getMappedPort(8333),
        "prueba-local","clave-prueba-local");
      byte[] datos="%PDF-1.4\nPrueba binaria\n%%EOF".getBytes(StandardCharsets.UTF_8);
      String clave="asistencia/prueba/"+UUID.randomUUID();
      almacenamiento.guardar(clave,"application/pdf",datos);
      assertArrayEquals(datos,almacenamiento.leer(clave));
      almacenamiento.eliminar(clave);
    }
  }
}
