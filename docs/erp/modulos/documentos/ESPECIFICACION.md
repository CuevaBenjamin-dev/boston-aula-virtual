# Especificación — Documentos

## 1. Requisitos funcionales

El propietario autorizó el incremento 1 según la memoria de coordinación v1.10 y el encargo del 18/12/2026. Dirección y Coordinación pueden cargar hasta 50 PDF por lote, iniciar el diagnóstico y consultar los resultados del lote propio. Mientras se recibe o procesa un lote, se rechaza el inicio de otro. El módulo identifica datos SIAGIE disponibles, faltantes, conflictos, duplicados y zonas de firma candidatas, con estados independientes por archivo.

## 2. Requisitos no funcionales

Se aplican las [políticas transversales](../../POLITICAS_TRANSVERSALES.md). Originales privados, SHA-256, progreso persistente, reanudación de trabajos y acceso autenticado sin cachear diagnósticos. La recepción preserva los ceros iniciales y no incluye IA externa ni OCR.

## 3. Reglas institucionales

El diagnóstico no confirma identidades, modifica expedientes, incorpora matrículas, activa cuentas ni concede acceso a Aula. El tutor encontrado por nombre queda como candidato para revisión. Las zonas de firma son propuestas geométricas que todavía no autorizan el estampado de imágenes.

## 4. Actores y casos de uso

Dirección o Coordinación recibe un lote, valida la recepción, inicia el diagnóstico y revisa el resumen y cada archivo. Las consultas a Personas, Matrículas y Oferta son de solo lectura.

## 5. Criterios de aceptación

Comprobar límite de lote, bloqueo concurrente, recuperación, exactitud de campos y páginas, fallos independientes, permisos y ausencia de efectos académicos. El propietario aprobó la maqueta y ERP Web muestra progreso, resultados individuales y resumen, recuperando el lote activo al entrar.

## 6. Diseño técnico

El estado de componentes y contratos se encuentra en [ARQUITECTURA.md](ARQUITECTURA.md); el diseño de datos pendiente, en [MODELO_DATOS.md](MODELO_DATOS.md).

## 7. Integraciones funcionales

El contrato ERP del diagnóstico está en [Arquitectura](ARQUITECTURA.md). MODULA rev. 532 conserva RF-DOC-001, RF-DOC-002 y CU-DOC-01 para adjuntos y consulta institucional. El [paquete CLARO](MODULA_CLARO_SIAGIE_INCREMENTO_1.json) propone un requisito y caso nuevos con códigos provisionales. Falta cotejar la revisión vigente en la instancia, validar la vista previa y confirmar la importación. La especificación formal aún no se modificó.

## 8. Decisiones pendientes

Definir tipos documentales, titularidad, finalidad, acceso, versiones, vigencia y retención institucional. Aprobar quién carga, consulta, sustituye o invalida documentos y qué sustento exige cada caso.

## 9. Incorporación histórica 2026

Tras la aceptación del diagnóstico, Dirección o Coordinación puede confirmar una libreta 2026 o los diagnósticos elegibles del lote propio. La incorporación excepcional empieza habilitada y Dirección puede suspender nuevas confirmaciones. Una reincidencia sobre el mismo documento conserva la incorporación y los vínculos existentes.

El DNI vigente y el nombre deben corresponder al titular. Se reutilizan la persona y la matrícula 2026 compatibles. Las altas conservan los datos de la libreta y marcan el nacimiento ausente para regularizarlo cuando corresponda. El tutor sin ficha se registra provisionalmente. Si hay una sola coincidencia por nombre en otra sección, el operador debe verificarla y confirmarla por separado. Homónimos, discrepancias de identidad y matrículas incompatibles quedan para revisión. Los faltantes que impiden identificar al estudiante o su sección también quedan para revisión.

La elegibilidad para documentos propios se conserva independientemente de la vigencia de la matrícula. Las cuentas existentes conservan sus credenciales y bloqueos. La habilitación privada de cuentas nuevas requiere un procedimiento de verificación de titularidad pendiente. La firma, la publicación y la consulta de documentos privados desde Aula quedan para incrementos posteriores. MODULA está postergado por orden del propietario.
## Incremento 3B · libretas SIAGIE

La carga por ámbito requiere año, nivel, grado y sección. En carga libre, esos campos se obtienen del original. Una diferencia con el ámbito indicado queda para revisión. La cantidad esperada en la carga organizada es informativa.

Las dos modalidades procesan cada PDF por separado. Deben estar confirmadas la incorporación, ambas cuentas y las autorizaciones de firma aplicables a la fecha documental para publicar. Dirección y Coordinación pueden confirmar una tutoría, autorizar la firma del tutor para libretas SIAGIE, reanudar el procesamiento y publicar en los lotes a los que tienen acceso. La confirmación por ámbito se reutiliza cuando coincide el tutor. Dirección conserva la autorización de la firma y sello institucionales y la revocación de autorizaciones. Cada intento conserva el diagnóstico y el original. Las libretas con firmas faltantes pueden reanudarse cuando se completen.

Una sustitución con contenido distinto se identifica como corrección. El operador confirma su publicación. La edición publicada anterior permanece vigente hasta ese momento. La administración de cuentas y el acceso familiar quedan pendientes del incremento 4.


## Certificados de talleres

En Documentos, Dirección y Coordinación pueden elegir año y taller, buscar una matrícula por nombre o DNI, agregar borradores y retirarlos antes de emitir. El Excel usa cinco encabezados: Nombre completo, Talleres, Nivel, Grado y Sección. Cada taller separado por coma se procesa individualmente. Los casos ambiguos, los talleres que faltan en el catálogo y las filas inválidas requieren corrección explícita.

Cada estudiante recibe un certificado por taller y año. El ERP permite previsualizar el PDF emitido y requiere confirmación para publicarlo. Una corrección exige motivo y mantiene la publicación anterior hasta publicar la nueva. Mis documentos entrega la edición vigente al titular, con independencia de su matrícula actual.

El modelo tiene fechas impresas de 2026. Para emitir otros periodos se necesita un modelo institucional del periodo. Dirección registra el PDF original y el PNG autorizado de certificados.


### Catálogo oficial y formato vectorial de 2026

Para nuevas emisiones, se admiten Ajedrez, Robótica y Francés en Primaria y Secundaria, con ámbito explícito por nivel y año. La selección y el Excel validan el ámbito de la matrícula. Las denominaciones anteriores conservan su historial. El PDF vectorial usa ordinal numérico, nivel con mayúscula inicial y la sección de la matrícula. Conserva las fechas impresas del modelo y la firma privada autorizada por Dirección.
