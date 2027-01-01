package pe.boston.erp.personas;

import java.util.UUID;

/** Consulta transaccional para el retiro administrativo de una cuenta docente de prueba. */
public interface PersonasParaCuentas {
  boolean admiteRetiroLaboral(UUID persona);
}
