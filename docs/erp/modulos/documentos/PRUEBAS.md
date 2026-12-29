# Pruebas · Documentos

El 18/12/2026 se ejecutó `mvn -q '-Dtest=DiagnosticoPdfTest,LotesSiagieTest,ArquitecturaModularTest' test` con Java 25, PostgreSQL y SeaweedFS efímeros. Resultado: **5 pruebas aprobadas**. Flyway aplicó V1–V13 en la base aislada.

| Evidencia | Resultado |
|---|---|
| Diagnóstico PDF | Sintético con ceros iniciales, página vacía, líneas en página intermedia y obstáculo geométrico. Otro caso comprueba PDF ilegible. |
| Cuatro libretas privadas, solo en memoria | PDFBox verificó campos y ambas líneas. Primero primaria 4/4, segundo primaria 6/6, cuarto secundaria 5/5, quinto secundaria 5/6. Segundo primaria marcó ambas zonas con espacio limitado. Las demás quedaron como candidatas. |
| API, permisos y persistencia | MockMvc, PostgreSQL y S3 real aislado. Acepta 50 y rechaza 51, bloquea otro lote, rechaza rol, ausencia de CSRF y consulta ajena. Comprueba duplicado, PDF inválido, reanudación de turno vencido y progreso final. Los conteos institucionales, de asistencia y de la cola ordinaria permanecieron iguales. |
| Arquitectura | Spring Modulith verificó los límites de los siete módulos. |
| Maqueta | Ejecutada en jsdom. Se comprobó carga ficticia, progreso, detalle de espacio limitado y reinicio. |

Las muestras reales se leen solo cuando la variable local `BBS_MUESTRAS_SIAGIE` contiene los cuatro archivos en el orden indicado, separados por `|`. No se versionan, suben al bucket de pruebas ni registran valores personales. Sin esa variable el caso de originales se omite y se conservan los casos sintéticos.

## Cierre técnico del 18/12/2026

La prueba de ERP Web con Vitest comprobó recuperación de un lote tras volver a entrar, carga solo de la posición pendiente y apertura del detalle que devuelve la API simulada. La compilación de la imagen ERP Web pasó.

El lote de 50 de `LotesSiagieTest#mideLoteAutenticadoDeCincuentaConErroresIndependientes` pasó con MockMvc autenticado, PostgreSQL y SeaweedFS aislados. Incluyó 46 PDF distintos con diagnóstico, un duplicado y tres rechazos independientes: corrupto, 41 páginas y dimensión de 1 600 pt. La prueba adicional de PDF comprimido por encima del presupuesto decodificado pasó. Se repitió la extracción de las cuatro muestras porque los límites afectan su ruta de procesamiento. Todas conservaron el resultado anterior.

| Medición en la máquina local | Resultado |
|---|---:|
| Entrada sintética | 50 archivos, 73 862 bytes |
| Recepción mediante API de prueba | 3,418 s |
| Procesamiento secuencial directo | 3,438 s |
| CPU acumulada del proceso JVM durante procesamiento | 7,437 s |
| Heap usado en JVM al inicio / pico muestreado tras archivos | 95,6 / 151,7 MiB |

La medición usa archivos pequeños, excluye arranque y espera del planificador, y no mide memoria total del contenedor. Los límites no garantizan aislamiento productivo.

En Compose local se validó la copia previa y se sustituyeron solo las imágenes del ERP. Flyway aplicó V13 sobre V9 y los conteos de Personas, Matrículas, Oferta, Asignaciones y Asistencia se mantuvieron. Mediante HTTP en `127.0.0.1:8089`, el login OIDC real de Coordinación y CSRF permitieron recibir un PDF ficticio válido y otro inválido, encolar, consultar progreso y comprobar revisión y error. Se verificó la entrada de la pantalla en navegador. La prueba de UI con sesión simulada y la prueba HTTP real son verificaciones separadas.

## Incremento 2

- `IncorporacionSiagieTest` usa PostgreSQL aislado, sesiones ERP sintéticas y destinos de integración HTTP simulados. Comprueba confirmación individual y por lote, concurrencia, acceso al lote, interruptor de Dirección, conflictos de titular y tutor, regularización del nacimiento, matrícula ordinaria 2027 y exclusión del historial de Aula y Asistencia tras reconciliar.
- `CuentasSiagieTest` levanta Identidad y PostgreSQL aislados. Comprueba el token de servicio real, permisos, generación en resguardo para ambos roles, colisiones y preservación de una cuenta suspendida con contraseña personalizada.
- `MatriculasHttpTest`, `ArquitecturaModularTest` y las pruebas focalizadas de Identidad verifican regresiones. ERP Web compila y su prueba de Documentos comprueba el diálogo de confirmación y el estado de cuenta.

Para revisión local, abra **ERP → Documentos**, elija un lote terminado y revise el diagnóstico de un PDF de 2026. Confirme ese PDF o el lote y consulte el resultado por posición. Use **Actualizar estado de cuentas** después de que procese la integración. En Dirección puede cambiar el interruptor. Las cuatro libretas aceptadas se conservaron para revisión del propietario; las escrituras de prueba utilizaron registros sintéticos aislados.

### Seguimiento de visibilidad

Abra el diagnóstico ya incorporado y navegue desde **Registros vinculados** hacia el estudiante, el tutor provisional y la matrícula. La conciliación anterior se puede desplegar en el mismo detalle. En **Personas** busque el apellido del tutor y abra la ficha de solo lectura. En el expediente de matrícula compruebe **Primaria · 1.º A**, el estado **Finalizada** y **Sin proyección** en Aula.

Pasaron ocho pruebas focalizadas de ERP, veinte de interfaz y la compilación de ERP Web. La consulta autenticada de solo lectura en el entorno local confirmó las fichas vinculadas, la búsqueda por apellido, la sección del expediente y el diagnóstico original. Los conteos se conservaron en una incorporación, una tutoría y dos cuentas en resguardo, ambas deshabilitadas. La actualización local de ERP mantuvo el esquema V14.

### Ajustes finales del directorio y Documentos

Pasaron nueve pruebas focalizadas de backend, catorce de interfaz y la compilación de ERP Web. El caso de directorio comprobó resultados mezclados en tres páginas, búsqueda sin tildes, filtros, total único y exclusión de los provisionales en los selectores ordinarios. Las pruebas de interfaz verificaron la fila en la misma tabla, su ficha de solo lectura y la distinción entre incorporación completada, regularización pendiente y diagnóstico original.

La comprobación autenticada de solo lectura en el ERP local usó la incorporación ya existente. Confirmó que el tutor cuenta en el resultado unificado y se excluye con vigencia activa o en selectores ordinarios. Documentos conserva los datos pendientes y la conciliación original. Se mantuvieron los conteos de personas, matrículas, libretas, incorporaciones, tutores, tutorías y cuentas, con ambas cuentas en resguardo deshabilitadas. El esquema local continúa en V14.

## Incremento 3A

Las tres pruebas de `FirmasDocumentalesTest` pasaron en PostgreSQL y SeaweedFS aislados. Cubren carga y rechazo de PNG, versiones conservadas e idempotencia, denegación sin sesión y por rol, CSRF, descarga sin caché, acceso anónimo directo a SeaweedFS denegado, conciliación sin altas académicas, autorización y revocación por Dirección, alcance por tipo documental y año, prioridad por sección y relevo con historial.

También pasaron la prueba de arquitectura modular, una regresión del diagnóstico SIAGIE con SeaweedFS y tres pruebas de interfaz de Documentos. La compilación de ERP Web verificó ambos recorridos. Los ensayos de escritura usaron imágenes y titulares sintéticos aislados.

La verificación inicial en ERP V15 con OIDC real de Coordinación comprobó el registro vacío, las tutorías de referencia y el rechazo de una carga inválida con el token CSRF del navegador. Se conservaron los conteos de personas, matrículas, libretas, incorporaciones y tutorías SIAGIE.

Tras incorporar el titular institucional se ejecutaron cuatro pruebas de firmas, una de arquitectura modular, cuatro de ERP Web y la compilación de ERP Web. Se comprobó el registro idempotente por Dirección, el rechazo de un titular institucional en tutorías y relevos, y una autorización acotada a la función, el tipo documental, la vigencia y la versión.

La comprobación autenticada local en V16 verificó diez PNG privados, nueve titulares pendientes con sus tutorías y una autorización de la versión combinada para Dirección general en SIAGIE 2026. La API sin sesión y el acceso directo anónimo a SeaweedFS denegaron la lectura. Los conteos académicos, documentales previos y de Identidad se conservaron.

Para revisar, abrir **Documentos → Firmas y sellos**, seleccionar **Dirección institucional**, su serie combinada y **Versión 1**. La autorización figura debajo de **Ver imagen privada**. En **Tutorías**, elegir 2026 para consultar las nueve asignaciones. En **Titulares e imágenes** se distingue el estado pendiente de los tutores.
## Incremento 3B

- Las cuatro variantes privadas se leyeron en memoria y se ensayaron con marcas gráficas sintéticas. Se verificaron sus páginas de firma, incluso la página intermedia y la muestra con espacio limitado. Las copias conservan el texto y el render original fuera de las firmas.
- La prueba integrada usa PostgreSQL y SeaweedFS aislados. Verifica el ámbito organizado, el contraste de cada PDF, los duplicados de un lote mixto, la autorización única para dos secciones compatibles, la reanudación tras recibir una firma faltante, la confirmación de Identidad simulada y la ausencia de proyección académica.
- Se verificaron publicación automática, confirmación, descarga autenticada y reemplazo por nueva versión sin perder la publicación previa durante la revisión. La interfaz comprueba la carga organizada y los recorridos de recepción, diagnóstico y registro de firmas.

Pasaron 16 casos focalizados de backend y arquitectura, 5 de interfaz y la compilación de ERP Web. La prueba de regresión de 50 PDF sintéticos midió 3,946 s de carga y 2,848 s de diagnóstico, con 151,5 MiB de pico de heap muestreado en la JVM de pruebas. Estas cifras corresponden al diagnóstico de los PDF sintéticos. El firmado y la publicación se midieron funcionalmente en el lote mixto aislado.

En el ERP local se verificaron la migración V17, la compilación servida y el acceso autenticado de Coordinación y Dirección. Se conservaron los conteos de registros institucionales, libretas y versiones de firma. El ERP local permanece disponible para el piloto del propietario, con cero nuevas publicaciones.

Para revisar en local, abrir **Documentos → Libretas SIAGIE**, elegir carga libre u organizada y seleccionar la modalidad de publicación. En un PDF con tutor pendiente, Dirección debe contrastar el nombre y elegir una versión de firma. Tras completar firmas o autorizaciones, usar **Reanudar pendientes**. Una copia en modalidad confirmada se puede revisar en **Ver PDF firmado** antes de publicarla. Las escrituras de prueba se hicieron con datos sintéticos aislados.


## Certificados de talleres

- ERP: prueba de importación de varios talleres, tildes, entradas vacías, homónimos, grados inválidos y duplicados. Verifica borradores, errores individuales, CSRF, roles, emisión y publicación idempotentes, historial, integridad, denegación de acceso anónimo y cruzado y visibilidad de la última edición. Pasaron la prueba de certificados, la regresión de libretas propias y `ArquitecturaModularTest`.
- Aula: 36 pruebas de API exitosas. Las dos interfaces compilaron en Docker.
- HTTP local con OIDC, PostgreSQL y SeaweedFS: búsqueda por DNI e importación de tres inscripciones de dos estudiantes ficticios. La revisión no guardó borradores. Se emitió y publicó para ambos estudiantes. El PDF propio abrió y se descargó con bytes idénticos y sin caché. Las peticiones anónimas devolvieron 401 y las cruzadas 404. Se comprobó que una edición emitida seguía oculta antes de publicar y que el contrato de libretas respondía.
- El PDF de prueba conserva la página de 1064,9 × 765,4 pt, la imagen de fondo y el contenido original. Contiene tres campos variables y una imagen de firma ficticia. Se revisó el resultado renderizado y se validó el PNG autorizado por separado, en memoria.
- La prueba preexistente de incorporación histórica y matrícula ordinaria sigue fallando en la aserción de envío a Identidad. El mismo fallo se reprodujo de forma aislada sobre `HEAD`, antes de estos cambios.
