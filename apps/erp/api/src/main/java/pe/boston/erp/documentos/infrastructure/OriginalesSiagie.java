package pe.boston.erp.documentos.infrastructure;

import java.io.IOException;
import java.net.URI;
import java.time.Duration;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Component;
import software.amazon.awssdk.auth.credentials.AwsBasicCredentials;
import software.amazon.awssdk.auth.credentials.StaticCredentialsProvider;
import software.amazon.awssdk.core.sync.RequestBody;
import software.amazon.awssdk.core.exception.SdkClientException;
import software.amazon.awssdk.regions.Region;
import software.amazon.awssdk.services.s3.S3Client;
import software.amazon.awssdk.services.s3.model.S3Exception;

@Component
public class OriginalesSiagie {
  private static final String BUCKET = "erp-documentos-privados";
  private final S3Client s3;
  private boolean preparado;

  public OriginalesSiagie(@Value("${BOSTON_S3_ENDPOINT:http://localhost:8333}") String endpoint,
      @Value("${BOSTON_S3_ACCESS_KEY:}") String access,
      @Value("${BOSTON_S3_SECRET_KEY:}") String secret) {
    s3 = access.isBlank() || secret.isBlank() ? null : S3Client.builder()
        .endpointOverride(URI.create(endpoint)).region(Region.US_EAST_1)
        .credentialsProvider(StaticCredentialsProvider.create(AwsBasicCredentials.create(access, secret)))
        .forcePathStyle(true).overrideConfiguration(c -> c.apiCallTimeout(Duration.ofSeconds(30))).build();
  }

  private synchronized void preparar() {
    if (s3 == null) throw SdkClientException.create("Almacenamiento privado sin configurar");
    if (preparado) return;
    try { s3.headBucket(b -> b.bucket(BUCKET)); }
    catch (S3Exception e) {
      if (e.statusCode() != 404) throw e;
      try { s3.createBucket(b -> b.bucket(BUCKET)); }
      catch (S3Exception carrera) {
        if (carrera.statusCode() != 409) throw carrera;
        s3.headBucket(b -> b.bucket(BUCKET));
      }
    }
    preparado = true;
  }

  public void guardar(String clave, byte[] bytes) {
    preparar();
    s3.putObject(r -> r.bucket(BUCKET).key(clave).contentType("application/pdf"), RequestBody.fromBytes(bytes));
  }

  public byte[] leer(String clave, int maximo) throws IOException {
    if (s3 == null) throw SdkClientException.create("Almacenamiento privado sin configurar");
    try (var objeto = s3.getObject(r -> r.bucket(BUCKET).key(clave))) {
      return objeto.readNBytes(maximo + 1);
    }
  }
}
