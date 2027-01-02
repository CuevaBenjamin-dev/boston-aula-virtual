# Boston Identidad — límite de esta reestructuración

`services/identidad` mantiene la emisión OIDC/JWT y sus seis migraciones Flyway en `identidad_boston`. Este cambio sólo reorganizó su ruta y actualizó Java 25 / Spring Boot 4.1.2; no modificó su lógica de cuentas. La [documentación histórica de Identidad](../historico/identidad-institucional.md) se conserva como referencia.

Para SIAGIE 2026, la reserva interna de una cuenta estudiantil admite `codigoSiagie=true` y un usuario numérico textual de hasta 24 caracteres. V11 permite usar ese identificador en la solicitud familiar, con contraste institucional del ERP, resguardo y controles de activación existentes.

## Retiro coordinado con Personas

Identidad V13 archiva las cuentas académicas al confirmar el retiro desde ERP. `GET /api/identidad/integracion/v1/cuentas/{persona}/retiro-erp` valida la ausencia de cuentas con privilegios institucionales. El PUT sobre la misma ruta revoca accesos, libera la referencia y deja la constancia en `ident_retiros_erp` y en la auditoría. Una repetición para el mismo UUID no crea otro retiro. La protección de base evita que las proyecciones tardías vuelvan a aprovisionar ese UUID.

Una proyección docente ordinaria reutiliza una cuenta existente conservando su usuario, contraseña y sesión. El cese se expresa en el permiso efectivo del Aula, sin suspender la cuenta. La migración recupera el acceso de las cuentas docentes previamente suspendidas solo por una proyección, cuando no existe bloqueo administrativo ni resguardo.

En el piloto, una proyección de cese y otra de reactivación sobre una cuenta docente preexistente conservaron su identificador, contraseña y versión de sesión. El escenario integrado confirmó también que se retira una cuenta con un inicio de sesión registrado y se conserva su auditoría.

Producción quedó en Identidad V13 con `7b36f26` el 02/01/2027 a las 02:07 UTC. El procedimiento verificó el respaldo preventivo y la salud del servicio.

## Registro familiar 2026 y acceso estudiantil

Antes, `RegistroFamiliar.activar` aplicaba la contraseña de la solicitud a la cuenta en resguardo con cambio obligatorio. Para una cuenta que ya había dejado de requerir cambio obligatorio, conservaba su contraseña y el resultado era `PERSONALIZADA`. Al resolver la solicitud, se descartaba el hash de la contraseña elegida por la familia. Los indicadores actuales de una cuenta permiten comprobar su habilitación. La contraseña que se descartó tras una resolución anterior ya no se puede cotejar ni reaplicar. Una nueva solicitud explícitamente aprobada permite actualizarla.

`services/identidad/src/main/java/pe/boston/identidad/RegistroFamiliar.java` aplica el hash de la solicitud 2026 en la primera activación y retira el resguardo y el cambio obligatorio. Para una cuenta ya activada o con historial aprobado exige que `actualizaciones` incluya el identificador del estudiante. `GET /api/identidad/integracion/v1/familiar/{id}` devuelve `previamente_activada` y el `PUT` de esa ruta recibe la lista confirmada por el ERP. La decisión es transaccional. Ante una confirmación faltante responde con 409 y conserva pendientes todos los hijos de la solicitud. La sustitución incrementa la versión de sesión, invalida autorizaciones y recuperaciones mediante `TemporalesEstudiantiles.revocar` y audita la operación junto con su solicitud y operador. Un rechazo deja intactas las contraseñas vigentes. El flujo de solicitudes originadas en 2027 mantiene su política anterior.

`POST /api/identidad/familiar/solicitudes` admite `comprobantesAnteriores` y devuelve `registrosAnteriores` para los estudiantes ya aprobados que constan en alguno de los comprobantes y pertenecen a la misma declaración del apoderado. Las respuestas se sirven con `no-store`. El seguimiento público por comprobante no vuelve a devolver ese historial. El ERP requiere autenticación institucional para ver todos los antecedentes.

`services/identidad/src/main/java/pe/boston/identidad/Seguridad.java` conserva el conteo y la auditoría de fallos. El inicio de sesión ignora el vencimiento del antiguo bloqueo temporal y mantiene las restricciones de inactividad y bloqueo administrativo. Un límite de concurrencia en `POST /login` controla el trabajo simultáneo de verificación en cada instancia. No hay migraciones nuevas ni corrección retroactiva.
