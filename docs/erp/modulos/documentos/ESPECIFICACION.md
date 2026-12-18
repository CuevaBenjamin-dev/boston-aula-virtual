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
