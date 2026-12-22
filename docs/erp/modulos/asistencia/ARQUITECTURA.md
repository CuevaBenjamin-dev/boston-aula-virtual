# Asistencia — arquitectura

ERP es dueño de hechos y estados. [Matrículas](../../../../apps/erp/api/src/main/java/pe/boston/erp/matriculas/MatriculasParaAsistencia.java), [Oferta](../../../../apps/erp/api/src/main/java/pe/boston/erp/oferta/OfertaConsulta.java) y [Asignaciones](../../../../apps/erp/api/src/main/java/pe/boston/erp/asignaciones/AsignacionesParaAsistencia.java) exponen contratos de consulta sin dependencia circular. El BFF de Aula usa una sesión humana validada y un token de servicio con audiencia y scope específicos; el ERP valida ambos en su ruta interna. Las acciones ERP humanas usan la sesión OIDC existente.

```mermaid
flowchart LR
  I[Identidad] --> A[Aula BFF]
  A -->|token de servicio y actor| E[ERP Asistencia]
  E --> M[Matrículas: padrón temporal]
  E --> O[Oferta: secciones]
  E --> D[Asignaciones: docentes vigentes]
  E --> S[Almacén privado existente]
  E -->|avisos idempotentes| A
```

El avance se guarda en `ast_borradores` por actor, sección, fecha y estudiante, separado de `ast_registros`. Cada jornada usa versión y clave de operación ligada al contenido; un conflicto sobre el mismo hecho devuelve 409 y conserva el avance privado. El cierre publica cambios recuperables sin atribuirlos al ejecutor y deja los conflictos visibles. La fecha se propaga explícitamente desde la jornada abierta.

El calendario utiliza un orden efectivo de decisiones globales y particulares. La modificación de base y el lote de excepciones revalidan versión e impacto dentro de una transacción; la recuperación exige procedencia de invalidación demostrable. La entrega de avisos se confirma independientemente tras persistir la referencia mínima en Aula, con reintentos y sin copiar el expediente. Los adjuntos permanecen en el almacén privado existente; ERP controla metadatos, permisos y descarga.

Las escrituras de jornada, el cierre y los recordatorios toman un bloqueo compartido de la fila del calendario anual antes de modificar la jornada. Los cambios de base y de excepción toman bloqueo exclusivo antes de evaluar el impacto. Así, una publicación no puede insertarse entre la revalidación y la invalidación del cambio lectivo.

Cuando una modificación base vuelve no lectiva una fecha, también retira los avances privados de esa jornada aunque todavía no existan hechos oficiales. El historial `AVANCE_RECIBIDO` conserva la recepción previa; el impacto y el motivo condicional se calculan sobre hechos oficiales que se invalidan.
