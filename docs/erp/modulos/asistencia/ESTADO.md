# Asistencia — estado de verificaciones

| Verificación | Estado | Evidencia | Pendiente / dependencia |
|---|---|---|---|
| Requisitos | En progreso | [Decisiones aprobadas del paquete](ESPECIFICACION.md). | Trazabilidad exacta con exportación MODULA revisión 532 no disponible. |
| Análisis funcional | En progreso | [Casos aplicados](ESPECIFICACION.md) con precedencia AST-C01–C10. | Recorrido manual de Dirección, Coordinación, Docente y Estudiante. |
| Arquitectura | En progreso | [Contratos y límites](ARQUITECTURA.md), [datos](MODELO_DATOS.md); migraciones ERP V18–V20 y Aula V30 verificadas en PostgreSQL aislado. | La copia real aislada del ERP migró de V17 a V20. Aplicación productiva y recorrido autenticado pendientes. |
| Implementación | En progreso | [ERP API](../../../../apps/erp/api/src/main/java/pe/boston/erp/asistencia/AsistenciaService.java), [Calendario ERP Web](../../../../apps/erp/web/src/modules/asistencia/CalendarioAsistencia.tsx), [Aula Web](../../../../apps/aula/web/src/pages/AsistenciaAula.tsx), avisos y filtros operativos. La [propuesta F02](PROPUESTA_INTERACTIVA_F02.html) fue aprobada el 30/11 e integrada. | Aplicación local a bases persistentes y recorrido autenticado pendientes. |
| Verificación y pruebas | En progreso | [Matriz y resultados](PRUEBAS.md); 18 pruebas de flujo AST, una de publicación y calendario concurrentes, migración, S3 binario aislado, arquitectura, cinco pruebas focalizadas ERP Web y builds Web. | QA visual, descarga HTTP ERP/Aula y navegador por roles pendientes; dos fallos previos de Vitest Personas. |

No se declara ninguna etapa Completada sin evidencia de su criterio íntegro.
