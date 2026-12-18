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
