package pe.boston.erp.plataforma;

import java.util.UUID;
import org.springframework.jdbc.core.JdbcTemplate;

/** Coordina las escrituras ordinarias y documentales para una persona y un año. */
public final class MatriculaAnualLock {
  private MatriculaAnualLock() {}

  public static void adquirir(JdbcTemplate db, UUID persona, int anio) {
    db.query("SELECT pg_advisory_xact_lock(hashtextextended(?::text,8841))",
        r -> {},persona+":"+anio);
  }
}
