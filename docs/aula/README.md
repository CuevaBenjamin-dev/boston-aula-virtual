# Aula Virtual — estado local

La implementación de Aula conserva su API y Web independientes, la base `aula_boston` y las migraciones Flyway V1–V25. Identidad autentica las cuentas y el ERP es la fuente de verdad institucional. El informe verificable de este corte está en [Aula 01](INCREMENTO_AULA_01_2026-11-20.md).

## Plan Lector 2027

La ruta estudiantil `/plan-lector` reutiliza las tarjetas y acciones de la interfaz documental. `PlanLectorEstudiante.tsx` consulta `GET /api/aula/documentos/plan-lector` y enlaza a `GET /api/aula/documentos/plan-lector/pdf`, con `?descargar=true` para la descarga. `DocumentosEstudianteController` y `ErpCliente.planLectorPropio` reenvían la credencial del estudiante a las rutas equivalentes bajo `/api/erp/v1/integracion/documentos-propios`. El ERP exige el permiso documental existente y consulta el estado de la cuenta en Identidad.

`PlanLectorPropio` usa la referencia ERP de la sesión y las tablas `mat_matriculas` y `ofe_secciones`. Selecciona una matrícula de 2026, con preferencia por la vigente y luego por la finalizada de confirmación más reciente. La respuesta contiene como máximo un plan. También se vuelve a resolver la asignación al pedir el PDF. No requiere migraciones.

Los originales se cargan mediante S3 privado de SeaweedFS con el tipo `application/pdf`, en el bucket `bbs-plan-lector-privado` y prefijo `2027/`. Se usan las claves `primaria-1.pdf` a `primaria-4.pdf`, `primaria-5-6.pdf` y `secundaria-1.pdf` a `secundaria-4.pdf`. La carga del futuro entorno usa esos mismos nueve originales, con el bucket privado y las credenciales del almacén del destino. Verificar los archivos mediante lectura autenticada y comprobar el rechazo del acceso anónimo antes de habilitar las versiones de API ERP, API Aula y Aula Web.

Validación focalizada en Chrome de escritorio en el piloto `bbs-familiar-2026`. Una cuenta sintética con sexto de Primaria finalizado en 2026 y primero de Secundaria vigente en 2027 recibió una sola tarjeta con el PDF compartido de quinto y sexto de Primaria. La vista abrió el PDF y descargó el original byte a byte. La consulta anónima quedó bloqueada. Se comprobaron las copias privadas de los nueve originales.

### Despliegue de Plan Lector 2027

El propietario aprobó la revisión manual funcional y visual de escritorio y autorizó el despliegue. El 31/12/2026 se cargaron los nueve originales. A las 22:34:43 UTC se comprobó que las huellas SHA-256 coincidían con los archivos de origen, que el prefijo contenía nueve objetos y que la lectura anónima de cada uno se rechazaba.

Se reutilizó la validación local aprobada. Las imágenes se publicaron en GHCR con la revisión `467d2b304a7110b87bfe9934985823ff67644003` y se aplicaron juntas con el manifiesto del desplegador `/opt/sistema-bbs/desplegar.sh` y migraciones desactivadas. El procedimiento confirmó tres contenedores saludables y la disponibilidad de Aula, ERP e Identidad. No hubo workflow de publicación ni migraciones.

| Componente | Digest activo |
|---|---|
| ERP API | `sha256:07c74fb5c63e2946fcdca99ad56513c8459a8dd0f594292135ea9505470f5575` |
| Aula API | `sha256:fc7ee4f4d3e8f03a1f7d25ca2d94469424cbe02d8aac5f79bf534f3e741203a0` |
| Aula Web | `sha256:2adbe8b6a06bcae2e67a0a0a9f356dcfcf3d6a4c7563ab55a84fcf6727b4462c` |

La primera imagen de Aula API, `sha256:bf5b0d3b53753ea3fac78fed58ac66e86b040870444bec15db276f56e91eba15`, contenía `application.yaml` del ERP en su JAR y devolvía HTTP 500 en el inicio OAuth de Aula. Se restauraron las tres imágenes previas para recuperar el acceso. Se cotejaron la configuración y los recursos SQL de los JAR de ERP API y Aula API con sus archivos de origen. Se publicó el JAR verificado del piloto con la etiqueta `467d2b304a7110b87bfe9934985823ff67644003-aula-verificada`. Su huella coincide con la del JAR original del piloto. Se reutilizaron las imágenes de ERP API y Aula Web en el segundo corte.

En el corte definitivo, el inicio OAuth de Aula y ERP devolvió HTTP 302. La ruta web sirvió `/assets/index-BYYiEJVr.js` con la misma huella que la imagen publicada. Los metadatos, la apertura y la descarga devolvieron HTTP 401 sin sesión. Los archivos se conservaron en SeaweedFS privado.

La comprobación focalizada en Chrome de escritorio, con una sesión estudiantil autorizada de producción, mostró Plan Lector debajo de Mis documentos y una única tarjeta de la matrícula de 2026. **Ver PDF** abrió el original de tercero de Secundaria en el visor. **Descargar PDF** completó la descarga y su SHA-256 coincidió con el original.

## Organización actual

- API: `pe.boston.aula.integraciones` contiene el cliente ERP heredado y su consumidor de eventos. Las demás clases de plataforma y funciones académicas permanecen en `pe.boston.aula` y se extraerán gradualmente.
- Web: `src/app/navegacion.ts` contiene los menús por perfil, títulos y el inventario de rutas. Las páginas, `api.ts` y `style.scss` conservan su estructura y comportamiento.
- CI: Java ejecuta `mvn verify`; Aula Web ejecuta `npm ci`, `npm run test` y `npm run build` con Node 24.

## Diseño objetivo y deuda

El objetivo gradual para la API es `plataforma`, `integraciones`, `academico`, `actividades`, `recursos`, `clases`, `comunicacion` y `perfil`; para Web es `app`, `features`, `shared` y `styles`. Son paquetes internos, no servicios o bases nuevos. Solo `integraciones` y `app/navegacion.ts` se extrajeron en Aula 01.

La sincronización heredada consulta `/api/erp/v1/eventos`, ruta ausente en el ERP nuevo revisado. Las cuentas y cursos solicitados por el ERP siguen pendientes de un contrato operativo. También falta la lectura histórica del estudiante con matrícula finalizada y la conciliación de administración heredada. Véase el informe Aula 01 para riesgos, límites y siguientes incrementos. La [documentación histórica de Aula](../historico/mapa-funcional-y-casos-pendientes.md) aporta contexto, pero debe contrastarse con el código vigente.

Desde la revisión productiva `53d39f9`, la sesión docente muestra Inicio, Mis documentos y Mi cuenta. Mis documentos consulta solo publicaciones del titular. Las API académicas quedan fuera del acceso docente en este flujo. Las vistas y contratos documentales del estudiante conservan sus rutas. El despliegue cotejó el JAR de Aula API, mantuvo su configuración en el VPS y verificó OAuth y el rechazo anónimo en documentos laborales y Plan Lector. [Evidencia de producción](../erp/modulos/documentos/ESTADO.md#activación-en-producción).

### Permisos del Aula por perfil

El Administrador configura ERP y Aula Virtual por separado desde Roles y permisos. ERP V31 guarda los módulos y su auditoría por Estudiante, Docente activo o Docente inactivo. Se habilitan inicialmente Inicio, Mis documentos y Mi cuenta. Plan Lector mantiene su ruta para estudiantes y se abre desde Mis documentos. Cursos, materiales y tareas comparten un permiso para las vistas y adjuntos que utilizan en común. Clases, grabaciones, asistencia y bandeja se habilitan por separado en perfiles académicos. El perfil inactivo nunca admite módulos académicos.

Aula API consulta `GET /api/erp/v1/integracion/permisos-aula/{persona}?tipo=…` mediante el cliente técnico existente. `EstadoCuentaFiltro` comprueba el estado de Identidad y la lista efectiva en cada petición. Los servicios mantienen las comprobaciones de titularidad, matrícula y asignación. Aula Web refresca `/api/sesion` cada cinco segundos con la pestaña activa y aplica los permisos al menú y a las rutas. Cerrar o reactivar la condición Docente cambia los permisos en la sesión abierta. Identidad conserva la cuenta y su contraseña.

En la comprobación integrada del piloto, un Administrador habilitó Cursos, materiales y tareas al docente activo. La misma sesión ganó ese acceso, lo perdió al cesar, siguió consultando sus documentos y lo recuperó al reactivar la condición. La API rechazó un curso ajeno y los módulos académicos para el perfil inactivo. El catálogo volvió a los permisos iniciales al terminar la comprobación.

Producción activó Aula API y Aula Web con `7b36f26` el 02/01/2027 a las 02:07 UTC. Aula API conservó su configuración de producción y el historial Flyway hasta V30. El propietario aprobó la validación local y el corte se limitó a salud y migraciones.

En el registro familiar excepcional de 2026, el campo del estudiante admite DNI o código SIAGIE. Aula mantiene la autenticación federada y la titularidad documental mediante la referencia ERP. El DNI del apoderado conserva su validación habitual.

`apps/aula/web/src/pages/RegistroFamiliar.tsx` añade la ayuda por [WhatsApp al 923 880 101](https://wa.me/51923880101) debajo del aviso de matrícula. Después de enviar una solicitud 2026 muestra una advertencia por hijo si Identidad devuelve `registrosAnteriores` en el recibo privado. La sesión del navegador conserva hasta ocho comprobantes 2026 y permite reconocer a hermanos cuya aprobación se hizo en solicitudes separadas. En otra sesión o sin comprobante, la familia puede presentar una nueva solicitud y el ERP verifica el historial de forma privada. El registro 2027 conserva su formulario y su tratamiento de contraseñas. La verificación y el estado del despliegue se registran en la [memoria técnica](../erp/modulos/documentos/MEMORIA_TECNICA_SIAGIE.md#registro-familiar-y-apoderamiento-institucional).
