# Estado — Matrículas

| Verificación | Estado | Evidencia | Pendiente / dependencia |
|---|---|---|---|
| Requisitos | Pendiente | [Alcance provisional](ESPECIFICACION.md). | Definir modalidades, estados, condiciones de confirmación, reversión y responsabilidades antes de diseñar el flujo. |
| Análisis funcional | Pendiente | [Casos aún sin definir](ESPECIFICACION.md#4-actores-y-casos-de-uso). | Definir quién registra, confirma y revierte cada estado; requisitos de pago y documentos no están aprobados en esta base. |
| Arquitectura | Pendiente | [Diseño pendiente](ARQUITECTURA.md), [datos pendientes](MODELO_DATOS.md). | Contratos, seguridad, transacciones y aprobación técnica. |
| Implementación | En progreso | [API](../../../../apps/erp/api/src/main/java/pe/boston/erp/matriculas/api/MatriculasController.java), [Web](../../../../apps/erp/web/src/modules/matriculas/MatriculasModulo.tsx), [Flyway V3](../../../../apps/erp/api/src/main/resources/db/migration/V3__mvp_oferta_matriculas.sql) y [V7](../../../../apps/erp/api/src/main/resources/db/migration/V7__borradores_descartados.sql). Listado paginado, filtros y descarte exclusivo de borradores con constancia mínima. | Reconciliar reglas completas y decisiones institucionales pendientes. |
| Verificación y pruebas | En progreso | [Pruebas HTTP de Matrículas](../../../../apps/erp/api/src/test/java/pe/boston/erp/matriculas/MatriculasHttpTest.java), [cierre anual](../../../../apps/erp/api/src/test/java/pe/boston/erp/matriculas/FinalizacionAnioTest.java) y [prueba Web](../../../../apps/erp/web/src/modules/matriculas/MatriculasModulo.test.tsx). | Ampliar variantes y reconciliar requisitos/casos formales posteriores a MODULA 532. |

Estados admitidos: Pendiente, En progreso, Bloqueada y Completada. Solo usar `Completada` con evidencia conforme al [estándar](../../ingenieria/ESTANDAR_VERIFICACION.md).

## Filtro Nivel y permisos del listado

El listado solicitaba años y secciones mediante `/api/erp/v1/oferta/anios` y `/api/erp/v1/oferta/secciones`. Si un rol tenía Matrículas habilitado y Oferta académica deshabilitada, la política dinámica devolvía HTTP 403 para las consultas auxiliares. Como los niveles dependían de esas secciones, solo quedaba «Todos». El problema afectaba a cualquier rol con esa combinación de permisos.

`MatriculasConsultaController` expone consultas de solo lectura en `GET /api/erp/v1/matriculas/anios` y `GET /api/erp/v1/matriculas/secciones?anio=…`. Ambas reutilizan el contrato público `OfertaConsulta` bajo el permiso de Matrículas. Los endpoints de Oferta conservan su permiso. El listado ofrece Todos, Primaria y Secundaria aun cuando falte oferta para el año consultado y aplica el parámetro `nivel` del listado existente. El diseño, los filtros dependientes y la gestión del expediente conservan sus reglas. No se requiere migración.

La comprobación focalizada en Chrome de escritorio confirmó las tres opciones y los resultados para RRHH y Dirección con Matrículas habilitado y Oferta denegada. Ambos roles siguieron recibiendo HTTP 403 en las rutas de Oferta. Las nuevas consultas también devolvieron HTTP 403 para una cuenta sin permiso de Matrículas. Los permisos del piloto se restauraron al terminar. ERP API y ERP Web compilaron.

El ajuste aprobado se desplegó el 02/01/2027 a las 03:49 UTC con la revisión `be2ac43dcc85416b27ba8a4276afd870497ad483`. Se actualizaron ERP API y ERP Web mediante el procedimiento habitual, sin ejecutar migraciones. Ambos contenedores quedaron saludables y la comprobación técnica confirmó la disponibilidad de ERP, Aula e Identidad y la protección de las rutas privadas. La validación funcional corresponde al piloto aprobado.
