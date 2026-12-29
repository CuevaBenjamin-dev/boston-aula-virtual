# Modelo de datos · Documentos

[ERP V13](../../../../apps/erp/api/src/main/resources/db/migration/V13__diagnostico_libretas_siagie.sql) añade dos tablas de recepción. No transforma los expedientes existentes.

- `doc_lotes_siagie` guarda operador, fechas, cantidad y estado. Un índice parcial global admite solo una recepción o diagnóstico activo.
- `doc_archivos_siagie` usa lote y posición como clave. Guarda estado, bytes, SHA-256, huella documental, diagnóstico JSON, turno e intentos. El diagnóstico permite distinguir texto extraído, referencias ERP, coincidencias y geometría con una versión de formato. Los códigos del origen siguen siendo texto. Las referencias candidatas no son relaciones institucionales confirmadas.
- El bucket privado `erp-documentos-privados` conserva el original aceptado bajo su hash. El mismo binario usa la misma clave. Una huella documental coincidente con hash distinto señala una posible emisión o corrección para revisión.
- Los estados terminales de un archivo son diagnosticado, requiere revisión, duplicado o error. El lote termina al resolverse todas las posiciones. Que termine no autoriza el alta de registros, el uso de firmas ni la publicación.

La migración no crea tablas del expediente final, tutorías, patrones aprendidos o permisos estudiantiles. La política de retención debe definirse antes de poner el almacén en producción.
## V17 · procesamiento y ediciones SIAGIE

`doc_siagie_grupos` registra ámbitos reutilizables y su cantidad esperada opcional. `doc_lotes_siagie` guarda la modalidad de publicación y el ámbito declarado. `doc_siagie_proceso` guarda el ámbito detectado, el estado operativo y el siguiente intento por PDF. Los lotes de diagnóstico anteriores conservan su flujo.

`doc_siagie_tutores_confirmados` conserva la correspondencia aprobada entre tutoría y tutor histórico. `doc_siagie_patrones_firma` versiona los ajustes verificados por estructura. `doc_siagie_ediciones` guarda una copia privada por versión, con huella, permisos de firma aplicados y datos de auditoría. La vista `doc_siagie_publicacion_vigente` selecciona la edición publicada más reciente por identificador documental. La vista se consulta desde el ERP y queda disponible para la autorización familiar futura.


## V21 — Certificados de talleres

`doc_talleres` conserva el catálogo. `doc_certificado_plantillas` versiona el PDF y el PNG privados. `doc_certificados_taller` registra estudiante, taller y año como clave única, conserva matrícula y revisión de trabajo y referencia la edición publicada. `doc_certificado_ediciones` conserva el PDF privado, huella, plantilla y valores impresos por revisión. Las operaciones registran actor y fechas. La corrección conserva motivo y publicación anterior hasta la nueva publicación. V21 agrega estas tablas.


### V22 de Certificados de talleres

`doc_talleres_ambitos` identifica la autorización del taller por año y nivel. La migración carga seis ámbitos de 2026 y conserva el catálogo histórico. `doc_certificado_plantillas.geometria` conserva la versión 1 para plantillas existentes y exige la versión 2 al emitir con el diseño vectorial. El histórico de ediciones y sus referencias permanece disponible.
