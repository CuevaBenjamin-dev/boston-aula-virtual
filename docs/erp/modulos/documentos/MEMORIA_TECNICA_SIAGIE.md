# Memoria técnica · Documentos SIAGIE

Actualización del 21/12/2026. Continuidad BBS ERP y decisiones de coordinación hasta v1.35. Rama de trabajo `feature/asistencia-cierre-f01-f05`, base del incremento 3B `486fcb7`.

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

## Limpieza local de pruebas · 21/12/2026

Por orden del propietario se limpiaron las tres bases activas del entorno local y el almacenamiento de pruebas. Quedaron en cero Personas, matrículas, años, oferta, asignaciones, cursos, cuentas académicas, expedientes SIAGIE de prueba y colas operativas. Se retiraron cuatro lotes con ocho posiciones y siete originales privados. Se conservó la última secuencia consumida de la sincronización legada de Aula para evitar que se vuelvan a importar eventos anteriores.

Antes de eliminar los datos se validaron tres respaldos PostgreSQL y un archivo con los 17 objetos de SeaweedFS, bajo un directorio privado del usuario fuera del repositorio. Los diez objetos de firma se comprobaron por su huella antes y después. Se conservan sus versiones, los nueve ámbitos documentales 2026, los nueve tutores pendientes de conciliación y la autorización institucional vigente de Dirección. También se conservaron las tres cuentas administrativas, los catálogos, las configuraciones y el historial de migraciones.

Tras el arranque, ERP, Aula e Identidad respondieron y se comprobó el acceso de Dirección y Coordinación. El interruptor de incorporación histórica de 2026 quedó habilitado. Las próximas libretas del entorno local corresponden a estudiantes reales y las pruebas de escritura se realizarán con datos sintéticos en un entorno aislado.

### Primer lote real · coordinación v1.31

El lote de 17 libretas SIAGIE 2026 de 5.º A de Primaria conserva sus originales, incorporaciones y modalidad **Confirmar antes de publicar**. En la incorporación excepcional, la fecha de nacimiento, el DNI del tutor y los datos de contacto que no están en el PDF quedan sin completar y no aparecen como avisos de regularización. Siguen vigentes los controles de identidad y las exigencias de la matrícula ordinaria.

En el resumen del lote, Dirección puede abrir **Confirmar tutoría**, consultar la ficha provisional y revisar la versión privada de la firma. Una confirmación vincula y autoriza la firma para el ámbito documental y vuelve a encolar las posiciones pendientes del lote. Cada PDF se contrasta de nuevo y reutiliza los registros ya incorporados. La publicación de la copia firmada requiere una confirmación aparte.

Identidad confirmó la cuenta estudiantil del PDF 17. La cuenta sigue deshabilitada en resguardo, con cambio de clave obligatorio. La comprobación se realizó mediante consulta de estado, sin probar las credenciales del estudiante.

Pasaron una prueba focalizada de integración, 16 pruebas de interfaz y la compilación de ERP Web. En el ERP local, Dirección pudo consultar una sola tutoría para las 17 posiciones; Coordinación recibió la denegación esperada. Se conservaron las 17 incorporaciones, las 17 matrículas y sus originales. El lote quedó disponible para validar la firma de la tutora, con cero copias firmadas o publicadas.

Para el incremento 4 quedan la activación individual segura de las cuentas en resguardo, los permisos de lectura y descarga de la última libreta publicada del propio estudiante con independencia de matrícula posterior, y la navegación estudiantil limitada a **Inicio**, **Mis documentos** y **Mi cuenta** con restricciones aplicadas también en la API. Se reutilizará el registro de firmas y sellos existente.

### Permisos operativos SIAGIE

Dirección y Coordinación pueden confirmar tutorías, autorizar firmas de tutores para libretas SIAGIE, procesar y publicar dentro de los lotes a los que tienen acceso. La autorización de firma y sello institucional de Dirección se mantiene reservada a ese rol. La vinculación de tutoría, la autorización y la publicación conservan el actor autenticado en auditoría. El lote existente de 17 libretas conserva la confirmación previa a la publicación.

Pasaron tres pruebas focalizadas de ERP API, siete de interfaz y la compilación de ERP Web. Se verificó por lectura autenticada que Coordinación y Dirección ven la misma tutoría pendiente de las 17 libretas. El lote quedó con cero conciliaciones confirmadas, versiones firmadas o publicaciones nuevas.

El acceso de Dirección puede recuperarse desde **Usuarios y accesos** del Aula con una cuenta administradora existente. Identidad permite usar el código una sola vez durante 30 minutos y revoca las sesiones anteriores al cambiar la contraseña. El operador entrega el código de forma privada al titular.

### Firmado y publicación del primer lote · coordinación v1.35

El propietario aceptó el firmado de las 17 libretas de 5.º A de Primaria. PostgreSQL confirma 17 publicaciones vigentes en modalidad confirmada y el listado privado de SeaweedFS confirma la presencia de las 17 copias. Identidad confirma las 17 cuentas estudiantiles y una cuenta de tutora. Las 18 permanecen deshabilitadas en resguardo, con cambio obligatorio. Los 17 usuarios estudiantiles coinciden con el DNI de su libreta. La verificación operativa se efectuó por consultas de solo lectura.

Tras la confirmación del propietario en v1.37, Dirección registró y verificó los tres PNG privados con vigencia documental 2026. Los ámbitos cubiertos son 1.º de Primaria y 6.º de Primaria, en todas sus secciones, y 1.º A de Secundaria. Las tres firmas quedan pendientes de conciliación y autorización por ámbito al incorporar las libretas correspondientes. El inventario local suma 13 imágenes registradas y 12 ámbitos de tutoría.

## Incremento 4 · acceso documental y administración de cuentas

- **ERP.** El contrato de lectura comprueba el estado de la cuenta con Identidad, deriva la titularidad de la sesión autenticada y consulta la última edición en `doc_siagie_publicacion_vigente`. Solo entrega copias autorizadas, con verificación de integridad y sin caché. Funciona sin matrícula vigente y reutiliza el almacén privado de SeaweedFS.
- **Aula.** El perfil estudiantil dispone de **Inicio**, **Mis documentos** y **Mi cuenta**. Los demás módulos permanecen en código y sus rutas y API quedan restringidas para ese perfil. El navegador consulta al servidor de Aula y recibe el PDF para visualizarlo o descargarlo.
- **Identidad.** Se conserva la provisión histórica idempotente y el bloqueo temporal tras cinco intentos fallidos. El acceso documental exige una cuenta activa, fuera del resguardo, con contraseña personalizada y sin cambio obligatorio pendiente. La decisión v1.37 descarta códigos de activación. La habilitación y el restablecimiento usando únicamente el DNI como contraseña permitirían suplantar al titular antes del primer cambio. Las 17 cuentas reales conservan su resguardo.
- **Administración.** El rol existente de Administración de Identidad accede a **Administración de cuentas** en ERP para buscar, consultar estados y suspender o reactivar cuentas elegibles mediante Identidad. La ruta tiene autorización propia y no concede acceso a los módulos institucionales. Se conserva la auditoría del cambio de estado y la revocación de sesiones.

**Validación local.** Pasaron las pruebas de Identidad con cambio inicial obligatorio, intercambio OIDC, revocación y bloqueo tras cinco intentos. La prueba ERP con PostgreSQL aislado verificó la última edición publicada sin matrícula, el rechazo a versiones previas, borradores y documentos ajenos, y la entrega sin caché. Pasaron las verificaciones modulares, las pruebas de navegación y las compilaciones de ambas interfaces. ERP, Aula e Identidad respondieron tras actualizar sus contenedores y conservaron los volúmenes. Las consultas documentales anónimas fueron rechazadas en ERP y Aula. Coordinación conservó acceso al ERP y recibió una denegación al consultar la administración. El recorrido local con la cuenta administradora existente queda pendiente de validación manual.

El inventario antes y después del arranque coincidió: 17 expedientes históricos, 17 libretas, 17 ediciones publicadas y 17 cuentas estudiantiles en resguardo. No se reprocesaron libretas, no se restablecieron contraseñas y no se incorporaron migraciones al entorno local.

### Validación manual preparada · coordinación v1.39

- El propietario validó en el ERP real los 17 estudiantes, la docente provisional y las 17 matrículas finalizadas de 5.º A de Primaria 2026. La consulta de solo lectura confirmó 17 publicaciones y 13 imágenes.
- El proyecto Docker `bbs-validacion-i4` reutiliza las imágenes del incremento con red, PostgreSQL, SeaweedFS y claves de Identidad separados. El [Aula de prueba](http://127.0.0.1:18088) usa [Identidad de prueba](http://127.0.0.1:19000/login). Contiene un estudiante con cambio inicial obligatorio y una libreta sintética publicada, sin matrícula. Se verificaron la disponibilidad, la redirección OIDC y la copia privada en SeaweedFS. El primer inicio de sesión queda reservado al propietario.
- La validación de [Administración de cuentas](http://127.0.0.1:8089/administracion/cuentas) usa la cuenta administradora existente del entorno real. El titular puede elegir su nueva clave en el formulario de recuperación de Identidad. La emisión de un código temporal para esa cuenta administrativa se registra en auditoría y la contraseña solo cambia al canjearlo. Las credenciales de prueba y el código de recuperación quedan fuera del repositorio.
- Ninguno de los 17 expedientes publicados tiene fecha de nacimiento, correo, teléfono ni vínculo vigente con un apoderado que tenga contacto registrado. El DNI y los datos de la libreta permiten localizar el expediente, pero no verificar quién solicita acceso. La alternativa automatizada propuesta es federar el primer acceso con un proveedor que certifique el DNI autenticado y contrastarlo con el ERP antes de habilitar la cuenta. Requiere confirmar disponibilidad para un colegio privado y cobertura de menores. Para acceso del apoderado también hace falta un padrón institucional de vínculos verificados. Queda como propuesta. [NIST sobre verificación de identidad](https://pages.nist.gov/800-63-4/sp800-63a.html) · [Plataforma ID Gob.pe](https://www.gob.pe/41781-plataforma-nacional-de-identificacion-y-autenticacion-de-la-identidad-digital-id-gob-pe).

### Corrección de acceso al Aula aislada · coordinación v1.41

Identidad registró el cambio inicial de contraseña. El retorno a `/login?error` ocurrió después, cuando el cliente OIDC de Aula consultó `/userinfo`. La lectura JDBC del token rechazó el tipo Java `ImmutableCollections$List12` usado para su audiencia. Identidad ahora almacena la audiencia estudiantil en una `ArrayList`, conservando sus valores y permisos.

La prueba focalizada de Identidad comprueba `/userinfo` tras el cambio obligatorio. Con la imagen corregida en el proyecto aislado se comprobó por HTTP el inicio de sesión, el cambio obligatorio, el perfil, la lista privada, la apertura y descarga del mismo PDF, el cierre y el nuevo ingreso con la contraseña elegida. La cuenta sintética volvió a su contraseña inicial con el cambio obligatorio pendiente y sus sesiones revocadas. La corrección se desplegó solo en el piloto. Se mantuvieron las 17 cuentas reales en resguardo, las 17 matrículas y publicaciones y las 13 imágenes registradas.

### Aceptación del piloto y preparación de producción · coordinación v1.43

El propietario aceptó manualmente el piloto estudiantil. Se trasladó al entorno habitual la misma imagen de Identidad que corrigió `/userinfo`. Los volúmenes se conservaron y la comprobación antes y después confirmó el mismo contenido en las cuentas, 17 matrículas, 17 publicaciones y 13 imágenes. ERP, Aula e Identidad respondieron. Coordinación entró por OIDC, consultó la incorporación habilitada, confirmó que no había lote activo y recibió HTTP 403 en la administración de cuentas.

Pasaron dos pruebas focalizadas en bases aisladas. ERP permitió listar cuentas al Administrador y rechazó a Coordinación y al visitante anónimo. Identidad reservó la emisión de la recuperación al Administrador, permitió un solo canje y mantuvo el resguardo sintético. La verificación manual con la cuenta administradora real sigue pendiente. En este paso no se restablecieron contraseñas reales ni se activaron cuentas.

**Carga local habilitada.** Desde [Documentos → Libretas SIAGIE](http://127.0.0.1:8089/documentos), cargar por año, nivel, grado y sección, hasta 50 PDF de 10 MB por lote. Empezar con un grupo y usar **publicación con confirmación**. Antes de confirmar, conciliar la tutoría una vez por ámbito y revisar el número de archivos listos y los pendientes de firma o diagnóstico. La modalidad automática aún no tiene aceptación manual. La carga y la publicación privada pueden avanzar mientras las cuentas nuevas de la incorporación histórica permanecen en resguardo.

**Cuentas y contraseñas.** ERP permite al rol Administrador consultar, suspender y reactivar cuentas elegibles. La recuperación se emite actualmente desde **Usuarios y accesos** del Aula por un Administrador y se canjea en Boston Identidad con una clave elegida por el titular. El código dura 30 minutos y cada código se consume una vez. El restablecimiento revoca las autorizaciones OAuth emitidas y conserva los bloqueos institucionales. Para producción queda invalidar también las sesiones de autenticación abiertas en Identidad y todas las recuperaciones anteriores, auditar al emisor y aplicar MFA a perfiles administrativos. La emisión de códigos administrativos es independiente del alta familiar. El mínimo vigente en cambio inicial, cambio propio y recuperación es cinco caracteres. Antes de publicar se propone unificar servidor y formularios con mínimo 15 para contraseña como único factor, admitir al menos 64, bloquear claves frecuentes, expuestas y equivalentes al DNI o al usuario, y conservar los hashes actuales hasta un cambio válido. [NIST SP 800-63B-4](https://pages.nist.gov/800-63-4/sp800-63b.html).

**Primer acceso familiar.** Se conserva el DNI como identificador de cuenta. El expediente SIAGIE carece de una prueba de que quien lo conoce sea el estudiante o su representante. La opción prioritaria es el alta automática tras una autenticación federada de ID Perú y el cotejo del DNI autenticado con el UUID ERP. La persona establece su primera contraseña personal en esa sesión verificada. El sistema conserva los bloqueos y las cuentas existentes, aplica autorización documental de titularidad y registra la verificación. Los términos de ID Perú piden permiso del representante para menores. Reniec informa compatibilidad con procesos privados, pero quedan por confirmar el acceso de BBS, el contrato técnico y el flujo para menores. Para un apoderado, además hacen falta vínculos institucionales verificados por padrón, con cotejo automático y sin trámites caso por caso. Mantener el acceso familiar cerrado mientras falten estas condiciones. [Reniec sobre ID Perú](https://identidad.reniec.gob.pe/b/dni-biofacial-3-0-e-id-peru-las-renovadas-aplicaciones-de-reniec-conoce-que-tramites-virtuales-puedes-realizar-con-estas) · [Términos de ID Perú](https://idperu.reniec.gob.pe/site/terms/index.html) · [NIST SP 800-63A-4](https://pages.nist.gov/800-63-4/sp800-63a.html).

#### Plan de puesta en producción

1. **Infraestructura y presupuesto.** VPS Linux con Docker Compose, 4 vCPU, 8 GiB de RAM y 160 GiB SSD. Mantener PostgreSQL 18 con una base por aplicación, SeaweedFS privado y Caddy. Una opción de referencia es DigitalOcean Basic en Nueva York, si se aprueba el alojamiento fuera de Perú. El VPS cuesta USD 48 al mes. Una copia externa de 100 GB en B2 cuesta aproximadamente USD 0.70 al mes a tarifa publicada. El respaldo diario del VPS es opcional y suma USD 14.40 al mes. Presupuesto de infraestructura estimado de USD 49–64 al mes, más impuestos, dominio si hiciera falta y proveedor de identidad. El inventario actual ocupa unos 26 MB entre originales y ediciones. Usar el primer lote de volumen representativo para medir disco, tiempos y RAM, y alertar por espacio a partir del 70 %. Un solo VPS requiere restauración si falla. [DigitalOcean Droplets](https://www.digitalocean.com/pricing/droplets) · [Precio de respaldos](https://docs.digitalocean.com/products/backups/details/pricing/) · [Backblaze B2](https://www.backblaze.com/cloud-storage/pricing).
2. **Dominios y acceso.** Reservar `aula.<dominio-institucional>`, `erp.<dominio-institucional>` e `identidad.<dominio-institucional>` en el DNS existente. Terminar HTTPS en Caddy y mantener PostgreSQL, los buckets ERP y las APIs internas en red privada. Parametrizar los retornos OIDC, emisor, cierre de sesión y cambio inicial que hoy usan direcciones locales, registrar callbacks exactos, usar cookies `Secure` y secretos propios de producción. Mantener PDFs y firmas fuera de rutas públicas y cachés. Antes de publicar, comprobar las rutas de archivos del Aula que hoy usan un endpoint S3 local y preservar su acceso autorizado. Revisar la región de alojamiento, los encargados y el tratamiento de datos de menores conforme al reglamento peruano antes de transferir información real. [HTTPS automático en Caddy](https://caddyserver.com/docs/automatic-https) · [Reglamento de protección de datos de Perú](https://www.gob.pe/institucion/anpd/normas-legales/6554453-n-016-2024-jus).
3. **Respaldo y ensayo de traslado.** Preparar una versión reproducible con las migraciones verificadas. En una ventana de solo lectura, detener escrituras y trabajadores para copiar en un mismo punto las tres bases, sus roles y los buckets privados con sus claves de objeto. Usar respaldos cifrados con copia externa y manifiesto de tamaños y huellas. Propuesta inicial de retención de 7 copias diarias y 4 semanales, con objetivos de pérdida máxima de 24 horas y restauración en 4 horas, sujetos al ensayo. Restaurar en un entorno cerrado y comparar UUID, estados de cuentas, relaciones, todas las versiones, firmas y archivos, tomando como base las 17 publicaciones y 13 imágenes actuales más lo que se cargue antes del corte. Preservar hashes de contraseñas y auditoría, rotar secretos de servicio y exigir sesiones nuevas. [Respaldo lógico de PostgreSQL 18](https://www.postgresql.org/docs/18/backup-dump.html).
4. **Corte y apertura.** Validar HTTPS, recuperación y roles administrativos, login, carga, estados de las colas y descarga privada con cuentas sintéticas. Confirmar que una sesión ajena queda denegada y medir un lote real representativo en un entorno autorizado. Mantener el origen temporalmente en solo lectura y conservar un punto de retorno. Si el cotejo o el piloto falla, seguir atendiendo en el origen antes de aceptar escrituras en el destino. Habilitar el acceso de una cohorte pequeña solo después de validar la verificación familiar y el consentimiento aplicable.

### Decisión de alojamiento y estado del acceso local · coordinación v1.45

El propietario eligió el VPS Hostinger existente y Cloudflare para el DNS de `bostonbbs.com`. Esta decisión sustituye la propuesta anterior de contratar un VPS y su estimación de costos. La preparación del despliegue se retoma después de la validación local y la carga masiva. ID Perú y los códigos de activación estudiantil quedan descartados por el propietario.

El propietario solicitó habilitar las 17 cuentas reales y las nuevas incorporaciones SIAGIE locales con DNI como usuario y contraseña inicial, con cambio obligatorio. El acceso con el DNI como única credencial permitiría suplantar al titular antes del cambio. El entorno mantiene el resguardo para las incorporaciones históricas y las 17 cuentas existentes. La comprobación de solo lectura confirmó las 17 matrículas, 17 publicaciones y 13 imágenes. El Aula Virtual habitual, ERP e Identidad respondieron correctamente en local.

### Ensayo de respaldo y restauración · coordinación v1.47

Se ensayó el traslado con las tres bases del piloto sintético mediante `pg_dump` y `pg_restore` en PostgreSQL 18 desechable. Se verificaron el UUID institucional, el hash intacto de la contraseña personalizada del piloto y los estados de cuenta. En la copia de ensayo se comprobó también la restauración de una matrícula finalizada, su publicación y la relación con la versión y autorización de una firma sintética.

El ensayo de objetos usó un bucket privado temporal del piloto aislado. Se recuperaron con la misma clave, tamaño y SHA-256 una edición publicada, un PDF original y un PNG sintéticos. Se retiró el bucket temporal. Los datos reales se comprobaron por lectura y quedaron en su entorno original. Para el traslado al VPS queda ejecutar el respaldo consistente de las tres bases y los objetos privados en una misma ventana y restaurarlo en el destino cerrado antes del corte.

La habilitación con DNI como única credencial quedó pendiente. Se comprobó que las 17 cuentas siguen en resguardo y el Aula habitual responde por la interfaz local de bucle invertido.

### Contraseñas temporales estudiantiles · coordinación v1.50

La decisión v1.50 sustituye la propuesta de utilizar el DNI como contraseña. El DNI sigue siendo el usuario y cada contraseña temporal se genera con 24 bytes aleatorios. Identidad guarda el hash y exige cambiarla antes de crear la sesión del Aula. La habilitación histórica conserva las contraseñas personalizadas y los bloqueos administrativos. La migración aditiva V9 distingue el origen SIAGIE del bloqueo administrativo. Los accesos docentes y la proyección histórica conservan su comportamiento.

Identidad mantiene `CREDENCIALES_ESTUDIANTILES_SIAGIE_2026.md` en un directorio local privado montado únicamente en ese contenedor. El archivo contiene dos columnas y se sustituye de forma atómica. Se retira la temporal al cambiar la contraseña y se reemplaza al restablecer una cuenta SIAGIE activa. En el arranque se retiran entradas que ya no coinciden con el estado o hash vigentes. El montaje local usa `BOSTON_CUSTODIA_SIAGIE_HOST`. El archivo queda excluido del repositorio, de las imágenes y del servicio web.

La confirmación de matrícula ordinaria autoriza la creación de una cuenta faltante. Las cuentas reutilizadas conservan su contraseña y el bloqueo explícito. El operador que confirmó puede recibir la temporal una sola vez desde ERP. La entrega permanece en memoria hasta 15 minutos. Si se pierde antes de la entrega, un Administrador puede emitir otra. En ERP, el Administrador puede habilitar una cuenta estudiantil en resguardo, suspender, reactivar o emitir una temporal nueva, con permisos comprobados también en Identidad. El restablecimiento invalida la contraseña anterior, las sesiones y las recuperaciones previas. Ningún evento de auditoría incluye la contraseña.

La migración V9 se aplicó en Identidad local. Las 17 cuentas estudiantiles de las publicaciones vigentes quedaron activas y pendientes de cambio obligatorio. Se comprobó que el archivo local contiene 17 entradas únicas. Se conservaron las 17 matrículas, 17 publicaciones, 13 imágenes y la cuenta docente en resguardo. Pasaron las pruebas focalizadas de alta histórica, retirada de la temporal al cambiarla, emisión ordinaria sin duplicarla, restablecimiento administrativo con una cuenta suspendida, permisos y arquitectura modular. Compilaron y arrancaron Identidad y las imágenes del ERP. Quedan reservados al propietario el primer acceso real y la entrega de las credenciales.

### Geometría de firmas SIAGIE · coordinación v1.52

`FirmadoSiagiePdf` calcula el tamaño normal antes de buscar espacio, a partir de las proporciones de cada PNG y una envolvente visual de hasta 115 × 98 pt por bloque. La altura del hueco solo determina si cabe. Se conservan las líneas originales cuando admiten la pareja alineada. Si el hueco es insuficiente, se busca una región libre en la página anterior, en la de los rótulos o en páginas anteriores disponibles. La pareja trasladada se rotula y alinea en la misma página. La rasterización valida los límites, el espacio libre, la visibilidad y la conservación del contenido alrededor de la inserción. Sin espacio seguro, el procesamiento se detiene en revisión geométrica.

La política de geometría 2 identifica las nuevas ediciones y las correcciones que se pueden aprender. Las claves anteriores quedan excluidas de la selección. Cada ajuste vigente debe volver a superar las comprobaciones a tamaño normal. La reparación de una edición concreta relee su original privado, revalida las firmas por fecha y ámbito y crea una versión pendiente de confirmación. La edición publicada se sustituye después de comprobar la nueva copia, conservando las dos versiones y sus eventos. No requiere migración de base de datos.

La auditoría local cubrió 111 originales únicos y comprobó otras 17 recepciones duplicadas por huella. Usó los originales y las ediciones privadas, con comprobación SHA-256, cajas de página, flujos y posiciones de texto, comparación del render, dimensiones y transparencia de los PNG, alineación, recortes y superposición. La identidad de cada firma se contrastó con la versión almacenada y autorizada para la fecha y el ámbito. Las correcciones se verificaron de forma independiente antes de publicarlas en la API autenticada. Los dos adjuntos del propietario reprodujeron la diferencia entre la colocación reducida y la referencia. Las pruebas focalizadas comprobaron la conservación, el traslado a página anterior, la ausencia de espacio seguro, el rechazo de ajustes reductores y la arquitectura modular. El ERP rechazó la consulta de un PDF sin sesión.

| Grupo | Auditadas | Correctas de origen | Corregidas y sustituidas |
|---|---:|---:|---:|
| Primaria 1.º A | 16 | 16 | 0 |
| Primaria 2.º A | 14 | 0 | 14 |
| Primaria 3.º A | 9 | 9 | 0 |
| Primaria 4.º A | 10 | 10 | 0 |
| Primaria 5.º A | 17 | 15 | 2 |
| Primaria 6.º A | 9 | 9 | 0 |
| Secundaria 1.º A | 20 | 20 | 0 |
| Secundaria 1.º B | 16 | 15 | 1 |
| **Total** | **111** | **94** | **17** |

PostgreSQL confirmó 111 publicaciones vigentes, 128 ediciones, 17 sustituciones con historial íntegro y cero pendientes. Se conservaron las 13 imágenes y 9 autorizaciones. No había patrones aprendidos en los datos locales. Se ejecutaron siete pruebas focalizadas de firmado, diagnóstico y arquitectura sin fallos. Los dos casos parametrizados de muestras opcionales se omitieron en Maven. Las libretas reales se verificaron por separado con los originales privados. El ERP local quedó operativo con V17.

### Reversión y geometría de solo imágenes · coordinación v1.53

Se verificaron por tamaño, SHA-256 y apertura PDF las 111 primeras ediciones. Antes de revertir se guardaron en un directorio privado fuera de Git 34 PDF, sus metadatos y los eventos de las ediciones afectadas. Se eliminaron 17 filas y 17 objetos derivados de la corrección masiva v1.52. Las primeras 111 ediciones quedaron vigentes con su publicación original. Se conservaron los registros de auditoría y los demás datos institucionales. No se regeneraron libretas.

La geometría 3 solo superpone los PNG autorizados y conserva el tamaño proporcional. Prioriza las líneas existentes si hay espacio y busca otra posición segura, incluida la página anterior. Si no cabe la pareja, la libreta queda para revisión. La salida de prueba contiene únicamente las operaciones gráficas necesarias para las dos imágenes añadidas y conserva el texto y la paginación. Los patrones anteriores son incompatibles con la selección vigente. El inventario local tenía cero patrones.

El Inicio del estudiante vuelve a usar el componente original con su portada y sus tarjetas. La vista documental desactiva las consultas y los enlaces académicos desde Inicio. La navegación y las rutas del estudiante siguen limitadas a Inicio, Mis documentos y Mi cuenta.

Pasaron tres pruebas focalizadas del firmador y tres de navegación del Aula. Se omitió la prueba opcional de cuatro muestras en Maven. La compilación del frontend del Aula pasó y el Inicio restaurado respondió por HTTP en el entorno local.

Tras activar el firmador en el ERP local, una consulta autenticada recuperó una primera edición con el mismo SHA-256 y recibió HTTP 404 para su segunda edición retirada. La consulta final confirmó 111 primeras publicaciones vigentes, cero segundas ediciones y 615 eventos de auditoría conservados.

### Corrección selectiva de siete libretas de 2026

Se identificaron las siete libretas autorizadas por DNI del expediente y del diagnóstico, año, nivel, grado y sección. El firmador de geometría 3 generó desde los originales privados cuatro segundas ediciones de Primaria 2.º A con firmas en la página 5, dos de Primaria 5.º A con firmas en la página 4 y una de Secundaria 1.º B con firmas en la página 4. En los siete casos se usó la página inmediatamente anterior a las líneas originales.

Se comprobó la coincidencia con las imágenes autorizadas, su tamaño, proporciones, alineación, ausencia de recortes o superposiciones, conservación del texto y paginación y que las únicas operaciones de contenido añadidas dibujan las imágenes. Las siete ediciones quedaron en `LISTA`, pendientes de confirmación. Se verificó que las 111 primeras ediciones siguen publicadas con los mismos metadatos y que las otras 104 libretas permanecen intactas.

### Registro familiar excepcional · coordinación v1.58

El Aula ofrece el registro familiar con selección 2026 o 2027 antes de recoger los datos declarados. Un comprobante aleatorio de la sesión del navegador permite consultar el plazo de 2026 y reconocer un duplicado propio. La restricción de unicidad por DNI pendiente conserva el plazo original y permite incorporar nuevos hermanos. El recordatorio de diez minutos se calcula desde la recepción y aparece en el ERP para solicitudes 2026 pendientes. El paso del tiempo no modifica permisos.

Identidad conserva la solicitud y un hash Argon2 independiente por estudiante. El ERP contrasta el DNI y el nombre, consulta las matrículas de ambos años y cuenta las publicaciones 2026. Dirección o un Administrador pueden resolver tras verificar al apoderado manualmente. La aprobación solo habilita expedientes con correspondencia y matrícula confirmada de 2026; la selección declarada puede ajustarse al revisar. Los casos exclusivamente 2027 o sin matrícula se orientan por el proceso ordinario.

La migración V10 reserva los accesos históricos con contraseña inicial que no provienen de un restablecimiento administrativo, conservando sus hashes. La aprobación reemplaza las temporales elegibles y revoca sesiones y recuperaciones. Las contraseñas personales, los bloqueos y el restablecimiento individual mantienen sus reglas. Ni el formulario ni la aprobación crean fichas, matrículas o documentos.

En local quedaron las 111 publicaciones vigentes, 111 matrículas, 111 fichas, 13 imágenes registradas y las 122 cuentas con los mismos hashes. Se comprobaron 109 accesos históricos en resguardo y dos con contraseña personalizada activa. Pasaron siete pruebas de Identidad con PostgreSQL aislado, dos del ERP y tres de navegación de Aula, además de las compilaciones web. El formulario respondió a través del proxy y la bandeja del ERP devolvió el conteo de Identidad con Dirección. Coordinación recibió HTTP 403. No se enviaron ni aprobaron solicitudes reales durante la verificación.

### Rediseño visual del registro familiar · coordinación v1.59

El registro comparte la portada institucional de Aula y el tratamiento de campos de Identidad. En el acceso, «Registrar estudiante» usa el mismo botón que «Iniciar sesión». Se reorganizaron la selección de año, los pasos, los grupos familiares, la revisión y los estados de recepción. La bandeja conserva los paneles, controles y avisos del ERP. Solo se actualizaron las dos interfaces web locales. La validación, los contratos y los permisos de v1.58 permanecen vigentes.

Se revisó en Chrome el recorrido con datos simulados a 1440, 834 y 390 px, incluida la revisión del ERP en pantallas pequeñas. Se comprobó la equivalencia de tamaño y color de los botones de acceso, la edición del resumen, las validaciones, duplicados, espera, recordatorio y aprobación simulada. Pasaron ambas compilaciones y las tres pruebas de navegación de Aula. Las 111 publicaciones y 111 matrículas conservaron su cantidad. Se verificó la misma huella de las 122 cuentas, incluidos hashes y estados. No hubo solicitudes reales.

### Gestión de solicitudes por Coordinación · coordinación v1.61

Coordinación comparte con Dirección y Administración los permisos de consulta, revisión, aprobación y rechazo de solicitudes. La autorización se aplica en el API del ERP y en la navegación. Coordinación conserva las restricciones de Administración de cuentas.

El menú lateral y la tarjeta de Inicio muestran el total pendiente y señalan las solicitudes que superaron el plazo de atención. El conteo es de solo lectura y usa el criterio de recordatorio ya vigente para 2026. Se actualiza cada 15 segundos con la página visible, al volver a ella y al resolver una solicitud. La validación familiar y las operaciones sobre cuentas conservan el flujo v1.58.

Se verificaron en local, con Coordinación, la consulta del listado, el detalle y el conteo. Se validaron las rutas de decisión con una referencia inexistente y la actualización visual con una solicitud simulada. El conteo real mostró una pendiente con el plazo superado. Se conservaron intactas la solicitud real, las 111 publicaciones, las 111 matrículas y las 122 cuentas con sus hashes y estados.


### Validación de nombres abreviados en solicitudes familiares

Cuando un DNI identifica una ficha única, el ERP distingue la coincidencia exacta de un nombre abreviado. Para considerar una abreviación, deben coincidir al menos dos palabras completas del nombre registrado, sin contar una palabra más veces de las que aparece en la ficha. Coordinación, Dirección y Administración pueden resolver el caso después de verificar la identidad y la representación familiar. Se conservan la ficha institucional y las demás reglas de elegibilidad.

### Rotación local de contraseñas · coordinación v1.63

Se rotaron las 122 cuentas existentes en Identidad. Cada cuenta recibió una temporal individual de 24 bytes aleatorios, persistida en Identidad únicamente como hash Argon2id, con cambio obligatorio en el siguiente acceso. Se conservaron los usuarios, roles, permisos, habilitaciones, resguardos y bloqueos. Las sesiones de Identidad, Aula y ERP y las autorizaciones y recuperaciones previas de Identidad se revocaron. El respaldo privado previo abarcó Identidad, la custodia y las tablas de sesiones de Aula y del ERP habitual.

La custodia local conserva su nombre de archivo histórico y admite temporales vigentes de todos los tipos de cuenta, incluidas las que están en resguardo. Identidad retira la entrada al cambiar la contraseña y depura temporales invalidadas al arrancar. La custodia y el respaldo permanecen fuera del repositorio y de las rutas web. Los flujos de matrícula y registro familiar conservan sus mecanismos de entrega y aprobación.

Pasaron las 18 pruebas de Identidad. Se verificó desde el ERP local que Identidad acepta las nuevas temporales de Administración, Dirección y Coordinación y conduce al cambio obligatorio. Las solicitudes familiares quedaron intactas. Se conservaron las 111 publicaciones, las 111 matrículas y las 122 cuentas.


### Preparación del primer despliegue · coordinación v1.68

El repositorio define un Compose exclusivo de producción, parametriza orígenes y retornos OIDC y prepara un flujo manual de publicación y despliegue por digests. La migración inicial usa instantáneas de las tres bases y SeaweedFS, con comparación privada de recuentos y huellas. Las actualizaciones ordinarias operan sobre el almacenamiento del VPS y requieren respaldo previo si hay migraciones nuevas.

Por SSH se comprobaron 4 vCPU, 13 GiB de RAM disponibles, 173 GB libres, Nginx activo y los tres puertos de BBS disponibles. El usuario SSH requiere autenticación interactiva para sudo. Los subdominios aún no resuelven y Cloudflare requiere reconectar la cuenta. La migración, la instalación, DNS y TLS y la validación de apertura siguen pendientes. [Operación de producción](../../../operacion/PRODUCCION.md).


### Recuperación del arranque ERP tras la restauración inicial

El historial del ERP local y de la copia restaurada contiene V1–V9 y V13–V17. El inventario de restauración incluye ese historial y la copia del VPS coincide con el respaldo de origen. Los SQL de Asistencia V10–V12 se probaron en bases desechables y quedaron pendientes en las bases persistentes. El esquema conserva la clave de borrador sin actor, carece del historial de decisiones y mantiene el límite de adjuntos de 2 MB. Flyway rechazó las tres versiones inferiores a V17 al arrancar con la primera imagen de producción.

Se conservaron los tres SQL y su orden, con versiones V18, V19 y V20. No se editaron migraciones aplicadas ni filas del historial. Las pruebas focalizadas de migración y arquitectura pasaron. En una copia aislada del ERP real, Flyway añadió las tres versiones, respetó el historial anterior y la API respondió saludable. El inventario confirmó 111 matrículas, 111 publicaciones, 118 ediciones y 13 imágenes. La aplicación en el VPS requiere verificar el historial vivo, respaldar el estado previo y desplegar la imagen corregida con acceso público cerrado.


### Recuperación productiva y validación privada previa a apertura

El operador confirmó la recuperación de los nueve contenedores, V18–V20 aplicadas, inventario conservado y una copia privada verificada. Por SSH se comprobó HTTP 200 en ERP, Aula, registro familiar y salud de Identidad. Las rutas de documentos, solicitudes y administración de cuentas rechazaron acceso anónimo con 401. Aula y ERP anunciaron el emisor y retorno OIDC HTTPS correctos y cookies Secure, HttpOnly y SameSite Lax. Quedan pendientes el certificado real de origen, Nginx privado y el recorrido autenticado con autorización documental.

El volumen existente de SeaweedFS se declara externo por su nombre actual. El cambio de Compose evita reclamar como propio un volumen aprovisionado fuera de Compose. El temporizador de respaldo aún no está instalado en el VPS y quedó preparado junto con la solicitud del certificado para ejecución con sudo. GitHub Actions publicó las imágenes y manifiestos de instalación y de recuperación; el entorno de despliegue no contiene todavía credenciales ni variables SSH. Cloudflare requiere reconexión. El acceso público permanece cerrado.


### Certificado de origen y conexión de GitHub Actions

El temporizador de respaldos está activo y el CSR del VPS pasó la validación de firma. El operador confirmó que se conservó el volumen existente de SeaweedFS y se verificó el respaldo previo. Cloudflare sigue pidiendo reconexión. El certificado, DNS y validación autenticada quedan pendientes; continúa cerrado el acceso público.

El entorno GitHub de BBS contiene una clave SSH dedicada y la huella del VPS. Se añadió la verificación manual sin despliegue. El instalador preparado necesita sudo para autorizar la clave con comando forzado y limitar su uso a verificar o desplegar BBS. La primera comprobación desde Actions queda pendiente de esa autorización en el VPS.


### Validación TLS privada y DNS de Sistema BBS

Después de la instalación, la primera sonda del ERP reportó un SAN distinto. La revisión posterior por SSH confirmó que los tres virtual hosts sirven por SNI la misma hoja emitida por Cloudflare Origin CA para ERP, Aula e Identidad. Los tres nombres pasan la validación de cadena y nombre en loopback, con HTTP 200, y la IP de origen devuelve 403 para cada virtual host. La recarga de Nginx se completa de forma asíncrona, lo que es compatible con el error transitorio. El instalador local ahora espera a que Nginx presente la huella esperada para cada SNI antes de declarar éxito.

Luego de verificar el bloqueo se crearon únicamente los tres registros A proxied de BBS. Desde el exterior, los tres certificados de borde validan y las peticiones reciben 403 con el bloqueo vigente. La regla de Full (strict) se mantiene limitada a BBS. Por HTTPS privado se aceptaron las credenciales temporales autorizadas de Coordinación y de un estudiante y se comprobó el paso obligatorio de cambio inicial. Quedan pendientes las operaciones posteriores al cambio, incluida la descarga autenticada. Se conserva la pausa de GitHub Actions.


### Última validación privada antes de apertura

El temporizador productivo está habilitado para las 03:15 UTC. Al revisar el VPS todavía no había una primera ejecución automática registrada. El respaldo privado de recuperación ya se había verificado. Para cerrar la validación se preparó un recorrido asistido por SSH que contrasta los seis recuentos vivos, ejercita la misma unidad de respaldo programada y verifica salud. Las pruebas de login, cambio inicial, permisos, cierre federado y PDF propio o ajeno requieren las credenciales introducidas directamente en el VPS por operadores autorizados. Las solicitudes se consultan en solo lectura. No se crean cuentas ni expedientes de prueba ni se cambia una contraseña real fuera del flujo normal del titular.

La instalación sigue restringida a loopback. La confirmación de preparación para apertura depende del resultado del recorrido autenticado y del respaldo; el acceso público se habilitará únicamente con autorización expresa. El despliegue manual de GitHub Actions sigue postergado.


### Trazado del primer acceso estudiantil

El diagnóstico productivo confirmó una cuenta habilitada, sin resguardo ni bloqueo, con cambio inicial pendiente y temporal coincidente. Una traza por HTTPS privado de la misma cuenta siguió Aula, el autorizador OIDC y el formulario de Identidad. El formulario entregó CSRF y la sesión usó una cookie segura. Identidad aceptó el POST y condujo a cambio inicial con HTTP 200. Se cerró esa sesión sin cambiar la contraseña.

El rechazo anterior no se reprodujo. El verificador antiguo agrupaba los errores de HTTP y de navegación en un mismo mensaje. Se preparó una consulta histórica de solo lectura y una prueba privada exclusiva para el estudiante, que conserva el destino HTTP al informar un fallo y permite al titular elegir su nueva contraseña antes de comprobar vista, descarga propia y cierre. No se realizaron cambios a la aplicación ni restablecimientos. El acceso público y el despliegue por Actions siguen pendientes.


### Resultado de la aceptación privada

El operador confirmó en producción el cambio inicial del estudiante, el inicio de sesión con la nueva contraseña, la visualización y descarga de la libreta propia con contenido idéntico y el cierre federado. Coordinación ya había validado el ingreso, la consulta de solicitudes familiares, la restricción de Administración de cuentas y el cierre. El inventario conservado fue de 122 cuentas, 111 matrículas, 111 publicaciones, 118 ediciones, 13 imágenes y una solicitud familiar. Los tres nombres tienen DNS y HTTPS válidos con Full (strict) para BBS.

Por SSH se verificó la última ejecución exitosa de la unidad de respaldo a las 21:43:58 UTC y el temporizador activo a las 03:15 UTC. La primera activación automática sigue pendiente y usa la misma unidad ya ejecutada con éxito. La auditoría histórica no atribuyó el rechazo inicial a la cuenta estudiantil validada. Se mantiene el bloqueo en Nginx, con permiso solo para loopback.

Queda una comprobación de aceptación antes de recomendar la apertura: confirmar en producción que una sesión estudiantil autenticada recibe una denegación al solicitar una libreta de otro titular. El control pasó en una prueba aislada previa. La vista y descarga propias quedan aceptadas y no requieren repetición. La apertura exige autorización expresa. El despliegue por GitHub Actions sigue postergado.


### Apertura pública autorizada

El propietario autorizó y ejecutó la apertura de BBS. La verificación externa independiente confirmó HTTP 200, HTML y validación TLS en Aula, ERP e Identidad (login). Nginx permanece activo. La comprobación de coexistencia dio HTTP 401 en la ruta protegida de Valana y HTTP 200 en Moodle de prueba y el sitio bostonbbs.com. La URL boston.edu.pe respondió 403 y su upstream 4321 rechazó la conexión desde el VPS; test.boston.edu.pe no resolvió y el dominio raíz eliascapellan.edu.pe respondió 404. Esas sondas no confirman esos sitios y no se modificaron sus configuraciones ni servicios.

Se verificaron únicamente las páginas de acceso tras la apertura. La ejecución automática inicial del respaldo y la prueba productiva de rechazo de una libreta ajena conservan su estado previo. El despliegue de GitHub Actions sigue postergado.
