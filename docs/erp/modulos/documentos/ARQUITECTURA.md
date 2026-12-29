# Arquitectura · Documentos

ERP es propietario de los lotes. Documentos usa PDFBox 3.0.8, PostgreSQL y un bucket privado de SeaweedFS. El adaptador de conciliación ejecuta consultas acotadas dentro de una transacción de solo lectura sobre las tablas institucionales del mismo ERP. Es una proyección de diagnóstico con dependencia de esquema explícita. No hay llamadas a otros servicios ni dependencias Java a implementaciones de otros módulos.

## Contrato del incremento

Ruta base `/api/erp/v1/documentos/siagie/lotes`. Todas las operaciones requieren sesión ERP de Dirección o Coordinación. El operador solo puede consultar o modificar sus propios lotes. Las mutaciones conservan CSRF y las respuestas de diagnóstico incluyen `Cache-Control: no-store`.

| Operación | Resultado |
|---|---|
| `POST /` con `{cantidad}` | Reserva de 1 a 50 posiciones, 409 si ya hay un lote activo. |
| `PUT /{id}/archivos/{posicion}` | Carga de un archivo por solicitud en `application/octet-stream`. Reenviar los mismos bytes a una posición recibida es idempotente. |
| `POST /{id}/diagnosticar` | Inicia el diagnóstico cuando todas las posiciones se recibieron o rechazaron. |
| `GET /{id}` | Resumen con total y terminados, estado individual y diagnóstico privado. |
| `GET /` y `GET /activo` | Hasta 20 lotes recientes o recuperación del lote activo propio. |

El procesador programado delega en un hilo independiente del planificador habitual. La base toma un turno por vez y usa un identificador de ejecución para descartar confirmaciones antiguas. Recupera turnos interrumpidos tras diez minutos. Los fallos transitorios de almacenamiento tienen hasta tres intentos. Después de una hora de inactividad una recepción vence y libera el cupo. Los límites operativos iniciales son 10 MB y 40 páginas por PDF, y 1500 pt por dimensión en páginas que se renderizan. La recepción evita un único cuerpo HTTP con 50 archivos.

Las coordenadas del rótulo se relacionan con la línea visible del mismo bloque mediante una banda de búsqueda local. El procesador rasteriza solo páginas candidatas, calcula el espacio libre y señala líneas ausentes o ambiguas, zonas estrechas y firmas digitales existentes. Una zona candidata requiere validación con la imagen autorizada en un incremento posterior. Los formatos sin texto o con geometría no reconocida quedan sin autorización de procesamiento posterior.

ERP Web mantiene las referencias del lote en memoria, consulta el lote activo al abrir y sondea mientras está en proceso. Si una recarga interrumpe la recepción, el operador vuelve a seleccionar las posiciones pendientes en el orden mostrado. El navegador no conserva originales ni datos personales en almacenamiento persistente.

La validación previa inspecciona las dimensiones de todas las páginas y limita el contenido decodificado de páginas y formularios a 12 MB. Limita imágenes XObject a 12 millones de píxeles por imagen y 24 millones por documento, grafos de formularios a 12 niveles, entradas XObject a 1 000 y glifos procesados a 160 000. El procesador sigue en una sola hebra y toma hasta diez trabajos por ciclo. S3 usa las credenciales inyectadas en el ERP.

## Límites para operación y producción

El original y el diagnóstico incluyen datos personales. No se guardan nombres de archivo ni se ofrecen enlaces públicos o endpoints de descarga. Los objetos se direccionan por SHA-256 y se comprueba la integridad al leerlos. La política de retención y purga de cargas vencidas o huérfanas queda pendiente. Los presupuestos internos reducen la carga normal. Ante una futura exposición a entradas no controladas queda pendiente aislar el procesador y limitar CPU, tiempo y memoria externamente.

La imagen local de Documentos aplica V13 sobre V9 para mantener el despliegue acotado. Si se decide incorporar después las migraciones de Asistencia V10–V12, validar ese orden fuera de los datos locales antes de habilitar una aplicación fuera de orden. No reparar ni cambiar el historial aplicado de V13.
## Procesamiento de libretas y publicación

El trabajador de SIAGIE continúa después del diagnóstico en los lotes con modalidad de publicación. PostgreSQL reserva una posición por turno y serializa las ediciones por huella documental. Las operaciones de identidad preservan el outbox existente. Ante una copia incompleta se revierte la edición y se retira el objeto de esa operación cuando SeaweedFS responde.

PDFBox agrega las imágenes como un flujo adicional. La transformación usa rotación y caja de recorte. Se valida que las marcas queden separadas, en área libre y visibles tras guardar. El render de la copia debe coincidir con el original fuera de los rectángulos de firma. Una revisión válida puede guardar ajustes relativos para estructuras compatibles.

Las rutas `/api/erp/v1/documentos/siagie/lotes/{lote}/libretas` consultan avance, grupos y ediciones, reanudan pendientes y gestionan confirmaciones. Las vistas de página y copias pasan por la autorización del ERP y responden sin caché. Los originales, imágenes de firma y versiones editadas se conservan en SeaweedFS privado.


## Certificados de talleres

El ERP usa `/api/erp/v1/documentos/certificados-talleres` para catálogo, búsqueda, revisión de Excel, borradores, emisión, historial y publicación. POI aplica límites de archivo, descompresión y filas. PDFBox superpone campos y firma sobre el modelo institucional verificado por huella. SeaweedFS usa un bucket privado dedicado.

Aula accede a la API ERP de documentos propios con el token estudiantil. ERP comprueba cuenta habilitada, identidad institucional y edición publicada del titular. Verifica tamaño y huella del PDF y entrega `Cache-Control: no-store`. Se conservan las rutas de libretas.
