package pe.boston.erp.documentos.infrastructure;

import java.io.IOException;
import java.net.URI;
import java.time.Duration;
import java.util.HashSet;
import java.util.Set;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Component;
import software.amazon.awssdk.auth.credentials.AwsBasicCredentials;
import software.amazon.awssdk.auth.credentials.StaticCredentialsProvider;
import software.amazon.awssdk.core.exception.SdkClientException;
import software.amazon.awssdk.core.sync.RequestBody;
import software.amazon.awssdk.regions.Region;
import software.amazon.awssdk.services.s3.S3Client;
import software.amazon.awssdk.services.s3.model.S3Exception;

@Component
public class AlmacenDocumentosPrivados {
  private final S3Client s3;
  private final Set<String> preparados = new HashSet<>();

  public AlmacenDocumentosPrivados(@Value("${BOSTON_S3_ENDPOINT:http://localhost:8333}") String endpoint,
      @Value("${BOSTON_S3_ACCESS_KEY:}") String access, @Value("${BOSTON_S3_SECRET_KEY:}") String secret) {
    s3 = access.isBlank() || secret.isBlank() ? null : S3Client.builder()
        .endpointOverride(URI.create(endpoint)).region(Region.US_EAST_1)
        .credentialsProvider(StaticCredentialsProvider.create(AwsBasicCredentials.create(access,secret)))
        .forcePathStyle(true).overrideConfiguration(c -> c.apiCallTimeout(Duration.ofSeconds(30))).build();
  }

  private S3Client cliente() {
    if (s3==null) throw SdkClientException.create("Almacenamiento privado sin configurar");
    return s3;
  }

  private synchronized void preparar(String bucket) {
    if (preparados.contains(bucket)) return;
    try { cliente().headBucket(b -> b.bucket(bucket)); }
    catch (S3Exception e) {
      if (e.statusCode()!=404) throw e;
      try { cliente().createBucket(b -> b.bucket(bucket)); }
      catch (S3Exception carrera) {
        if (carrera.statusCode()!=409) throw carrera;
        cliente().headBucket(b -> b.bucket(bucket));
      }
    }
    preparados.add(bucket);
  }

  public void guardar(String bucket,String clave,String tipo,byte[] bytes) {
    preparar(bucket);
    cliente().putObject(r -> r.bucket(bucket).key(clave).contentType(tipo),RequestBody.fromBytes(bytes));
  }

  public byte[] leer(String bucket,String clave,int maximo) throws IOException {
    try (var origen=cliente().getObject(r -> r.bucket(bucket).key(clave))) {
      return origen.readNBytes(maximo+1);
    }
  }

  public void descartarCarga(String bucket,String clave) {
    cliente().deleteObject(r -> r.bucket(bucket).key(clave));
  }
}
