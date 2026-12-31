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


## Certificados de talleres

Implementación local de coordinación v1.104 en el tercer acceso de Documentos y en Mis documentos. La carga Excel y el alta manual reutilizan matrículas del periodo. Cada estudiante, taller y año tiene un registro con borradores, ediciones emitidas y publicación explícita. La corrección conserva el historial y la edición publicada hasta su sustitución. Identidad y el flujo SIAGIE se conservan.

El Word contiene el diseño como imagen. El PDF conserva la página apaisada de aproximadamente 1065 × 765 pt. Los campos superpuestos usan Helvetica Bold porque los adjuntos carecen de fuente editable. El modelo mantiene sus fechas impresas y permite emitir para 2026. Dirección registra plantilla y firma autorizada en el almacenamiento privado de certificados.

El entorno aislado `infra/compose.certificados-local.yaml` usa PostgreSQL, SeaweedFS y cuentas sintéticas independientes. ERP en `http://127.0.0.1:18089/documentos`, Aula en `http://localhost:18088/documentos` e Identidad en el puerto 19000, todos en loopback. Para levantarlo se utiliza un archivo privado de cuentas sintéticas y las variables locales de Compose. La prueba utiliza el modelo original en blanco y un sello ficticio. La base habitual mantiene su historial de migraciones.

### Revisión visual de Certificados de talleres

El ERP presenta los tres accesos de Documentos en una fila de columnas iguales. Certificados reutiliza indicadores, paneles, campos, botones, confirmaciones y tabla del ERP. El periodo se consulta junto al título. El registro individual y Excel tienen vistas separadas que comparten el listado de inscripciones por revisar. El Excel se descarga con una hoja y los cinco encabezados, sin datos. El catálogo se amplía junto al selector de taller.

La tabla tiene búsqueda sin distinción de tildes, filtro por estado, acciones por edición y desplazamiento contenido en pantallas estrechas. La emisión y la publicación muestran confirmaciones diferenciadas. En Dirección, la configuración privada conserva su panel desplegable. El refinamiento se aplica solo al frontend del entorno aislado. La revisión visual del propietario sigue pendiente.

La compilación del ERP y siete pruebas de regresión de Documentos pasaron. En Chrome autenticado se verificaron anchos de 1440, 768, 390 y 320 px, panel privado según rol, búsqueda por DNI, filtros, vista previa, historial, descarga de la plantilla vacía e importación de tres inscripciones sintéticas. Se cancelaron los dos diálogos sin emitir ni publicar.


### Segunda revisión de Certificados de talleres

La emisión 2026 se dibuja con PDFBox en una página de 1064,9 × 765,4 pt. El fondo, bordes, curvas, logotipo, marca de agua y líneas son vectores. Los textos y las fechas son seleccionables. El PDF original tenía una sola imagen visible y una referencia a Cambria sin texto extraíble. La reconstrucción usa Times Bold para marca y título, y Helvetica regular y negrita para el resto. El nombre largo puede ocupar dos líneas. El grado, nivel y sección se consultan en la matrícula y se imprimen como «1.º de Primaria, sección A».

La V22 agrega el catálogo 2026 por periodo y nivel con Ajedrez, Robótica y Francés. La selección y el Excel usan el mismo ámbito y se normalizan tildes, espacios y mayúsculas. Las nuevas emisiones requieren una plantilla de geometría 2 autorizada por Dirección. El PNG original de firma y sello se almacena únicamente en el bucket privado de Certificados y es la única imagen del nuevo PDF. Las ediciones anteriores conservan su archivo, su referencia de plantilla y su publicación.

Aplicación y revisión realizadas en el entorno local aislado de Certificados. La revisión manual del diseño queda pendiente.


Verificación de esta etapa: compilación de API y ERP Web, prueba modular, regresión de libretas propias y prueba focalizada de certificados con publicación, sustitución, acceso cruzado denegado e integridad. En Chrome de escritorio se importaron y emitieron tres muestras firmadas con el PNG real, de Primaria y Secundaria. Se verificaron las huellas de los PDF, las proporciones, colores y transparencia de la firma, las áreas de texto y el renderizado a 100 %, 200 % y 400 %. Las tres muestras quedaron emitidas para revisión privada. Se conservaron las dos publicaciones anteriores del entorno aislado.


### Creación, consulta y entrega en el piloto

En Certificados, el registro individual crea el PDF de la matrícula del periodo en una operación. Excel conserva revisión, corrección, duplicados y resultados por fila. Los certificados generados mediante Excel se pueden revisar y entregar juntos. La interfaz usa Pendiente y Entregado. Los controles de plantilla, corrección y versiones quedan en el contrato institucional interno.

La vista inicial consulta solo el resumen y las opciones de filtros. El servidor requiere taller, nivel, grado o sección, aplica los filtros combinados y devuelve hasta 15 filas con el total en la misma lectura. La oferta del periodo determina las opciones académicas. La V23 registra quién retiró el certificado y cuándo, conserva las ediciones y limita la unicidad a los registros activos. El retiro impide nuevas descargas por URL directa desde ERP y Aula, incluso para el titular. Los archivos guardados previamente por un usuario quedan fuera del alcance de la retirada.

La firma y el sello usan el mismo PNG y se escalan al 165 %. El centro se desplaza 20,9 pt a la izquierda y el borde inferior termina 40,2 pt bajo la línea. La comparación con los mismos datos verificó que los vectores, textos y píxeles fuera de esa área permanecen idénticos. No se regeneraron ediciones anteriores.


La validación del piloto comprobó en Chrome de escritorio que al entrar, cambiar filtros y limpiarlos no se solicitan certificados. El cambio de periodo se probó con opciones de prueba en el navegador, pues el piloto solo tiene 2026. Se verificaron creación con los datos de matrícula, vista y descarga, entrega individual y Excel, retirada con rechazo de la URL anterior y recreación. En PostgreSQL de pruebas, 16 coincidencias se dividieron en páginas de 15 y 1. Pasaron la prueba de arquitectura y las de certificados y libretas propias. La muestra con la firma ajustada quedó pendiente y las dos publicaciones previas se conservaron.


### Selección múltiple y filtros aplicados en el piloto

La creación manual reúne estudiantes de búsquedas por nombre o DNI y de aulas de la oferta del periodo. Las selecciones de matrícula y de taller se mantienen al alternar el panel derecho. Se conserva una matrícula por estudiante. Se puede seleccionar o desmarcar un aula, retirar estudiantes de la selección y marcar talleres individualmente o en conjunto. La cantidad prevista cuenta las combinaciones compatibles con el nivel. El resultado distingue creados, omitidos por duplicidad, errores y solicitudes sin confirmar ante una interrupción. La creación produce PDF pendientes. Publicar es una acción explícita y da acceso al titular en Mis documentos.

- `apps/erp/web/src/modules/documentos/SeleccionManualCertificados.tsx` contiene el selector manual, el panel derecho, el cálculo de combinaciones y la selección por aula.
- `apps/erp/web/src/modules/documentos/CertificadosTalleres.tsx` contiene `crearLote`, `publicar`, `buscarPagina`, `cambiarFiltro` y `limpiarFiltros`. Los filtros en edición y los aplicados se guardan por separado. Solo Buscar certificados aplica los nuevos filtros desde la página 1. La paginación y la actualización tras acciones usan la consulta aplicada. Limpiar o cambiar de periodo vacía la consulta.
- `apps/erp/web/src/modules/documentos/documentos.css` mantiene el diseño del ERP, limita el desplazamiento al panel de selección y protege los botones frente a nombres largos.
- `apps/erp/api/src/main/java/pe/boston/erp/documentos/api/CertificadosTallerController.java` expone `GET /matriculas/aula?anio&nivel&grado&seccion` bajo `/api/erp/v1/documentos/certificados-talleres`. Conserva `GET /matriculas?anio&buscar`, `POST /importar` y la consulta filtrada paginada. `POST /crear-lote` devuelve por inscripción `certificado`, `error` y `duplicado`. `POST /publicar-lote` recibe las parejas de identificador y edición. La ruta previa se mantiene por compatibilidad.
- `apps/erp/api/src/main/java/pe/boston/erp/documentos/application/CertificadosTaller.java` reúne `matriculasAula`, `crearListo` y el control de elegibilidad por matrícula y catálogo. La V23 existente impide duplicados activos incluso bajo concurrencia. Cada combinación se procesa en su transacción. La retirada conserva auditoría y bloquea la descarga por URL previa.
- `apps/erp/api/src/test/java/pe/boston/erp/documentos/IncorporacionSiagieTest.java` comprueba consultas por aula, catálogo por nivel, respuesta por fila, concurrencia, paginación, publicación privada y retirada.

No se agregó una migración. Se reutilizan el PDF vectorial y la geometría de firma aprobados.


Verificación de selección múltiple en el piloto: la compilación de API y ERP Web y las diez pruebas focalizadas pasaron (tres de API y siete de Documentos Web). En Chrome de escritorio se comprobaron búsqueda por nombre y DNI, el botón sin quiebre con un nombre largo, selección individual y por aula, alternancia de paneles, exclusión y selección de talleres. De 14 matrículas de prueba se seleccionaron 13 para Francés y Robótica. Se crearon 26 PDF pendientes, con un nombre de 156 caracteres incluido. Al repetir se omitieron 26 duplicados y la prueba simultánea sobre una misma combinación dejó una sola creación. El lote de 26 queda pendiente en el piloto para revisión.

La consulta conservó los resultados al editar filtros, mantuvo los filtros aplicados al paginar (15 por página) y volvió a la página 1 al buscar de nuevo. Se verificó la limpieza y el cambio de periodo con una opción simulada, pues el piloto solo tiene 2026. Con cuentas sintéticas se verificaron Excel de cinco columnas, vista previa, publicación individual y masiva, acceso exclusivo en Aula, retirada con URL denegada, recreación y lectura de libretas propias. Las publicaciones de verificación se retiraron después de la prueba. No se probaron móviles ni tabletas en esta etapa.


### Formato definitivo de Excel y publicación masiva directa

Esta decisión sustituye el formato anterior de cinco columnas. El XLSX debe tener una sola hoja y exactamente dos encabezados, **Nombre completo** y **Talleres**. La segunda celda de cada fila separa talleres por comas. La plantilla descargable contiene solo esos encabezados. La revisión usa exclusivamente el periodo elegido en el ERP. Busca el nombre completo normalizado por tildes, mayúsculas y espacios, en el orden de nombres y apellidos o el orden inverso exacto. Admite matrículas vigentes y finalizadas, incluidas las históricas de SIAGIE, y obtiene su nivel, grado y sección. Si hay más de una matrícula elegible, requiere revisión.

La revisión distingue nombre inexistente, estudiante conocido sin matrícula elegible, coincidencia ambigua, taller inexistente o fuera del periodo, taller incompatible con el nivel, campos vacíos, estructura inválida y duplicados. Cada combinación válida puede continuar aunque otras tengan errores. Las fórmulas y los datos fuera de las dos columnas se marcan por fila. Los encabezados incompatibles impiden la revisión. La creación posterior sigue dejando los certificados pendientes.

- `apps/erp/api/src/main/java/pe/boston/erp/documentos/domain/ImportacionTalleres.java` valida el XLSX de dos columnas y conserva el número de fila.
- `apps/erp/api/src/main/java/pe/boston/erp/documentos/application/CertificadosTaller.java`, en `revisar`, cruza las matrículas del periodo, el catálogo, los duplicados del archivo y los certificados activos. Conserva `POST /api/erp/v1/documentos/certificados-talleres/importar` con parámetros `anio` y `archivo`, y el flujo `/crear-lote`.
- `apps/erp/web/src/modules/documentos/CertificadosTalleres.tsx` muestra los datos académicos resueltos en la revisión y ejecuta `publicar(lote)` al pulsar Publicación masiva. Un bloqueo síncrono evita dos ejecuciones y el botón se deshabilita mientras se procesa. El endpoint `/publicar-lote`, el lote seleccionado y las confirmaciones de publicación individual, eliminación y retirada se conservan.
- `apps/erp/web/src/modules/documentos/plantilla-certificados-talleres.xlsx` contiene la plantilla vacía. `apps/erp/api/src/test/java/pe/boston/erp/documentos/IncorporacionSiagieTest.java` cubre el formato, el periodo, la ambigüedad, la compatibilidad y los duplicados.

No se agregó una migración. La preparación de producción queda pendiente de aprobación.


Verificación: compilaciones de API y Web correctas. Pasaron tres pruebas focalizadas de API y arquitectura, y siete pruebas de Documentos Web. Las pruebas automatizadas incluyeron homónimos, periodo incorrecto, taller incompatible, formato anterior rechazado, campos vacíos, duplicados y libretas propias. En Chrome de escritorio se descargó la plantilla de dos columnas, se revisaron tres combinaciones válidas y tres con errores y se verificó que los tres PDF quedaran pendientes antes de publicar. Un doble clic produjo una sola petición sin diálogo con el botón deshabilitado. Se verificaron el acceso exclusivo en Aula, el retiro de los documentos sintéticos de prueba y las confirmaciones de publicación individual y eliminación. El registro manual y la consulta de libretas se probaron en el piloto.

### Tarjetas y confirmaciones de escritorio en el piloto

Esta revisión repone la confirmación explícita de publicación masiva y conserva el formato Excel de dos columnas. El diseño y las comprobaciones de interfaz se limitan a escritorio. La referencia de Chrome es 1440 px. Los ajustes para móviles y tabletas quedan aplazados.

- `apps/erp/web/src/modules/documentos/CertificadosTalleres.tsx` mantiene la selección manual en el estado del módulo para compartir los contadores con la cabecera. El diálogo reutilizable `Confirmar` presenta publicación individual y masiva, eliminación y retirada desde las tablas existentes. La publicación masiva muestra la cantidad exacta del lote antes de confirmar. Cancelar, cerrar y pulsar Escape conservan el lote y devuelven el foco al control que abrió el diálogo. Se conserva el bloqueo de ejecución y la actualización de las tablas.
- `apps/erp/web/src/modules/documentos/SeleccionManualCertificados.tsx` presenta una zona debajo de los controles con coincidencias, aula, selección actual o catálogo. Las tarjetas de estudiantes y talleres se activan en toda su superficie y conservan el control por teclado mediante casillas. Las selecciones persisten entre vistas. El cálculo usa las combinaciones autorizadas por nivel.
- `apps/erp/web/src/modules/documentos/documentos.css` contiene la cuadrícula de hasta cinco tarjetas por fila, los estados de selección, el diálogo y las transiciones de 240 ms. Respeta la preferencia de movimiento reducido.

Se conservan los contratos de matrículas, `/crear-lote`, `/publicar-lote` y la consulta paginada. Esta intervención se aplica en el ERP web del piloto con las migraciones existentes. Continúa pendiente la aprobación visual y funcional del propietario.

La compilación de ERP web y las siete pruebas de Documentos pasaron. Pasaron también las tres pruebas de API seleccionadas para certificados, libretas propias y arquitectura. En Chrome a 1440 px se comprobaron cinco columnas, nombres largos, búsqueda por nombre y DNI, selección de un aula de 14 con una exclusión, persistencia al alternar vistas y previsión de 26 certificados con dos talleres. Se verificaron la plantilla Excel de dos columnas, los filtros aplicados, la paginación de 15 filas y el movimiento reducido.

La prueba de escritura del piloto creó tres PDF sintéticos y omitió un duplicado. Se publicó uno de manera individual y dos en una sola petición masiva tras confirmar el total. Cancelar, cerrar y pulsar Escape no enviaron escrituras. Se verificaron eliminación pendiente, retirada de los publicados, rechazo de sus URL retiradas en ERP, recreación posterior y acceso propio y cruzado desde Aula con cuentas sintéticas. Los certificados creados para la prueba se retiraron o eliminaron mediante el flujo normal y conservaron su auditoría. El ERP aislado queda accesible en `http://127.0.0.1:18089/documentos`.

### Desplazamiento y transiciones de Crear certificado

El cuerpo del panel anterior tenía un límite de 340 px, desplazamiento propio y una animación solo al entrar. Ahora las coincidencias, el aula y los estudiantes seleccionados crecen con todas las tarjetas devueltas, en la misma cuadrícula de cinco columnas a 1440 px. El desplazamiento es el de la página. Se retiró la leyenda visible «Seleccionar por aula». El grupo conserva su nombre accesible y las cuatro etiquetas y campos comparten la misma alineación vertical.

- `apps/erp/web/src/modules/documentos/SeleccionManualCertificados.tsx` incorpora `PanelManualAnimado`. Conserva temporalmente la vista saliente e impide interactuar con ella. Durante una consulta, mantiene la última vista visible sin controles activos hasta recibir el resultado. `ResizeObserver` mide la altura natural y Web Animations interpola durante 240 ms. Si otra interacción interrumpe la animación, se retoma desde la altura visible. Al desmarcar una tarjeta en Ver selección, el foco vuelve a ese botón.
- `apps/erp/web/src/modules/documentos/documentos.css` modifica `.cert-manual-controles`, `.cert-aula` y `.cert-panel-seleccion-cuerpo`. Las clases `.cert-panel-seleccion-transicion`, `.cert-panel-seleccion-entrada` y `.cert-panel-seleccion-salida` combinan altura, opacidad y un desplazamiento de 3 px. La capa de transición recorta solo lo que queda fuera de la altura animada y carece de desplazamiento propio. El movimiento reducido desactiva la animación.

Los endpoints y las reglas de negocio permanecen intactos. Se conservan el mínimo de búsqueda, el filtrado por aula, las selecciones y el cálculo de combinaciones. El alcance se limita a Crear certificado en el piloto de escritorio. Continúa pendiente la revisión visual del propietario.

La compilación del ERP web y las siete pruebas focalizadas de Documentos pasaron. En Chrome a 1440 px se comprobaron 18 coincidencias, un aula de 14 matrículas y una selección de 15 estudiantes. Las tres vistas mostraron todas las tarjetas devueltas sin scroll interno. Se comprobaron la alineación de los cuatro campos, los fotogramas intermedios al crecer y reducirse el panel, la selección individual y global, los cambios rápidos de vista, la persistencia de selecciones, el retorno de foco y el movimiento reducido. La prueba no generó escrituras ni errores JavaScript. El ERP piloto respondió HTTP 200 en `http://127.0.0.1:18089/documentos`. La comprobación visual se limitó a Chrome de escritorio.

### Filtros combinados y consulta automática de Certificados

La consulta automática sustituye la búsqueda manual mediante botón en Consultar certificados. La vista comienza vacía mientras Taller, Nivel, Grado y Sección estén en Todos o Todas. Cada cambio aplica los filtros combinados y vuelve a la primera página. Se conservan las 15 filas por página y se descartan las respuestas de consultas superadas.

- `apps/erp/web/src/modules/documentos/CertificadosTalleres.tsx` gestiona filtros, página, respuesta vigente y recarga después de crear, publicar o retirar. Al retirar un filtro, los demás conservan sus valores compatibles con la oferta.
- `apps/erp/web/src/modules/documentos/SeleccionManualCertificados.tsx` combina texto y filtros académicos con 220 ms de espera antes de solicitar. El enfoque del campo Estudiante conserva el panel. Nivel y grado traen todas las secciones, y borrar el texto recupera el ámbito académico. Los botones de selección global afectan solo a las matrículas visibles. El componente compartido `PanelResultadosCertificados` conserva la vista anterior mientras carga, con controles inactivos, y anima opacidad y altura en 240 ms. Mantiene altura natural y respeta el movimiento reducido.
- `apps/erp/api/src/main/java/pe/boston/erp/documentos/api/CertificadosTallerController.java` y `apps/erp/api/src/main/java/pe/boston/erp/documentos/application/CertificadosTaller.java` amplían `GET /api/erp/v1/documentos/certificados-talleres/matriculas/aula` con `seccion` y `buscar` opcionales. `GET …/matriculas` admite `nivel` opcional cuando aún no se eligió un grado. El servidor aplica el mismo periodo, elegibilidad, autorización y reglas de coincidencia. La búsqueda general mantiene el límite de 25 y la consulta por grado devuelve todas las coincidencias.
- `apps/erp/api/src/test/java/pe/boston/erp/documentos/IncorporacionSiagieTest.java` cubre dos secciones del mismo grado, exclusión de otro grado y búsquedas por nombre y DNI.

Se conservan el contrato paginado de certificados y las operaciones de creación, publicación y retirada. El cambio no requiere migraciones. La validación visual se limita a Chrome de escritorio en el piloto.

Compilación de API y ERP web correcta. Pasaron siete pruebas focalizadas web y cuatro de API y arquitectura. En Chrome a 1440 px se comprobaron tres matrículas sintéticas de 3.º de Primaria en dos secciones, la restricción por sección, el enfoque sin cierre, la recuperación al borrar texto, la selección persistente y las operaciones globales sobre el resultado visible. La consulta automática se verificó con Francés, filtros combinados, 15 filas por página y retorno a la primera página al cambiar filtros. Una respuesta de prueba retenida se liberó después de la más reciente y no alteró sus resultados. Se verificaron las transiciones, el movimiento reducido, el acceso a la plantilla Excel, al PDF y al diálogo de publicación sin escrituras en el piloto.

### Retorno al listado y acciones compactas de Certificados

- `apps/erp/web/src/modules/documentos/SeleccionManualCertificados.tsx` devuelve la vista a estudiantes al enfocar o pulsar Estudiante, Nivel, Grado o Sección, incluso si el valor se conserva. La consulta depende del texto, el ámbito académico y el periodo. Cambiar entre Ver selección y el listado reutiliza la respuesta vigente y conserva estudiantes y talleres. El render común de `tarjetaEstudiante` elimina las iniciales de ambas vistas.
- `apps/erp/web/src/modules/documentos/documentos.css` alinea nombre y datos académicos en `.cert-tarjeta-estudiante` con 14 px de margen interior izquierdo y casilla a la derecha. Conserva la cuadrícula de cinco columnas, la altura natural, los colores de selección y la transición de 240 ms. En `.cert-acciones-consulta` aplica controles de 28 px, iconos de 13 px, separación de 8 px y radio de 4 px. La fila medida en Chrome tiene 39 px.
- `apps/erp/web/src/modules/documentos/CertificadosTalleres.tsx` usa la presentación compacta de `acciones` solo en Consultar certificados. El PDF conserva su enlace en una pestaña nueva. Publicar, Eliminar y Retirar conservan sus condiciones por estado y confirmaciones. `apps/erp/web/src/shared/ui/IconoInstitucional.tsx` reutiliza el documento institucional y define publicación y papelera.

Los endpoints, permisos y reglas de negocio permanecen intactos, al igual que Excel, generación, publicación, auditoría, Aula, Libretas SIAGIE y Firmas y sellos. La intervención también actualiza `docs/erp/modulos/documentos/MEMORIA_TECNICA_SIAGIE.md` y `docs/erp/modulos/documentos/ESTADO.md`.

La compilación del ERP web, las siete pruebas web de Documentos y la regresión de API de certificados pasaron. En Chrome a 1440 px se verificó el retorno con los cuatro campos sin cambiar valores ni repetir peticiones, incluido un retorno con texto. Se conservaron tres estudiantes y dos talleres. Se comprobaron las 14 tarjetas del aula, los nombres largos, la alineación, los tres controles compactos, el PDF y las confirmaciones de publicación, eliminación y retirada. La prueba de Chrome usó datos sintéticos y no realizó escrituras en el piloto. La regresión de API usó una base de pruebas temporal. Queda pendiente la revisión del propietario.

### Aprobación definitiva y registro de la publicación

El propietario aprobó el módulo completo y autorizó su despliegue. La versión de aplicación incluye ERP Web, ERP API, Aula Web y Aula API. Se conserva el vectorial, el catálogo 2026, la integración de documentos privados y las operaciones de publicación auditada. V21, V22 y V23 siguen el orden previsto. La plantilla y la firma de geometría 2 se verificaron por longitud y huella contra el registro activo del piloto. Los archivos se custodian fuera del repositorio y deben configurarse mediante la operación privada de Dirección.

El manifiesto de la ejecución de producción 51378079323 registró Identidad y Aula Web, pero su traza solo mostró la sustitución de Identidad. Un comando consumidor de entrada dentro del bucle reprodujo el paso de dos o más líneas a un componente procesado. `infra/produccion/desplegar.sh` lee el manifiesto en un descriptor independiente, y la prueba con cuatro entradas las procesó todas. `.github/workflows/produccion.yaml` permite publicar las imágenes de un cambio marcado `[bbs-imagenes]` sin activar el VPS y comprueba adicionalmente las regresiones de certificados y libretas propias.

La auditoría del árbol vigente detectó avisos preexistentes de Vite, React Router y parse5. Los manifiestos y lockfiles web se actualizaron a versiones compatibles y ambas auditorías quedaron sin vulnerabilidades. La prueba general `IncorporacionSiagieTest.confirmaPorLoteYEnParaleloSinProyectarHistoriaYPermiteIngresoOrdinario` reproduce la misma aserción fallida que la CI del commit base `2381c78`, ejecución 51378079040. La prueba sigue activa y el flujo productivo de matrículas y cuentas conserva su implementación. Las pruebas focalizadas de certificados y libretas se ejecutan por separado.

La ejecución 52569225771 se detuvo antes de publicar imágenes porque `AsistenciaMigracionTest` suponía que solo había tres versiones posteriores a V17. El ensayo ahora exige V18–V20 en la primera etapa y V21–V23 en una segunda. Conserva las comprobaciones previas y verifica después los hechos, borradores y adjuntos existentes. No se modificó el SQL aplicado.

La versión de las imágenes es `60e2ca9a42cf24c605b28a6d61df0ef071ccd6b6`. [Publicación y manifiesto inmutable](https://github.com/CuevaBenjamin-dev/boston-aula-virtual/actions/runs/52569715368).

| Componente | Digest publicado |
|---|---|
| ERP API | `sha256:f24f5e6710ac0e1f5000f7736fb9bed51dd9e2443b4b278ae6b8a3d87df12f46` |
| Aula API | `sha256:e03b832de59e2b3968767db24e450de008507283cf29fea020087ccdd909a518` |
| ERP Web | `sha256:7ec0839a80055245b532ee73dbb6c5f89a7850e57784c067c0262a7a3d1df699` |
| Aula Web | `sha256:068e43d339eefdaac68eed8801b37362d6b1735336520af9607eb2f4356ca927` |

La publicación del manifiesto mantiene pendiente la activación del VPS. El inventario privado, el respaldo y la instalación del desplegador corregido requieren sudo interactivo. Los tres servicios respondieron por HTTPS antes del corte. En el piloto con las dependencias actualizadas se verificó en Chrome a 1440 px el PDF propio en Aula, su descarga privada, la denegación a otra cuenta y el rechazo anónimo. También pasaron 38 pruebas de ERP Web, tres de Aula Web, 36 de Aula API y 18 de Identidad.

El operador instaló y verificó las herramientas corregidas en el VPS. El esquema vivo exportado, con historial hasta V20, se restauró en PostgreSQL 18.6 aislado. Flyway aplicó V21, V22 y V23 y validó los checksums. Se conservaron las filas de control sintéticas y se comprobaron los seis ámbitos de catálogo de 2026. La copia solo contenía estructura e historial de Flyway. El registro local de inventario previo terminó antes de mostrar recuentos o verificar el respaldo, por lo cual la activación requiere recibir ese inventario y comprobar la copia.

### Corrección de nombres SIAGIE en el Excel

El propietario confirmó que Certificados opera en producción y reportó que el Excel rechazaba nombres con el orden de SIAGIE. `IncorporacionSiagie.nombre` separa el original por coma y persiste apellidos y nombres por separado. El importador ya cruzaba el periodo y admitía matrículas vigentes o finalizadas, pero normalizaba el texto sin resolver el separador. Construía solo las dos variantes sin coma. La búsqueda manual usa términos parciales o DNI para que el operador seleccione y por ello podía devolver la misma matrícula. Excel conserva coincidencia completa con los datos estructurados.

- `apps/erp/api/src/main/java/pe/boston/erp/documentos/domain/ImportacionTalleres.java` normaliza con NFD, retira marcas de acento, aplica caja uniforme, compacta espacios Unicode y normaliza el espacio alrededor de una coma. `claveNombre` conserva esa frontera y admite también la coma de ancho completo.
- `apps/erp/api/src/main/java/pe/boston/erp/documentos/application/CertificadosTaller.java` usa las tres claves exactas de `clavesNombre` tanto para resolver matrículas elegibles como para distinguir sin matrícula de inexistente. `revisar` sigue mostrando ambigüedad con más de una matrícula elegible y devuelve nivel, grado, sección e identificadores con una coincidencia única. El contrato de `POST /api/erp/v1/documentos/certificados-talleres/importar` y las dos columnas se conservan. No hay migraciones.
- `apps/erp/web/src/modules/documentos/CertificadosTalleres.tsx`, `apps/erp/web/src/modules/documentos/documentos.css` y `apps/erp/web/src/shared/ui/IconoInstitucional.tsx` reutilizan `.cert-acciones-consulta` para Corregir y Quitar con edición y papelera. La búsqueda de la corrección manual trata la coma como separador de términos y sigue exigiendo una selección explícita.
- `apps/erp/api/src/test/java/pe/boston/erp/documentos/IncorporacionSiagieTest.java` incorpora un estudiante sintético por el flujo histórico de SIAGIE, comprueba la matrícula finalizada y cubre las tres formas, Unicode, orden inequívoco, período incorrecto, ambigüedad, varios talleres y duplicados.

El hotfix afecta ERP API y ERP Web. La plantilla, firma, datos institucionales y flujos de emisión, publicación y retirada no requieren cambios.

#### Resultado del hotfix

Commit de aplicación `ed730a0a506a4844693100b2c0eec0f202f1f014`. [Workflow de despliegue selectivo](https://github.com/CuevaBenjamin-dev/boston-aula-virtual/actions/runs/52614977119). El VPS confirmó exactamente `api-erp erp-web`, recreó ambos contenedores, comprobó su salud y confirmó el SHA. El JavaScript y el CSS servidos por HTTPS coincidieron byte a byte con la imagen publicada. Aula conservó sus recursos y publicó HTTP 200, e Identidad respondió con su metadato OIDC. La ruta privada de plantilla devolvió 401 a una petición anónima. La ventana no requirió migraciones ni cambios en registros, cuentas, plantilla o firma.

| Componente aplicado | Digest del manifiesto |
|---|---|
| ERP API | `sha256:4fd2642482e428063adbee22ed5c19ee95fa6511416621ed2f3872eadb9e6abe` |
| ERP Web | `sha256:61ee8b1ee9b4e6914f7e3b093b76ba93a701e785ad1fd58d1bc91a2a57d17be7` |

Pasaron 38 pruebas web, ocho pruebas focalizadas de API y la compilación. Chrome 1440 en el piloto comprobó el Excel con Unicode y varios talleres, los datos académicos, los controles de 28 px, Corregir y Quitar, la selección manual, la consulta y las confirmaciones de publicación, eliminación y retirada. La CI general volvió a registrar únicamente la aserción histórica de `confirmaPorLoteYEnParaleloSinProyectarHistoriaYPermiteIngresoOrdinario`, presente en el commit base. [CI completa](https://github.com/CuevaBenjamin-dev/boston-aula-virtual/actions/runs/52614977767).

La verificación autenticada en producción cruzó una revisión XLSX de dos columnas en memoria con una matrícula elegible del ERP. `APELLIDOS, NOMBRES` devolvió una sola coincidencia con los mismos identificadores, nivel, grado y sección. No se emitieron ni publicaron certificados y no se registró información personal. La consulta privada detectó que la plantilla de geometría 2 para 2026 no estaba activa.

## Equivalencia de Dirección y Coordinación en el ERP

El propietario autorizó en producción las mismas facultades operativas para `DIRECCION` y `COORDINACION`, incluida la activación del modelo oficial 2026 de Certificados de talleres. Esta política sustituye las restricciones históricas por rol descritas en los incrementos anteriores. La auditoría usa el sujeto que ejecuta la acción. La sesión devuelve el rol de Identidad sin convertirlo en el otro. Gestión de cuentas sigue reservada a `ADMINISTRADOR`.

- `apps/erp/api/src/main/java/pe/boston/erp/plataforma/AccesoErp.java` concentra la decisión en `gestionaErp`. `SeguridadWeb.java` y `SesionController.java` del mismo directorio la aplican a `/api/erp/v1/**`, incluida la especificación `/openapi`. Los prefijos específicos de cuentas y solicitudes de acceso familiar conservan sus reglas.
- Bajo `apps/erp/api/src/main/java/pe/boston/erp/documentos/api/`, `CertificadosTallerController.java` admite ambos roles en el `POST /api/erp/v1/documentos/certificados-talleres/plantilla` con CSRF y validación del PDF y PNG. `FirmasDocumentalesController.java` aplica el mismo acceso al alta del titular institucional, autorización y revocación de versiones en `/api/erp/v1/documentos/firmas`.
- `SiagieController.java` y `PublicacionSiagieController.java` comparten el ámbito institucional en `/api/erp/v1/documentos/siagie/lotes`. `documentos/application/LotesSiagie.java` permite a ambos consultar lotes de publicación de otros gestores y mantiene los lotes de diagnóstico y las cargas vinculados a su titular. El interruptor `PUT /configuracion-incorporacion` conserva el registro del sujeto real.
- Bajo `apps/erp/api/src/main/java/pe/boston/erp/`, `asistencia/AsistenciaErpController.java` y `asistencia/AsistenciaService.java` comparten permisos de calendario, movimientos y justificaciones en `/api/erp/v1/asistencia`. `personas/application/AutorizacionPersonas.java` reutiliza la misma política en las capacidades y las validaciones de Personas.
- En `apps/erp/web/src/`, `shared/api/sesion.ts` ofrece `gestionaErp` para `app/layouts/ErpLayout.tsx`, `app/solicitudesAcceso.ts`, `modules/asistencia/AsistenciaModulo.tsx`, `modules/asistencia/CalendarioAsistencia.tsx`, `modules/documentos/DocumentosModulo.tsx`, `modules/documentos/FirmasDocumentales.tsx` y `modules/documentos/ProcesamientoSiagie.tsx`. La cabecera sigue identificando el rol real.

La plantilla se administra con el registro privado del módulo y geometría 2 para 2026. La disponibilidad se consulta con `GET /api/erp/v1/documentos/certificados-talleres/plantilla?anio=2026`. Las pruebas productivas de permisos son de solo lectura y la activación es una operación separada de la emisión. El despliegue usa exclusivamente ERP API y ERP Web, con `migraciones=false`.

### Evidencia del despliegue

- El commit de aplicación `4dd4a58acb1f3f6fe13896f22fe4ffad8a52ab72` llegó a `main`. [.github/workflows/produccion.yaml](../../../../.github/workflows/produccion.yaml) ejecutó las pruebas focalizadas y desplegó ambos componentes con el manifiesto completo, sin migraciones. [Ejecución productiva 52619102226](https://github.com/CuevaBenjamin-dev/boston-aula-virtual/actions/runs/52619102226).
- `api-erp` quedó saludable con `sha256:7ab1970fe57e766e8e56ea76728475a9db4a7e3eacd1289328e25c351f728c6e`. `erp-web` quedó saludable con `sha256:9adb0a84ce4c6394675bc27353c09d0c2a4c7784d019616a04f0a92b36e6e1d1`. El JavaScript y CSS públicos coincidieron por SHA-256 con la imagen ERP Web de GHCR. ERP, Aula y descubrimiento OIDC respondieron HTTP 200 por HTTPS.
- Se aprobaron 32 pruebas locales de API y 14 de interfaz, compilación web y verificación documental. `FirmasDocumentalesTest`, `IncorporacionSiagieTest` y `PersonasHttpTest` verifican el sujeto de la autorización, los roles originales en sesión, la validación del modelo privado y el límite exclusivo de Administración. `AsistenciaModulo.test.tsx` y `FirmasDocumentales.test.tsx` ejercitan las acciones comunes. La ejecución productiva aprobó 11 pruebas focalizadas de API y 14 de interfaz.
- El CI general reproduce el fallo previo de `IncorporacionSiagieTest.confirmaPorLoteYEnParaleloSinProyectarHistoriaYPermiteIngresoOrdinario` al comprobar un envío de alta a Identidad. Ya se había observado en la base `2381c78`. [CI general 52619100013](https://github.com/CuevaBenjamin-dev/boston-aula-virtual/actions/runs/52619100013).

### Validación autenticada y activación privada

El PDF modelo y el PNG de firma y sello coincidieron por tamaño y SHA-256 con el registro privado aprobado del piloto. El PDF también coincidió con la huella del generador de producción. La sesión real de Coordinación registró ambos recursos en el almacenamiento de Certificados por el endpoint privado. La API devolvió HTTP 204 y confirmó `disponible=true` para 2026, que exige una plantilla activa de geometría 2. Se conservó el diseño y los recursos de Libretas SIAGIE. La prueba de producción se limitó a la activación y consultas sin emisión, publicación ni retirada de certificados.

En Chrome de escritorio a 1440 px se verificaron las pestañas de Documentos y la opción Dirección institucional de Firmas y sellos. La sesión de Coordinación obtuvo HTTP 200 en Inicio, Personas, Oferta, Matrículas, Asignaciones, Asistencia, Libretas SIAGIE, Firmas y sellos, catálogo de Certificados, OpenAPI y conteo de solicitudes familiares. Administración de cuentas devolvió HTTP 403, y las rutas anónimas de plantilla, firmas y OpenAPI fueron rechazadas. Dirección se verificó con sesiones OIDC sintéticas en pruebas del servidor y de interfaz. La verificación autenticada en producción se hizo con la cuenta de Coordinación disponible.

## Reconocimiento de nombres Excel en cualquier orden y corrección por fila

La revisión productiva de los nueve casos remitidos reprodujo el rechazo de las 26 combinaciones de estudiante y taller. La búsqueda manual usa fragmentos de cualquier posición para ayudar a un operador. La corrección anterior del importador comparaba tres concatenaciones exactas, por lo que seguía rechazando inversiones internas y diferencias de escritura. Se confirmó en el ERP una matrícula histórica finalizada del caso de referencia.

- `apps/erp/api/src/main/java/pe/boston/erp/documentos/domain/ImportacionTalleres.java` conserva exactamente las columnas Nombre completo y Talleres y los límites del XLSX. `palabrasNombre` normaliza caja, tildes, comas y espacios Unicode, ordena tokens completos y conserva repeticiones. `distanciaSugerencia` compara palabras sobrantes y faltantes para priorizar variantes cercanas, como omisiones, errores de una letra y permutaciones de letras adyacentes.
- `apps/erp/api/src/main/java/pe/boston/erp/documentos/application/CertificadosTaller.java` usa la consulta `MATRICULAS` del período, con estados VIGENTE y FINALIZADA. `revisar` asigna `matricula` únicamente para una coincidencia completa y única. Devuelve los datos oficiales y distingue nombre ambiguo, ausencia de matrícula elegible y estudiante no encontrado. Las sugerencias aproximadas son hasta ocho matrículas del periodo y requieren confirmación explícita. La búsqueda manual por nombre o DNI sigue disponible.
- `apps/erp/api/src/main/java/pe/boston/erp/documentos/api/CertificadosTallerController.java` conserva el multipart `POST /api/erp/v1/documentos/certificados-talleres/importar`. Añade `POST /api/erp/v1/documentos/certificados-talleres/importar/corregir`, con `anio`, `fila`, UUID `matricula` y la lista `talleres`. `corregirImportacion` vuelve a consultar la matrícula, el catálogo y los certificados activos. Los dos contratos requieren sesión ERP, CSRF y devuelven datos privados `no-store`. Son revisiones de solo lectura. La creación y su protección frente a concurrencia siguen en `/crear-lote` y en el índice de unicidad del esquema existente.
- `apps/erp/web/src/modules/documentos/CertificadosTalleres.tsx` agrupa por carga y número de fila, presenta candidatos sin seleccionarlos y aplica una sola confirmación a todos los talleres de la fila. Muestra el nombre oficial cuando se identifica la matrícula. Las correcciones conservan el catálogo por nivel, las inscripciones válidas y los errores por taller. `repetidasEnRevision` detecta también las combinaciones repetidas entre cargas.
- Las regresiones están en `apps/erp/api/src/test/java/pe/boston/erp/documentos/IncorporacionSiagieTest.java` y `apps/erp/web/src/modules/documentos/ImportacionCertificados.test.tsx`. El workflow `.github/workflows/produccion.yaml` incluye la prueba de corrección conjunta en el despliegue selectivo de ERP.

### Primer despliegue de la corrección y revisión en producción

Pasaron seis pruebas focalizadas de API, nueve de interfaz local, la compilación del ERP Web y la validación documental. La ejecución selectiva de producción pasó 12 pruebas de API y 15 de interfaz. El commit `add6015403e84355682ce3e18042b5ff5c8ff1f5` quedó activo, sin migraciones. [Workflow 52624779812](https://github.com/CuevaBenjamin-dev/boston-aula-virtual/actions/runs/52624779812).

- `api-erp` saludable con `sha256:0f5c6f0f256e6cb75b77151cfdb530184dcbf70d91c2d21e44d313c9c84e2a26`.
- `erp-web` saludable con `sha256:0052cfc8375b0e38aebcf253b91af8c1d76d4a29a48f83b95056ed9d88ae20e4`. JavaScript y CSS servidos coinciden por SHA-256 con GHCR.
- ERP, Aula y descubrimiento OIDC respondieron HTTP 200 por HTTPS. La plantilla oficial 2026 sigue activa y la corrección sin sesión se rechazó.

Las 26 combinaciones de las capturas se revisaron con Coordinación. Se recuperó la matrícula de dos filas con coincidencia exacta, detectando dos certificados previamente creados y dejando tres combinaciones aptas. Cinco filas ofrecieron sugerencias para sus 15 combinaciones. Otras dos filas, con seis combinaciones, quedaron inicialmente sin sugerencias. Chrome de escritorio a 1440 px confirmó que una sugerencia única requiere selección explícita y que el servidor revalida todos los talleres de la fila en una sola petición. La revisión no emitió ni publicó certificados.

### Diagnóstico focalizado de las dos filas restantes

Las consultas de solo lectura a `GET /api/erp/v1/personas` y `GET /api/erp/v1/documentos/certificados-talleres/matriculas` contrastaron los casos restantes. Una fila tenía una matrícula elegible con dos palabras idénticas y variaciones de una y dos ediciones en las otras dos palabras. La otra fila no arrojó una persona ni matrícula elegible en las búsquedas por palabras completas y combinadas.

`ImportacionTalleres.variacionesCompatibles`, `palabraCercana` y `hastaDosEdiciones` permiten sugerir el primer patrón únicamente si hay al menos dos palabras sustanciales exactas y ambas variantes se pueden emparejar. Se limita la variante de dos ediciones a palabras de al menos cinco caracteres. No cambia el criterio de selección automática ni el contrato de la API. La prueba sintética de incorporación histórica cubre el patrón combinado.

### Resultado final en producción

El ajuste ortográfico pasó las seis pruebas focalizadas de API y las doce verificaciones de API del workflow. El commit `e7d0ef76a56528fcff414273bb7e9539f086fc19` actualizó exclusivamente ERP API, sin migraciones. Quedó saludable con el digest `sha256:9cf5eb2c9c05ca6e64332b0ee55c6b0208c1b1585ed505a0d559ff1c42cbc725`. ERP Web mantuvo el digest `sha256:0052cfc8375b0e38aebcf253b91af8c1d76d4a29a48f83b95056ed9d88ae20e4` y los hashes del JavaScript y del CSS servidos coincidieron con esa imagen. ERP, Aula y el descubrimiento OIDC de Identidad devolvieron HTTP 200. [Workflow 52626379226](https://github.com/CuevaBenjamin-dev/boston-aula-virtual/actions/runs/52626379226).

La revisión final autenticada con Coordinación cubrió las nueve filas y 26 combinaciones. Dos filas se identificaron automáticamente. Tres combinaciones quedaron listas y dos se marcaron como certificados existentes. Seis filas, con 18 combinaciones, mostraron candidatos para revisión manual. En una fila, con tres combinaciones, las consultas de Personas y Matrículas no arrojaron una coincidencia verificable. Las comprobaciones productivas se limitaron a la revisión y corrección de solo lectura.

El CI general del primer commit volvió a reproducir el fallo previo de `IncorporacionSiagieTest.confirmaPorLoteYEnParaleloSinProyectarHistoriaYPermiteIngresoOrdinario` al verificar un envío de alta a Identidad. Las pruebas nuevas y los workflows selectivos de producción pasaron. [CI general 52624778738](https://github.com/CuevaBenjamin-dev/boston-aula-virtual/actions/runs/52624778738).

## Revisión de coincidencias e identificación SIAGIE sin DNI

En el Excel revisado hay prenombres omitidos, diferencias ortográficas y una ficha histórica pendiente de incorporación porque el original carece de DNI. El diagnóstico del PDF original verificó nombre, código exacto, ausencia de DNI y ámbito 2026. Los anexos reales se usan solo en las comprobaciones privadas.

- `apps/erp/api/src/main/java/pe/boston/erp/documentos/domain/ImportacionTalleres.java` separa palabras por puntuación y espacios, normaliza tildes y caja y mantiene multiplicidad. `comparar` empareja palabras una a una. Coincidencias sustanciales, partículas, una y dos ediciones pesan 10, 2, 7 y 5. La distancia por palabra incluye inserción, supresión, sustitución y transposición, incluidos cambios en prefijos o terminaciones. Dos ediciones requieren al menos cinco caracteres. Para sugerir exige al menos dos palabras sustanciales exactas, evidencia en ambos componentes del nombre, cobertura ponderada de 42 sobre 100 y hasta dos palabras adicionales en Excel. El orden añade preferencia a apellidos exactos. La puntuación no se expone como prueba de identidad.
- `apps/erp/api/src/main/java/pe/boston/erp/documentos/application/CertificadosTaller.java` conserva la selección automática exclusiva de una matrícula exacta y única del periodo. `revisar` devuelve `porRevisar` y las evidencias con hasta ocho sugerencias ordenadas. Conserva homónimos y resultados sin matrícula para revisión manual. La búsqueda en `GET /api/erp/v1/documentos/certificados-talleres/matriculas` admite nombre, documento, código SIAGIE y UUID institucional. `POST /importar/corregir` mantiene revalidación de matrícula, catálogo por nivel y duplicados.
- `apps/erp/web/src/modules/documentos/CertificadosTalleres.tsx` y `documentos.css` muestran Revisar únicamente en combinaciones cuya identidad no está resuelta. La ventana presenta Excel, periodo, talleres, candidato y evidencias. Confirmar aplica la matrícula a toda la fila. Descartar y cancelar tienen efectos locales. Una coincidencia aproximada nunca se preselecciona y los estados pendientes quedan fuera de la creación.
- `apps/erp/api/src/main/java/pe/boston/erp/documentos/api/SiagieController.java` admite `codigoComoCe` únicamente en la confirmación individual de un original. `IncorporacionSiagie.java` conserva DNI válido como usuario preferente y usa el código textual solo si falta DNI. Si faltan ambos, deja la incorporación en revisión. Un código genérico conserva una identificación provisional respaldada por la libreta. Una declaración individual permite registrar carné de extranjería, con auditoría, sin alterar el original. El flujo comprueba titular y ámbito y serializa el alta. El procedimiento individual requiere que el ámbito y el tutor del original sean los ya institucionalizados, sin altas adicionales de tutor.
- `apps/erp/api/src/main/java/pe/boston/erp/documentos/application/LotesSiagie.java`, `ProcesamientoLibretas.java` y `documentos/infrastructure/ConciliacionSiagie.java` permiten diagnosticar e identificar libretas sin DNI por código. El original mantiene la protección privada e idempotencia del flujo existente. `apps/erp/api/src/main/resources/db/migration/V24__identificador_estudiantil_siagie.sql` registra la declaración excepcional y delimita la integridad de fichas históricas sin fecha de nacimiento, conservando las validaciones ordinarias.
- `apps/erp/api/src/main/java/pe/boston/erp/plataforma/IntegracionInstitucional.java` identifica la fuente del usuario reservado. `services/identidad/src/main/java/pe/boston/identidad/IntegracionCuentasController.java` acepta códigos numéricos de hasta 24 caracteres, incluidos ceros iniciales, solo en la integración histórica. No activa la cuenta al incorporarla. `RegistroFamiliar.java`, `SolicitudesAccesoController.java` del ERP y `apps/aula/web/src/pages/RegistroFamiliar.tsx` admiten, para estudiantes del periodo excepcional, el código vinculado. `V11__identificador_estudiantil_familiar.sql` amplía la columna textual de Identidad. El apoderado y los flujos ordinarios conservan los requisitos anteriores.

### Pruebas automatizadas y comparación con la base

Pasaron 14 pruebas focalizadas de ERP API, las 19 pruebas de Identidad, 15 pruebas de ERP Web y tres de Aula Web. Compilaron los cuatro componentes afectados. Las pruebas sintéticas de coincidencias y revisión cubren el orden de palabras, repeticiones, diferencias ortográficas, apellidos frecuentes, evidencia visible y corrección conjunta. Las pruebas de incorporación cubren código con ceros iniciales, código provisional, declaración de CE, ausencia de identificadores, conflicto, idempotencia y cuenta en resguardo. La consulta de arquitectura verificó el alcance modular.

El CI general de `ef93f66` ejecutó 83 pruebas de ERP API, con un fallo y dos omisiones. Falló la misma aserción sobre el envío ordinario a Identidad en `IncorporacionSiagieTest.confirmaPorLoteYEnParaleloSinProyectarHistoriaYPermiteIngresoOrdinario` que ya fallaba en la base `add6015`. Las nuevas pruebas de esta intervención pasaron y la aserción existente conserva su contenido. [CI de la actualización](https://github.com/CuevaBenjamin-dev/boston-aula-virtual/actions/runs/52675433746) · [CI de la base](https://github.com/CuevaBenjamin-dev/boston-aula-virtual/actions/runs/52624778738).

### Activación y respaldo en producción

El commit `ef93f66c176e1c3501e6c016ab2dc6742924736c` quedó activo el 30/12/2026 UTC. El desplegador verificó el respaldo privado `privado/respaldos/20261230T040403Z` antes de aplicar ERP V24 e Identidad V11. El respaldo incluye las bases de ERP, Aula e Identidad y el almacenamiento privado de SeaweedFS. Compose activó las cuatro referencias inmutables del manifiesto y confirmó su salud. [Despliegue 52675434758](https://github.com/CuevaBenjamin-dev/boston-aula-virtual/actions/runs/52675434758).

| Componente | Digest del manifiesto aplicado |
|---|---|
| Identidad | `sha256:5b9cc163b4b03e0d0211e6ba415194fdbde50aa6b9695a6e4578df619ced9721` |
| ERP API | `sha256:54359709420c5f927e738411b51515df1af1051f75c1935d1cd9c04c719d54fd` |
| ERP Web | `sha256:69e794d433c59a6f860c116b1bb82f2cdf8da6222480657af438e6f660fd65e3` |
| Aula Web | `sha256:bc983ab0ef19a6493c2d3cdb946ca0d1306ff9d84a9a12ff9bdd03a2a3f0943c` |

ERP, Aula y el descubrimiento OIDC de Identidad devolvieron HTTP 200 por HTTPS. Los JavaScript y CSS servidos de las dos aplicaciones web coinciden por SHA-256 con sus respectivas imágenes en GHCR. La salud institucional confirmó el rechazo anónimo en las rutas privadas revisadas. Aula API y los proxies permanecieron en sus versiones previas.

### Revisión de las filas reales

En el periodo 2026 y con sesión de Coordinación, las filas 52, 59, 60, 73, 93 y 107 devolvieron un candidato elegible cada una y estado Por revisar. La fila 103 quedó Por revisar sin candidato antes del alta autorizada. En Chrome de escritorio a 1440 px se verificó Revisar solo en filas pendientes, la evidencia del candidato y la ausencia de selección inicial. Cancelar dejó la fila intacta. La revisión se hizo sin crear ni publicar certificados.

### Continuación del alta individual en producción

El propietario confirmó que la búsqueda previa en producción devolvió cero fichas de Personas, cero identificadores históricos y cero usuarios coincidentes en Identidad. Con Coordinación se comprobó `GET /api/erp/v1/documentos/siagie/lotes/configuracion-incorporacion` habilitado, `GET /api/erp/v1/personas` sin ficha por el identificador y `POST /api/erp/v1/documentos/certificados-talleres/importar` con los tres talleres de la fila 103 aún pendientes de una matrícula elegible.

El ERP recibió el PDF oficial en un lote privado de una posición mediante `POST /api/erp/v1/documentos/siagie/lotes`, `PUT /{id}/archivos/1` y `POST /{id}/diagnosticar`. `GET /{id}` devolvió `DUPLICADO` con `HASH_REPETIDO`. `LotesSiagie.procesarUno` y `LotesSiagie.duplicado` detectaron un diagnóstico previo de los mismos bytes. `SiagieController.recientes` y `consultar` permiten verificar los lotes visibles. El diagnóstico previo elegible no apareció entre los lotes individuales visibles de la sesión. El alta, la matrícula y la edición privada requieren resolver primero la ubicación y el modo del diagnóstico exacto. Se preparó una consulta privilegiada de solo lectura por huella para ese paso. Los lotes y registros privados se mantienen fuera del repositorio.

### Alta con carné y publicación de la libreta en producción

El 30/12/2026 se localizó por huella exacta el PDF oficial, ya diagnosticado en un lote automático. El ajuste de ERP API `290e594` reutiliza la posición individual al declarar el carné, conserva la verificación del titular y reanuda solo esa libreta. Se registraron y verificaron la ficha con el carné principal, la condición de estudiante, la matrícula histórica finalizada de 5.º de Secundaria, sección A, de 2026, y la confirmación de la cuenta por Identidad. [Primer despliegue](https://github.com/CuevaBenjamin-dev/boston-aula-virtual/actions/runs/52776865832).

El diagnóstico anterior carecía de huella documental. `IncorporacionSiagie.completarHuellaDeLibreta` y `LotesSiagie.huellaDocumental` la completan con la declaración individual y el identificador ya vinculados. La repetición idempotente de `POST /api/erp/v1/documentos/siagie/lotes/{lote}/archivos/{posicion}/incorporar` reanudó la misma posición con el commit `4dcddff`. No se recargó ni alteró el original, ni se reactivó el resto del lote. Ambos despliegues actualizaron solo la API del ERP y pasaron sus 16 pruebas focalizadas sin migraciones. [Despliegue de la recuperación](https://github.com/CuevaBenjamin-dev/boston-aula-virtual/actions/runs/52781133497).

Se verificaron la ficha y la matrícula con las consultas institucionales, el vínculo en `GET /{lote}/incorporaciones`, la primera edición publicada y vigente en `GET /{lote}/libretas` y su PDF privado con sesión institucional. La descarga rechazó el acceso anónimo. La cuenta conserva el flujo de habilitación familiar y el carné como usuario. No se inició sesión como la estudiante ni se emitieron certificados.
## Registro familiar y apoderamiento institucional

### Apoderamiento a partir de solicitudes aprobadas

Identidad conserva el nombre y el DNI declarados para el adulto en `familiar_solicitudes`. Esa declaración por sí sola no es un apoderamiento del ERP. Desde **Solicitudes de acceso → Ver aprobadas**, Dirección o Coordinación puede abrir una solicitud y registrar un apoderamiento por cada estudiante aprobado. El ERP contrasta la ficha estudiantil, exige verificación institucional y recupera el DNI declarado desde Identidad. Reutiliza una ficha de Personas por DNI vigente o crea la ficha adulta con su teléfono verificado. El registro requiere parentesco o sustento de la autorización. El vínculo vigente se puede consultar en Matrículas. Este flujo no genera una matrícula ni una cuenta del adulto y no incorpora declaraciones históricas en bloque.

El commit `233c485cd7295c99214c3c36e37dfccbd4d2d0cb` agrega `resueltas`, `apoderado` y `vincular` en `apps/erp/api/src/main/java/pe/boston/erp/plataforma/SolicitudesAccesoController.java` y adapta `IntegracionInstitucional.registroFamiliar`. `PersonasServicio` y `PersonasParaMatriculas`, bajo `apps/erp/api/src/main/java/pe/boston/erp/personas`, reutilizan las reglas de identidad, parentesco y vigencia. La interfaz está en `apps/erp/web/src/app/router/SolicitudesAcceso.tsx`. `services/identidad/src/main/java/pe/boston/identidad/RegistroFamiliar.java` y `RegistroFamiliarController.java` exponen el historial y la declaración mediante la integración autenticada. El servicio de Personas registra la asociación con el operador institucional.

El ERP agrega `GET /api/erp/v1/administracion/solicitudes-acceso/resueltas`, `GET /api/erp/v1/administracion/solicitudes-acceso/{id}/apoderado` y `POST /api/erp/v1/administracion/solicitudes-acceso/{id}/apoderamiento`. Identidad agrega `GET /api/identidad/integracion/v1/familiar/resueltas` y `GET /api/identidad/integracion/v1/familiar/{id}/apoderado`. El despliegue de esta entrega solo requiere Identidad, API ERP y ERP Web. No requiere migraciones.

Las dos ejecuciones individuales de Identidad se cancelaron en cola y sin artefactos publicados. Con la aprobación de ambos cambios se consolida el lanzamiento de Identidad, API ERP, ERP Web y Aula Web mediante el manifiesto del workflow de producción. La API de Aula conserva su versión. [Primera ejecución](https://github.com/CuevaBenjamin-dev/boston-aula-virtual/actions/runs/52815218883) · [Reintento individual](https://github.com/CuevaBenjamin-dev/boston-aula-virtual/actions/runs/52818505288).

### Corrección de contraseñas y acceso 2026

El ERP indica **Pendiente de primera activación** o **Cuenta previamente activada** por cada estudiante elegible. Al aprobar una solicitud 2026 con una cuenta ya activada, enumera los estudiantes afectados y ofrece cancelar o aprobar y actualizar la contraseña, según el detalle devuelto por Identidad. `SolicitudesAccesoController.decidir` transmite al `PUT /api/identidad/integracion/v1/familiar/{id}` exclusivamente los identificadores elegibles confirmados en el `PUT /api/erp/v1/administracion/solicitudes-acceso/{id}`. `IntegracionInstitucional.registroFamiliar` conserva el 409 de confirmación requerida. `RegistroFamiliar.decidir` y `activar` comprueban el estado actual, aplican la clave recibida de forma transaccional y registran el operador en la auditoría. La guía de Identidad detalla la contraseña histórica descartada, la revocación y la eliminación del bloqueo temporal. [Registro familiar 2026 y acceso estudiantil](../../../identidad/README.md#registro-familiar-2026-y-acceso-estudiantil).

Las páginas locales de revisión son [Registro familiar de Aula](http://localhost:18188/registrar-estudiante) y [Solicitudes de acceso del ERP](http://127.0.0.1:18189/administracion/solicitudes-acceso). Las pruebas del flujo usan exclusivamente datos sintéticos en el proyecto aislado `bbs-familiar-2026`. No se aplicaron migraciones nuevas ni cambios retroactivos. Las solicitudes anteriores requieren una nueva solicitud con confirmación expresa si la familia quiere cambiar de contraseña.

Validación local con 17 pruebas de Identidad (`CuentasSiagieTest`, `CuentasControllerTest`, `ClaveInicialControllerTest`, `IntegracionCuentasControllerTest`), cinco del ERP (`SolicitudesAccesoControllerTest`, `ArquitecturaModularTest`) y 15 de ERP Web para Asistencia y Documentos. Compilaron ERP Web y Aula Web. En Chrome a 1440 px se confirmó el enlace de WhatsApp, primera activación desde el ERP, ingreso por Aula, aviso privado por hijo, cancelación, aprobación mixta, revocación de la sesión anterior, rechazo de la clave sustituida, ingreso correcto tras seis fallos, rechazo de la solicitud sin cambio de acceso y envío ordinario 2027. También se registró un apoderamiento sintético desde el historial y se comprobó su aparición en Matrículas, sin cuenta ni matrícula para el adulto. `python scripts/validar-docs-erp.py` validó los documentos.

### Lanzamiento consolidado del 30/12/2026

La revisión `ce46eba908837adb76295036baf40f9a8d562f1d` reúne los commits aprobados. Se reutilizaron las 37 pruebas y la validación visual del piloto, se comprobaron los documentos y se prepararon cuatro imágenes `linux/amd64` usando la caché local. Se canceló la ejecución consolidada antes de que obtuviera ejecutor o publicara artefactos. Tras autenticar la publicación alternativa en GHCR, se verificaron los cuatro digests en el registro y se entregó un único manifiesto al desplegador oficial `/opt/sistema-bbs/desplegar.sh no ce46eba908837adb76295036baf40f9a8d562f1d`. [Ejecución de GitHub Actions cancelada](https://github.com/CuevaBenjamin-dev/boston-aula-virtual/actions/runs/52821561605).

| Componente | Digest publicado y aplicado por el desplegador |
|---|---|
| Identidad | `sha256:0ff332d522b69f9561f7b5220ad48f129cf43291eeee485fb4282b17054e4965` |
| API ERP | `sha256:530a3446f92b81f18eec0dfeff1d8c97522fc0f485601e5079b471c9b44af71f` |
| ERP Web | `sha256:abc334803386529fdd6cf65cae67bb9a23bfed2901c86d2d4f0d0aa86c70e436` |
| Aula Web | `sha256:852d78d48f79ef0894ac689c383230310c02fb2925e92b0b39a6886eb06fdf67` |

El VPS recreó los cuatro contenedores del manifiesto, confirmó su salud y emitió `Despliegue validado` a las 19:35 UTC. El despliegue conservó los volúmenes productivos y guardó la configuración de imágenes anterior mediante el mecanismo de versiones del VPS. Flyway no tenía migraciones nuevas para estas imágenes, por lo que el procedimiento no creó otro respaldo de bases de datos. Las comprobaciones del registro fueron de solo lectura y se reutilizó la evidencia del piloto para el flujo de contraseñas y apoderamiento.

ERP Web sirvió `/assets/index-CpC-ivxE.js` con el apoderamiento y la confirmación de actualización de contraseña. Aula Web sirvió `/assets/index-Bx0VC8is.js` con la ayuda de WhatsApp y el aviso de registro anterior. La configuración OIDC de Identidad respondió HTTP 200. El historial de solicitudes del ERP y los documentos privados de Aula respondieron HTTP 401 sin sesión.

El cotejo final de solo lectura en el VPS confirmó los cuatro digests completos del manifiesto y el commit `ce46eba908837adb76295036baf40f9a8d562f1d` en `version.env`. `docker ps` mostró los prefijos `0ff332d522b6`, `530a3446f92b`, `abc334803386` y `852d78d48f79` para Identidad, API ERP, ERP Web y Aula Web respectivamente. Los cuatro contenedores estaban saludables. La API de Aula, ambos proxies, SeaweedFS y PostgreSQL conservaban su tiempo de actividad anterior al corte.

### Integración de apoderamientos en la aprobación 2026, primera versión del piloto

Este apartado conserva la evidencia del piloto anterior. La [versión vigente](#apoderamiento-por-declaración-aprobada) sustituye el formulario de verificación y el procedimiento descrito aquí.

El inventario productivo de solo lectura del 30/12/2026 encontró 123 solicitudes 2026 con al menos un hijo aprobado, 80 DNI declarados distintos y 94 pares distintos de adulto y estudiante. En ERP había cero vínculos de apoderamiento, históricos o vigentes. Identidad conserva DNI y nombre completo declarado del adulto, identificadores y estados de cada estudiante. Carece de campos históricos para separar los nombres y apellidos del adulto, acreditar su parentesco o recuperar su teléfono. La aprobación anterior resolvía el acceso y exigía una acción posterior para registrar el apoderamiento. Personas obtiene la condición Apoderado de los vínculos y Matrículas obtiene los titulares vigentes de esa misma relación.

`apps/erp/api/src/main/java/pe/boston/erp/plataforma/SolicitudesAccesoController.java` integra un plan de apoderamiento en `PUT /api/erp/v1/administracion/solicitudes-acceso/{id}`. Dirección o Coordinación verifica una sola ficha del adulto y acredita por cada hijo el parentesco o la autorización sin parentesco. La ejecución toma el DNI de Identidad, conserva la ficha y el contacto institucional existente, puede completar un teléfono vacío si está verificado y utiliza los estados devueltos por Identidad para limitar el alta a los estudiantes aprobados. Una discrepancia de identidad o parentesco, la falta de evidencia o un vínculo no vigente quedan para revisión. El bloqueo por DNI y la unicidad documental serializan el alta familiar. Los eventos de Personas conservan el operador y la referencia a la solicitud. El ERP y el servicio de Identidad conservan transacciones independientes. Si Identidad responde y el ERP no puede completar el registro, la regularización del historial permite recuperar los vínculos sin una nueva solicitud familiar.

`services/identidad/src/main/java/pe/boston/identidad/RegistroFamiliar.java` añade el año al contrato interno `GET /api/identidad/integracion/v1/familiar/{id}/apoderado`. El flujo de contraseña y sus decisiones siguen en Identidad. La verificación del adulto requiere el rol de gestión de Personas. Una cuenta con rol exclusivamente Administrador puede revisar o rechazar una solicitud 2026 y deriva su aprobación a Dirección o Coordinación.

`apps/erp/web/src/app/router/SolicitudesAcceso.tsx` incorpora la verificación, previsualización y regularización en Solicitudes de acceso. `apps/erp/web/src/modules/matriculas/MatriculasModulo.tsx` muestra nombre, documento, parentesco y teléfono disponible de todos los apoderados vigentes. `apps/erp/web/src/modules/personas/api.ts`, `apps/erp/api/src/main/java/pe/boston/erp/personas/api/PersonaDto.java` y `apps/erp/api/src/main/java/pe/boston/erp/personas/infrastructure/PersonasRepositorio.java` añaden el teléfono a las referencias ERP de Personas. El filtro Apoderado y la ficha del adulto usan las relaciones existentes. `apps/erp/api/src/main/java/pe/boston/erp/personas/PersonasParaMatriculas.java` expone `registrarApoderadoFamiliar`, que junto con `vincularApoderadoDeclarado` en `apps/erp/api/src/main/java/pe/boston/erp/personas/application/PersonasServicio.java` permite registrar el vínculo aun sin teléfono. Las otras operaciones de alta y vinculación conservan la validación de contacto. `apps/erp/api/src/main/resources/db/migration/V25__apoderamiento_sin_telefono.sql` sustituye únicamente la función de integridad. Conserva la exigencia de teléfono para docentes y personal institucional y las demás condiciones de V24.

#### Regularización histórica

1. En el ERP, abrir **Solicitudes de acceso → Ver aprobadas** y revisar una solicitud 2026. Los nombres y apellidos nuevos y la relación se completan a partir de lo conservado o de evidencia institucional. El teléfono se deja vacío si no está verificado.
2. Usar **Previsualizar regularización**. `POST /api/erp/v1/administracion/solicitudes-acceso/{id}/regularizacion` tiene `previsualizar=true` por defecto, calcula personas y vínculos por solicitud y devuelve el estado por hijo aprobado sin escribir. Los 80 adultos y 94 pares declarados son el universo de revisión, no una estimación de altas. Una ficha ambigua, una discrepancia, un vínculo cerrado o datos insuficientes requieren revisión.
3. Tras autorización de la regularización productiva, usar **Regularizar vínculos** o el mismo endpoint con `previsualizar=false`. El ERP relee el historial, recalcula los candidatos y omite los vínculos vigentes o históricos. Una repetición deja en cero las nuevas altas para esos mismos vínculos. No se requiere repetir el registro familiar.

Pasaron 14 pruebas de ERP (`ApoderamientoFamiliarTest`, `SolicitudesAccesoControllerTest`, `PersonasHttpTest` y `ArquitecturaModularTest`), ocho de Identidad (`CuentasSiagieTest`), la compilación de ERP Web y el validador documental. PostgreSQL sintético aplicó V25 y comprobó una madre sin teléfono con dos hijos aprobados, un tercer hijo no aprobado, dos apoderados del mismo estudiante, reutilización de DNI sin sobrescribir el contacto, repetición de la aprobación, regularizaciones concurrentes y una nueva ejecución con cero altas, y exclusión de un vínculo revocado. La prueba HTTP también confirmó el filtro de Personas, los estudiantes vinculados en la ficha y el contexto de Matrículas.

El despliegue posterior requiere autorización expresa, respaldo previo por V25 y actualización coordinada de Identidad, API ERP y ERP Web. La previsualización calcula incrementos por solicitud. En solicitudes repetidas se debe releer el plan después de cada alta y evitar sumar planes iniciales como si representaran personas distintas. La regularización productiva queda pendiente de autorización independiente.

#### Piloto de revisión visual del 31/12/2026

El proyecto aislado `bbs-familiar-2026` quedó disponible en [Solicitudes de acceso del ERP local](http://127.0.0.1:18189/administracion/solicitudes-acceso), con el usuario sintético `revision.apoderados`. Se reconstruyeron Identidad, API ERP y ERP Web. Flyway aplicó V25 a la base local del piloto y Compose confirmó la salud de los tres servicios. Los datos se añadieron a las bases locales con identificadores sintéticos y se conservaron los demás escenarios.

- **Aprobación nueva.** La solicitud pendiente de Lucía Rivera Piloto incluye a Alba y Bruno Rivera Muestra. Registrar `Lucía` como nombres y `Rivera Piloto` como apellidos, dejar el teléfono vacío e indicar `MADRE` para ambos hijos. Confirmar la verificación institucional y elegir **Aprobar tras validación**. En Personas, buscar a Lucía Rivera Piloto con la condición Apoderado y abrir su ficha para revisar los dos estudiantes vinculados.
- **Matrículas.** Abrir el [expediente de Alba](http://127.0.0.1:18189/matriculas/e3d28624-f8c8-5395-80ad-9c71b9068192) después de la aprobación. Apoderamiento vigente debe mostrar a Lucía con el documento y el parentesco, aun si falta el teléfono.
- **Historial.** En **Ver aprobadas**, revisar a Elena Torres Piloto y su vínculo con Clara Torres Muestra. La previsualización sin evidencia devuelve cero altas y señala que falta verificación. El escenario sintético supone una fuente institucional que confirma `Elena`, `Torres Piloto` y `MADRE`. Tras registrarla y confirmar la verificación, la previsualización debe indicar una persona y un vínculo. **Regularizar vínculos** permite aplicarlos en la base local. La siguiente previsualización debe devolver cero altas.

En el historial real, el DNI y el nombre permiten buscar la ficha existente o iniciar la revisión de identidad. El teléfono sigue siendo opcional. Si la relación consta en una fuente institucional, el operador la registra y continúa desde la solicitud archivada. Si corresponde a una persona sin parentesco, usa el sustento de la autorización verificada. Cuando la evidencia es insuficiente, el vínculo queda pendiente de revisión sin solicitar otro registro familiar.

Comprobación de preparación en Chrome de escritorio a 1440 px. Se confirmó el inicio de sesión, la revisión de la solicitud de ambos hermanos, el control de verificación, las previsualizaciones históricas 0/0 y 1/1 y el acceso a Personas y al expediente local de Matrículas. Los dos casos quedaron en su estado inicial para la revisión del propietario. No se repitieron las suites automatizadas.

### Apoderamiento por declaración aprobada

En Solicitudes de acceso, Dirección o Coordinación aprueba normalmente. El ERP usa el DNI y el nombre completo conservados por Identidad en `GET /api/identidad/integracion/v1/familiar/{id}/apoderado`. `SolicitudesAccesoController.decidir` registra el apoderamiento para los estudiantes efectivamente aprobados. En **Ver aprobadas**, **Regularizar vínculos** aplica el mismo criterio para todos los hijos aprobados de esa solicitud, sin un formulario adicional. El endpoint `POST /api/erp/v1/administracion/solicitudes-acceso/{id}/regularizacion` aplica con `previsualizar=false` y conserva su consulta previa de solo lectura. La confirmación expresa para sustituir una contraseña existente sigue siendo parte de la aprobación cuando corresponde.

`PersonasServicio.registrarApoderadoFamiliar` conserva íntegro el nombre declarado sin asignar apellidos por inferencia. `vincularApoderadoFamiliar` y `PersonasRepositorio.apoderamientoFamiliar` guardan el vínculo con la solicitud y el operador. V26 permite guardar ese origen, el apellido vacío en una ficha nueva y el parentesco sin declarar. Las fichas existentes se reutilizan por DNI sin actualizar sus datos. Se respetan los vínculos cerrados y el bloqueo por DNI evita altas duplicadas. Este flujo no da de alta matrículas ni cuentas para el adulto.

La interfaz de `SolicitudesAcceso.tsx` conserva la aprobación y una acción por solicitud histórica. `PersonasModulo.tsx` muestra «Nombre declarado» en las fichas sin separación de apellidos y «Solicitud familiar aprobada» en los nuevos vínculos. Matrículas sigue consultando el apoderamiento vigente de cada estudiante.

El lanzamiento incluyó un respaldo previo, V25 y V26 en API ERP y las versiones correspondientes de Identidad y ERP Web. La autorización cubrió el despliegue y la regularización histórica.

La comprobación focalizada `ApoderamientoFamiliarTest` pasó con PostgreSQL sintético y V26. Confirmó el nombre declarado en una única ficha de Personas y el apoderamiento vigente en las Matrículas de dos estudiantes. El mismo caso comprobó que la regularización era idempotente y conservaba un vínculo cerrado. ERP Web compiló para la revisión de escritorio.

#### Producción y regularización del 31/12/2026

Se publicó `35d5df2f16404fb8c3b6b2a641460c865fa31bd0` desde la caché local en GHCR y se aplicó el manifiesto mediante `/opt/sistema-bbs/desplegar.sh yes`. El historial del VPS detectó únicamente V25 y V26 pendientes, ambas en API ERP. Antes del corte el desplegador verificó `privado/respaldos/20261231T124542Z`. El respaldo incluye las tres bases, el almacenamiento privado y la configuración necesaria para recuperar BBS. El desplegador recreó los tres contenedores seleccionados, confirmó la salud institucional y el rechazo del acceso anónimo. ERP Web sirvió `/assets/index-C-Spk4Kv.js`. Se reutilizó la validación local ya aprobada.

| Componente | Digest aplicado |
|---|---|
| Identidad | `sha256:dc68277d2285defad6d5f4ec7659cbbf9acaf3911f875ae13379b07aff0b2a5e` |
| API ERP | `sha256:c4278cb844b89f605e893b027ae1af2e172c973fc0356f4545dfbdc1d7a3cd0d` |
| ERP Web | `sha256:1cb030a70474add399d7741939fa1c251a0c4dddb6e4a36beee13cf66b30591f` |

Con la sesión institucional se procesaron las 143 solicitudes aprobadas de 2026 devueltas por el historial mediante `POST /api/erp/v1/administracion/solicitudes-acceso/{id}/regularizacion?previsualizar=false`. Se crearon 92 fichas por DNI y 109 apoderamientos vigentes. Se registraron 51 coincidencias con vínculos que ya estaban vigentes al procesar la solicitud, incluidas solicitudes repetidas del mismo par. El lote terminó sin errores HTTP, casos pendientes ni reactivaciones. La comprobación focalizada posterior encontró una misma ficha en Personas y en dos contextos de Matrículas del periodo 2026.
