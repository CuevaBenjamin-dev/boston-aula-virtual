# Memoria técnica · Documentos SIAGIE

Actualización del 21/12/2026. Continuidad BBS ERP y decisiones de coordinación hasta v1.28. Rama de trabajo `feature/asistencia-cierre-f01-f05`, base del incremento `486fcb7`.

El incremento 1 implementa la API privada del diagnóstico, la recepción en SeaweedFS, los estados y trabajos persistentes de V13 y la conciliación de lectura. Tras la aprobación explícita de la [maqueta](PROPUESTA_INTERACTIVA_SIAGIE.html) y la memoria de coordinación v1.12, ERP Web integra el flujo en Documentos, con progreso por archivo y recuperación del lote activo. El módulo se dejó operativo en el ERP local con imágenes compiladas de la base más los cambios de Documentos. El alcance y métricas, incluida la variante de segundo de primaria con espacio limitado, están en [Pruebas](PRUEBAS.md).

Decisiones recientes reservadas para incrementos posteriores: incorporar estudiantes históricos 2026 con faltantes pendientes de regularización, registrar tutores provisionales y tutorías flexibles, distinguir acceso documental permanente de matrícula vigente y suspensión explícita, admitir publicación automática o confirmada, y conservar patrones de firma corregidos y verificados con su versión. Este incremento no cambia cuentas, matrículas ni oferta, ni habilita publicación o aprendizaje. La activación privada y los permisos productivos siguen pendientes.

MODULA rev. 532 es la última base local revisada. Se preparó el [paquete CLARO](MODULA_CLARO_SIAGIE_INCREMENTO_1.json) para validar en la instancia sin modificar los requisitos existentes. Falta la vista previa de importación y la confirmación. El siguiente incremento es la incorporación histórica y requiere autorización separada.

## Incremento 2 · incorporación histórica 2026

El propietario aceptó los cuatro diagnósticos y autorizó este incremento según la memoria v1.14, aplicando v1.5–v1.9. ERP V14 registra elegibilidad documental, tutorías, vínculos y trazabilidad. Las nuevas matrículas excepcionales quedan finalizadas desde su incorporación, con marca específica de origen. La fecha registrada corresponde a la incorporación en ERP. Las secciones creadas por Documentos quedan reservadas para esa finalidad. Una sección o matrícula ordinaria compatible se reutiliza sin reclasificarla.

La confirmación vuelve a contrastar datos institucionales en una transacción por PDF. El bloqueo anual coordina el flujo con Matrículas y las claves únicas evitan duplicados. Un conflicto de identidad impide esa incorporación y permite continuar con otras posiciones. Dirección controla el interruptor, con auditoría de sus cambios.

El reconciliador excluye las altas históricas de cursos, perfiles y listas académicas. Asistencia excluye estas matrículas de sus años y trayectoria. Una matrícula ordinaria posterior puede generar su proyección académica cuando cumple sus reglas. Para un estudiante con elegibilidad documental se usa la operación de Identidad que solo crea cuentas faltantes, también en reconciliaciones posteriores. Así se evita que la automatización cambie una contraseña o levante un bloqueo existente.

Identidad V8 deja las cuentas nuevas en resguardo, deshabilitadas y con cambio obligatorio. El formato inicial del estudiante es DNI. Para el tutor se concatenan el primer nombre y el primer apellido en minúsculas y sin tildes. Una colisión de usuario requiere intervención y deja ambas identidades intactas. Las cuentas existentes se reconocen por el UUID ERP y tipo. El resultado se confirma por el servicio de Identidad y se consulta desde el lote. La activación segura sigue pendiente. Las libretas, imágenes de firma, publicación y acceso privado desde Aula quedan fuera del incremento. MODULA sigue postergado.

La implementación, sus migraciones y las pruebas viven en la misma rama local. Las causas de revisión y el recorrido de comprobación figuran en [Pruebas](PRUEBAS.md).

### Seguimiento de la primera incorporación real

La consulta local confirmó la matrícula finalizada de Primaria, 1.º A, en 2026 y la tutoría ligada a la ficha provisional. Las dos cuentas confirmadas por Identidad están deshabilitadas en resguardo y tienen cambio de clave obligatorio. La incorporación carece de solicitudes a Aula, cursos, perfiles, inscripciones y tramos de asistencia. El rechazo del inicio de sesión corresponde al estado de resguardo.

El expediente ahora lee su sección vinculada aunque esta quede fuera de la oferta ordinaria. La tarjeta de integración distingue la confirmación de Identidad y la ausencia prevista de proyección a Aula. El detalle de Documentos enlaza las fichas y la matrícula, con la conciliación del diagnóstico conservada como consulta anterior a la incorporación. El directorio Personas permite buscar fichas de tutores provisionales por nombre o apellido y consultar sus tutorías en solo lectura. Los selectores institucionales siguen usando fichas ordinarias.

Los ajustes son de lectura y presentación. El recorrido de revisión se realiza con el lote ya incorporado, sin volver a confirmar ni añadir archivos. La activación segura y el incremento 3 permanecen pendientes.

### Ajustes finales tras la validación manual

El propietario validó el incremento 2 y pidió incorporar las fichas de tutores provisionales a la tabla de Personas. El directorio solicita esas fichas de forma explícita y PostgreSQL aplica la misma búsqueda, orden, filtros, total y paginación a ambos tipos de registro. La fila provisional muestra **Docente provisional** y **Documento pendiente** y enlaza a su ficha de solo lectura. Puede aparecer con la condición Docente y la vigencia Todas o Histórica. Los selectores institucionales mantienen la consulta ordinaria.

Documentos distingue **Incorporación completada** de **Datos pendientes de regularización** en el lote y su detalle. La conciliación anterior a la incorporación sigue disponible en el diagnóstico original. El ajuste modifica consultas y presentación, conserva los registros y no exige reconfirmar la libreta. MODULA sigue postergado.

## Incremento 3A · registro institucional de firmas y sellos

La decisión v1.21 se implementa en **Documentos → Firmas y sellos**. Dirección y Coordinación pueden registrar titulares, consultar las imágenes privadas y administrar tutorías documentales. Dirección autoriza o revoca el uso de una versión con sustento, función, tipo documental y vigencia dentro del año. La carga y la autorización son operaciones independientes.

El titular puede corresponder al UUID de una persona o de un tutor provisional existente. Una imagen pendiente puede conservarse y vincularse posteriormente mediante selección explícita de una ficha. La conciliación mueve sus series y tutorías documentales al titular elegido, con trazabilidad y sin alta de Personas, matrículas ni cuentas. Las series de firma, sello o imagen combinada guardan versiones inmutables. Registrar una nueva versión no transfiere la autorización de una versión anterior.

La migración V15 añade las tablas del registro documental. PostgreSQL conserva vigencia, número de versión, integridad y auditoría. SeaweedFS guarda el PNG normalizado en el bucket privado `erp-firmas-privadas`. Se valida transparencia, formato, contenido visible y límites de 4 MiB y 2048 × 2048. La consulta devuelve únicamente la versión solicitada por el ERP autenticado, sin URL pública, con auditoría y sin caché.

Las tutorías documentales se registran por año, nivel, grado y sección opcional. La sección específica prevalece sobre la asignación general del grado. Los relevos conservan la asignación anterior hasta el día previo al cambio. Las tutorías de la incorporación SIAGIE sirven de referencia, sin asumir su vigencia ni copiar su distribución de 2026 a otros años. La decisión de uso consulta conjuntamente la autorización vigente, la versión y la tutoría aplicable.

La inserción automática en PDF, la publicación, la carga docente desde Aula, la activación de cuentas y MODULA quedan fuera de 3A.

### Inventario privado de la campaña 2026

El propietario indicó la carpeta local `docs/firmas/2026`. El validador de ERP aceptó las diez imágenes de origen, nueve firmas de tutores y un PNG combinado de Dirección. Las tres firmas faltantes corresponden a 1.º y 6.º de Primaria y 1.º A de Secundaria. La asignación propuesta cubre todas las secciones de cada grado disponible, salvo 1.º de Secundaria, que se limita a la sección B.

El propietario confirmó la correspondencia de las diez imágenes. Las nueve firmas de tutores se registraron con su tutoría documental, en estado **Pendiente de conciliación**. Los nombres abreviados se completarán y contrastarán al incorporar las libretas, seleccionando la ficha correspondiente. La autorización de estas imágenes requiere conciliar al titular.

### Registro local confirmado el 20/12/2026

ERP V16 admite un titular único **Dirección institucional**, sin nombre personal, ficha ni cuenta propia. El rol Dirección lo registra y autoriza el uso de sus versiones. El permiso de uso de este titular se limita a la función Dirección y el registro de tutorías lo excluye. Las operaciones quedan auditadas bajo la sesión administrativa que las ejecutó.

En el ERP local se registraron diez versiones privadas. La imagen combinada de Dirección tiene una autorización general para `LIBRETA_SIAGIE` durante 2026. Las nueve tutorías documentales y las diez versiones usan el intervalo de campaña del 01/01/2026 al 31/12/2026. La autorización de Dirección comparte ese intervalo. Siguen pendientes Primaria 1.º y 6.º y Secundaria 1.º A. No hay registro de firma para esos ámbitos. El alcance específico de Secundaria 1.º B se mantiene.

`.gitignore` excluye `docs/firmas/`, incluidos futuros años. La comprobación anterior verificó el índice, el historial local, las referencias remotas inspeccionadas y el ZIP público `erp-web-dist`. Tras la carga se comprobó que Git sigue excluyendo la carpeta y que los PNG se consultan por la API autenticada. El acceso anónimo directo a SeaweedFS se denegó.

## Incremento 3B · procesamiento y publicación privada

Decisiones de coordinación v1.28, 21/12/2026. Documentos permite cargar hasta 50 libretas por lote. El ámbito indicado se contrasta con el PDF. En carga libre, cada PDF se clasifica en el grupo persistente correspondiente. La carga organizada permite registrar una cantidad esperada por grupo, que puede cumplirse con varios lotes. Las modalidades automática y confirmada usan el mismo procesamiento en segundo plano.

V17 separa el diagnóstico original del procesamiento. Los reintentos parten del original privado y reutilizan incorporación, conciliación, matrículas históricas y solicitudes de Identidad. Se conserva el interruptor de 2026 y su exclusión de la proyección académica. La clasificación admite otros años. La incorporación histórica automática utiliza la política vigente de 2026 y deriva a revisión los demás años.

Dirección puede revisar los lotes 3B de Coordinación. Verifica el nombre extraído, la tutoría aplicable y la imagen antes de vincular y autorizar. La confirmación queda asociada a la tutoría y al nombre completo del PDF. Otros documentos de ese ámbito vuelven a contrastar su tutor y reutilizan la confirmación. Homónimos, discrepancias, firmas faltantes y respuestas pendientes de Identidad se muestran por libreta.

Se usa la fecha de emisión cuando puede leerse y pertenece al año documental. Para una emisión posterior o sin fecha válida se usa el cierre del año documental como referencia de vigencia. La geometría se calcula a partir de las líneas y zonas libres de cada PDF. Se preserva el original y se verifica el render de la copia fuera de las firmas. Los ajustes que pasan los controles se almacenan por estructura SIAGIE y se revalidan en cada uso.

La publicación es un estado privado de la edición en el ERP. Si hay una corrección de archivo o de posición, la publicación anterior sigue vigente hasta confirmar la nueva versión. V17 identifica la última publicada por expediente documental, con el historial de ediciones disponible para revisión institucional. El acceso familiar y la activación de cuentas corresponden al incremento 4.
