package pe.boston.identidad;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardCopyOption;
import java.nio.file.attribute.PosixFilePermissions;
import java.util.TreeMap;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.stereotype.Component;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.transaction.support.TransactionSynchronization;
import org.springframework.transaction.support.TransactionSynchronizationManager;

@Component
class CustodiaSiagie {
  static final String ARCHIVO="CREDENCIALES_ESTUDIANTILES_SIAGIE_2026.md";
  private static final String USUARIO = "[A-Za-z0-9._@+-]{1,120}";
  private final Path destino;
  private final JdbcTemplate db;

  CustodiaSiagie(@Value("${BOSTON_CUSTODIA_SIAGIE:}") String directorio,JdbcTemplate db) {
    destino=directorio.isBlank()?null:Path.of(directorio).resolve(ARCHIVO);
    this.db=db;
  }

  void actualizar(String usuario,String clave) {
    if (!usuario.matches(USUARIO)) return;
    if (destino==null) {
      if (clave!=null) throw new IllegalStateException("Custodia local SIAGIE sin configurar");
      return;
    }
    db.query("SELECT pg_advisory_xact_lock(20261221,4)",rs -> {});
    TransactionSynchronizationManager.registerSynchronization(new TransactionSynchronization() {
      @Override public void beforeCommit(boolean soloLectura) {
        var filas=leer();
        if (clave==null) filas.remove(usuario);
        else filas.put(usuario,clave);
        guardar(filas);
      }
    });
  }

  @Transactional
  public void sanear(PasswordEncoder encoder) {
    if (destino==null || !Files.exists(destino)) return;
    db.query("SELECT pg_advisory_xact_lock(20261221,4)",rs -> {});
    var filas=leer();
    boolean cambios=filas.entrySet().removeIf(fila -> !db.queryForList("""
      SELECT clave_hash FROM cuentas WHERE usuario=? AND cambio_clave_obligatorio
      """,String.class,fila.getKey()).stream().anyMatch(hash -> encoder.matches(fila.getValue(),hash)));
    if (cambios) guardar(filas);
  }

  private TreeMap<String,String> leer() {
    try {
      var filas=new TreeMap<String,String>();
      if (Files.exists(destino)) for (String linea:Files.readAllLines(destino)) {
        var valores=linea.split("\\|",-1);
        if (valores.length==4 && valores[1].strip().matches(USUARIO)
            && valores[2].strip().matches("[A-Za-z0-9_-]{24,80}"))
          filas.put(valores[1].strip(),valores[2].strip());
      }
      return filas;
    } catch (IOException error) {
      throw new IllegalStateException("No se pudo leer la custodia SIAGIE");
    }
  }

  private void guardar(TreeMap<String,String> filas) {
    Path preparado=null;
    try {
      preparado=Files.getFileStore(destino.getParent()).supportsFileAttributeView("posix")
        ?Files.createTempFile(destino.getParent(),".siagie-",".tmp",
          PosixFilePermissions.asFileAttribute(PosixFilePermissions.fromString("rw-------")))
        :Files.createTempFile(destino.getParent(),".siagie-",".tmp");
      var texto=new StringBuilder("| DNI/usuario | Contraseña temporal vigente |\n|---|---|\n");
      filas.forEach((usuario,clave)->texto.append("| ").append(usuario).append(" | ").append(clave).append(" |\n"));
      Files.writeString(preparado,texto);
      Files.move(preparado,destino,StandardCopyOption.ATOMIC_MOVE,StandardCopyOption.REPLACE_EXISTING);
    } catch (IOException error) {
      throw new IllegalStateException("No se pudo actualizar la custodia SIAGIE");
    } finally {
      if (preparado!=null) try { Files.deleteIfExists(preparado); } catch (IOException ignored) {}
    }
  }
}
