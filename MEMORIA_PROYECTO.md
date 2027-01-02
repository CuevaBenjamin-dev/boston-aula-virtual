# Memoria del proyecto

## Certificados de trabajo y roles del ERP

Activo en producción desde el 01/01/2027 con la revisión `53d39f9`. Certificados de trabajo integra Personas, Identidad y Mis documentos del docente. La emisión conserva el PDF privado y publicar habilita el acceso por titular. Se aplicaron ERP V27–V29 e Identidad V12 tras verificar el respaldo. Se cotejaron los seis recursos privados y la configuración operativa de Aula API. Quedó habilitada el alta administrativa de `rrhhboston` con la clave que proporcione el propietario. [Diseño, despliegue y comprobaciones](docs/erp/modulos/documentos/ESTADO.md#activación-en-producción).

El propietario aprobó manualmente ambas correcciones en el ERP local. La revisión `1b3950c` quedó activa en producción el 01/01/2027 a las 21:17 UTC con ERP V30, tras verificar el respaldo `privado/respaldos/20270101T211459Z`. El cambio concilia fichas con nombre declarado por DNI y permite resolver explícitamente dependencias de una ficha incorrecta. [Estado de Personas](docs/erp/modulos/personas/ESTADO.md#eliminación-de-registros-incorrectos) · [Estado de Documentos](docs/erp/modulos/documentos/ESTADO.md#conciliación-de-identidad-y-descarte) · [Evidencia del despliegue](docs/operacion/PRODUCCION.md#despliegue-de-personas-y-certificados-de-trabajo-v30).

El propietario aprobó manualmente la consulta automática por DNI y la emisión laboral directa. La revisión `3fea87c` quedó activa en ERP API y ERP Web el 01/01/2027 a las 21:54 UTC. El desplegador confirmó ambos servicios saludables y conservó el esquema ERP V30. [Contrato y evidencia del despliegue](docs/erp/modulos/documentos/ESTADO.md#consulta-automática-del-dni-en-certificados-de-trabajo).

En Personas, el bloqueo de eliminación por cuenta vinculada se basa en `cuentas.referencia_erp` de Identidad. Una consulta de solo lectura confirmó en producción una cuenta docente activa creada por un certificado, sin uso registrado ni solicitud de integración visible en la ficha. El retiro administrativo quedó pendiente. [Diagnóstico y procedimiento de detección](docs/erp/modulos/personas/ESTADO.md#incidencia-cuenta-vinculada-que-no-aparece-en-personas).

El retiro coordinado y los permisos de Aula de la revisión `7b36f26` quedaron activos en producción el 02/01/2027 a las 02:07 UTC. Se aplicaron ERP V31 e Identidad V13 tras verificar `privado/respaldos/20270102T020519Z`. Se actualizaron ERP API y Web, Aula API y Web e Identidad. [Retiro coordinado](docs/erp/modulos/personas/ESTADO.md#retiro-coordinado-desde-personas) · [Permisos del Aula](docs/aula/README.md#permisos-del-aula-por-perfil) · [Evidencia del corte](docs/operacion/PRODUCCION.md#despliegue-del-retiro-coordinado-y-permisos-del-aula).

El filtro Nivel de Matrículas usa consultas auxiliares con su propio permiso y ofrece Todos, Primaria y Secundaria. La corrección elimina la dependencia HTTP que provocaba 403 al habilitar Matrículas sin Oferta académica. La revisión `be2ac43` quedó activa en ERP API y ERP Web el 02/01/2027 a las 03:49 UTC, sin migraciones. [Causa, solución y despliegue](docs/erp/modulos/matriculas/ESTADO.md#filtro-nivel-y-permisos-del-listado).

## Plan Lector 2027

El Aula Virtual incorpora una vista privada para estudiantes debajo de Mis documentos. El ERP asigna un único PDF desde la matrícula de 2026. Los grados quinto y sexto de Primaria comparten un archivo y quinto de Secundaria queda sin asignación. El propietario aprobó la revisión manual funcional y visual en el piloto. La revisión `467d2b3` quedó activa en producción el 31/12/2026 tras sustituir una imagen de Aula API que contenía la configuración OAuth del ERP. Se verificó el inicio de sesión institucional y los nueve originales permanecen en SeaweedFS privado. [Validaciones, digests e incidencia](docs/aula/README.md#despliegue-de-plan-lector-2027).

## Registro familiar 2026 y apoderamientos

La aprobación administrativa y la regularización de una solicitud aprobada usan el DNI y el nombre completo declarado para crear o reutilizar una única ficha del adulto y vincularla a los estudiantes aprobados. El vínculo conserva la referencia a la solicitud y al operador. El parentesco queda sin declarar y el contacto puede faltar. Los vínculos vigentes se reutilizan y los cerrados conservan su estado. Véase el [flujo vigente y su validación](docs/erp/modulos/documentos/MEMORIA_TECNICA_SIAGIE.md#apoderamiento-por-declaración-aprobada).

Activo en producción desde el 31/12/2026 con la revisión `35d5df2`. El desplegador verificó el respaldo previo y aplicó V25 y V26 en ERP. La regularización completó 143 solicitudes aprobadas de 2026, creó 92 fichas y registró 109 vínculos vigentes, sin errores de operación. El cotejo autenticado confirmó una ficha de Personas compartida por dos expedientes de Matrículas. [Evidencia del corte](docs/erp/modulos/documentos/MEMORIA_TECNICA_SIAGIE.md#producción-y-regularización-del-31122026).
