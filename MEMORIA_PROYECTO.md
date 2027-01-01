# Memoria del proyecto

## Certificados de trabajo y roles del ERP

El piloto local integra el certificado laboral con Personas, Identidad y Mis documentos del docente. La emisión conserva el PDF privado y publicar habilita el acceso por titular. ERP V27 agrega la matriz de módulos, V28 el registro laboral y V29 permite la ficha docente de origen laboral sin teléfono. Identidad V12 agrega Recursos Humanos y distingue las altas docentes laborales de la proyección académica. Pasó la comprobación integral de escritorio con datos sintéticos. La contraseña inicial de `rrhhboston` se ingresa en la pantalla administrativa. [Diseño, operación y validación](docs/erp/modulos/documentos/ESTADO.md#certificados-de-trabajo-y-permisos).

## Plan Lector 2027

El Aula Virtual incorpora una vista privada para estudiantes debajo de Mis documentos. El ERP asigna un único PDF desde la matrícula de 2026. Los grados quinto y sexto de Primaria comparten un archivo y quinto de Secundaria queda sin asignación. El propietario aprobó la revisión manual funcional y visual en el piloto. La revisión `467d2b3` quedó activa en producción el 31/12/2026 tras sustituir una imagen de Aula API que contenía la configuración OAuth del ERP. Se verificó el inicio de sesión institucional y los nueve originales permanecen en SeaweedFS privado. [Validaciones, digests e incidencia](docs/aula/README.md#despliegue-de-plan-lector-2027).

## Registro familiar 2026 y apoderamientos

La aprobación administrativa y la regularización de una solicitud aprobada usan el DNI y el nombre completo declarado para crear o reutilizar una única ficha del adulto y vincularla a los estudiantes aprobados. El vínculo conserva la referencia a la solicitud y al operador. El parentesco queda sin declarar y el contacto puede faltar. Los vínculos vigentes se reutilizan y los cerrados conservan su estado. Véase el [flujo vigente y su validación](docs/erp/modulos/documentos/MEMORIA_TECNICA_SIAGIE.md#apoderamiento-por-declaración-aprobada).

Activo en producción desde el 31/12/2026 con la revisión `35d5df2`. El desplegador verificó el respaldo previo y aplicó V25 y V26 en ERP. La regularización completó 143 solicitudes aprobadas de 2026, creó 92 fichas y registró 109 vínculos vigentes, sin errores de operación. El cotejo autenticado confirmó una ficha de Personas compartida por dos expedientes de Matrículas. [Evidencia del corte](docs/erp/modulos/documentos/MEMORIA_TECNICA_SIAGIE.md#producción-y-regularización-del-31122026).
