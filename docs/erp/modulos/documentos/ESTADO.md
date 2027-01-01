# Estado · Documentos

## Certificados de trabajo y permisos

| Verificación | Estado | Evidencia |
|---|---|---|
| Requisitos y análisis | Completada | Emisión y publicación separadas, identificación mediante DNI, acceso del titular y permisos por módulo. |
| Arquitectura | Completada | ERP V27–V29, Identidad V12. Los tres servicios conservan sus bases independientes. |
| Implementación | Completada | Certificados de trabajo en Documentos, Roles y permisos en Administración y Mis documentos del docente. |
| Verificación local | Completada | Flujo integral en Chrome de escritorio con datos sintéticos. |
| Activación en producción | Completada | Revisión `53d39f9`, cinco imágenes activas, migraciones verificadas y seis recursos privados. |

`CertificadosTrabajo.emitir` concilia el DNI y el nombre antes de crear o reutilizar la ficha. Incorpora la condición docente y guarda una sola versión del PDF, con huella y autor de emisión. V29 adapta el validador de Personas para admitir la ausencia de teléfono en la condición docente de origen laboral. `publicar` verifica la integridad y habilita el acceso a esa misma copia. La cuenta se verifica en Identidad después de confirmar la ficha y el certificado. Si Identidad no responde, se puede repetir la comprobación sin emitir otro PDF.

ERP expone `/api/erp/v1/documentos/certificados-trabajo` para emisión, filtros combinados, PDF y publicación. `DocumentosPropiosController` entrega únicamente documentos publicados al titular docente y valida su cuenta en Identidad. Aula sirve la bandeja y el PDF en `/api/aula/documentos/laborales`, con sesión y sin caché.

El modelo saneado está en `apps/erp/api/src/main/resources/documentos/trabajo/base.pdf`. Conserva las capas gráficas, dimensiones y texto fijo. `CertificadoTrabajoPdf` compone los campos variables con las fuentes originales. Las dos imágenes de Dirección y las fuentes permanecen en el bucket privado `bbs-documentos-trabajo-privado`, con claves `recursos/YAELI.png`, `recursos/ELIAS.png`, `recursos/timesbd.ttf`, `recursos/arial.ttf`, `recursos/arialbd.ttf` y `recursos/ariali.ttf`. Las copias emitidas se alojan bajo `emitidos/`. Antes de un futuro despliegue, cargar y verificar los seis recursos autorizados.

`PermisosModulos` aplica la matriz persistida a las API. El ERP Web consulta los permisos de las sesiones visibles cada cinco segundos. La administración de cuentas y de roles está reservada a Administrador y sus rutas son independientes de la matriz. Los permisos operativos existentes de Dirección y Coordinación se precargan. Recursos Humanos comienza con los nueve módulos solicitados. La contraseña de `rrhhboston` se introduce en Administración de cuentas, en el formulario de alta de Recursos Humanos.

Identidad conserva las cuentas existentes y entrega credenciales únicamente cuando crea una cuenta docente. La contraseña inicial se deriva de datos identificativos, se almacena con el codificador existente y admite cambio voluntario. El propietario aprobó su uso sin cambio obligatorio. La espera por cinco intentos fallidos se aplica a docentes durante cinco minutos.

El piloto aplicó ERP V27–V29 e Identidad V12. Compilaron ERP API, ERP Web, Identidad, Aula API y Aula Web. La comprobación integral verificó emisión y alta docente, dos firmantes y periodos de uno y dos años, filtros combinados, reutilización del nombre oficial pese a una diferencia ortográfica, una sola ficha y una sola cuenta con la misma huella de contraseña tras la segunda emisión, publicación y descarga byte a byte, rechazo anónimo y a otro docente, y revocación y restitución del módulo Documentos en una sesión de Recursos Humanos ya abierta. La creación de `rrhhboston` queda pendiente del valor privado del propietario.

### Activación en producción

El propietario aprobó las interfaces, el funcionamiento y la política de contraseña docente. El 01/01/2027 se publicó en GHCR la revisión `53d39f9c5c2526cc0b1ca2c75eaa6704bec8ca87` a partir del piloto validado. Se cotejaron los JAR de los tres servicios con el repositorio, incluidos sus archivos de configuración y migraciones. Aula API contiene `api-aula-boston` y el cliente `aula-bff`. El desplegador comprobó el mismo conjunto de variables operativas de Aula API antes y después del corte.

Se comparó el historial efectivo de las tres bases. El desplegador verificó el respaldo `/opt/sistema-bbs/privado/respaldos/20270101T015712Z` y Flyway aplicó ERP V27, V28 y V29 e Identidad V12. Aula conservó V30. Se verificaron por SHA-256 los seis recursos de SeaweedFS y se rechazó la lectura anónima de cada uno. La limpieza automática buscó los temporales en el directorio de despliegue. Se retiraron de la carpeta privada de transferencia tras confirmar el corte.

| Componente | Digest activo |
|---|---|
| Identidad | `sha256:f9fa442615d0bf13b5505f669f6207eec104cd1765744a401e7035a08614c1c3` |
| ERP API | `sha256:438c08d2a4ada6abdd90d9f11baca7458bee7cbc5f06e55c52b82b8d77d63708` |
| ERP Web | `sha256:9409cdf202357397aa7958893bf25a0c88ab9887d9dbbdac603b1a4cf82b1cfe` |
| Aula API | `sha256:b6f8054318f57114efc0e2addec27fb5be926ce0f3cf43d9bb9ceafdffaeb4f3` |
| Aula Web | `sha256:a92b8503dacffbaf494b3c3c95d501a44ef4b59c2029783f86d24f0735dc7c8c` |

ERP y Aula sirvieron los mismos recursos web que sus imágenes publicadas. Se comprobaron los dos inicios OAuth con los clientes y las URL de retorno correctos, el formulario de Identidad y la disponibilidad del registro familiar. Los endpoints de certificados laborales, Plan Lector, roles y cuentas rechazaron el acceso sin sesión.

En Chrome de escritorio, Coordinación abrió el formulario y la bandeja de Certificados de trabajo, consultó el conteo de solicitudes familiares y recibió HTTP 403 al consultar Roles y permisos. Recursos Humanos tiene nueve módulos. `rrhhboston` se creará por el formulario administrativo cuando se disponga de su clave. La comprobación autenticada de Administración y de Mis documentos con una cuenta docente de producción quedó pendiente de disponer de esas sesiones. La emisión, publicación, gestión de cuentas y cambio de permisos se validaron en el piloto. No se generaron certificados ni cuentas de prueba en producción.

### Conciliación de identidad y descarte

`CertificadosTrabajo.persona` prioriza el DNI vigente. Las fichas de origen familiar pueden contener todos los nombres y apellidos en un solo campo. Al coincidir el nombre declarado, la emisión utiliza los nombres oficiales en dos líneas del PDF y conserva la ficha original. Si el DNI vigente coincide pero el nombre difiere, `POST /api/erp/v1/documentos/certificados-trabajo` devuelve HTTP 409 con la ficha candidata. `CertificadosTrabajo.tsx` permite confirmar su identidad y el servidor revalida el UUID, el DNI y los datos presentados. Un DNI diferente o histórico se revisa en Personas. Cuando no existe candidato se crea una ficha. La condición Docente se añade si hace falta y se reutiliza el alta laboral existente en Identidad.

ERP V30 permite archivar un certificado sin publicar mediante `POST /api/erp/v1/documentos/certificados-trabajo/{id}/descartar`, con confirmación `DESCARTAR`. Se registra el operador y la fecha, se libera la referencia a la ficha y se conservan el PDF y la evidencia de emisión en el almacenamiento privado. Los certificados publicados conservan su vínculo y siguen bloqueando la eliminación.

La comprobación focalizada en Chrome de escritorio utilizó una ficha sintética con nombre declarado y sin condición vigente. Verificó su reutilización, la condición Docente, el PDF, la confirmación de una discrepancia y la conservación de la contraseña. El propietario aprobó ambos recorridos en el ERP local. El 01/01/2027 se desplegaron ERP API, ERP Web e Identidad con `1b3950c` y ERP V30. Se cotejó el archivo web servido con GHCR y las API laborales rechazaron el acceso anónimo. [Evidencia del corte](../../../operacion/PRODUCCION.md#despliegue-de-personas-y-certificados-de-trabajo-v30).

### Consulta automática del DNI en Certificados de trabajo

| Verificación | Estado | Evidencia |
|---|---|---|
| Requisitos | Completada | DNI primero, consulta a los ocho dígitos y emisión directa. Los nombres son editables después de una consulta válida sin ficha. |
| Análisis funcional | Completada | Un DNI vigente identifica la ficha. Una ausencia válida permite alta y un error de comunicación, DNI histórico o conflicto detiene el flujo. |
| Arquitectura | Completada | `CertificadosTrabajoController` expone `GET /api/erp/v1/documentos/certificados-trabajo/identidad?dni=…` con permisos de Documentos y `no-store`. Devuelve `personaId`, `nombres` y `apellidos` o una ausencia explícita. `CertificadosTrabajo` usa la misma búsqueda al emitir y bloquea la ficha y el documento al revalidarlos. No requiere migración. |
| Implementación | Completada | `CertificadosTrabajo.tsx` limpia los campos al cambiar el DNI y cancela la consulta anterior. `POST /certificados-trabajo` vuelve a comprobar el DNI y la ficha que mostró el formulario. El servicio usa la información de Personas e incorpora a un docente nuevo únicamente durante la emisión. |
| Verificación y pruebas | Completada en el piloto | Chrome de escritorio confirmó autocompletado y emisión con la misma ficha, alta directa por DNI nuevo, limpieza y edición según el estado del DNI y bloqueo ante HTTP 503. El propietario confirmó el resultado en su revisión manual. En producción se ejecutaron únicamente las comprobaciones técnicas del desplegador. |

Cuando la ficha guarda un nombre declarado en un solo campo, se utiliza una separación previa de un certificado del mismo titular si coincide con todo el nombre. En los demás casos, se aplica para la presentación la convención de dos apellidos y se conservan sus partículas. Si los antecedentes presentan separaciones incompatibles o falta el nombre completo, corresponde revisar la ficha. La separación no modifica Personas.

Se renovaron los accesos del piloto local `bbs-familiar-2026`, con un usuario activo por rol de Administrador, Dirección, Coordinación y Recursos Humanos. Se invalidaron los accesos anteriores preservando sus fichas, cuentas relacionadas y auditoría. El TXT se entregó fuera del repositorio con permisos privados de Windows.

El 01/01/2027 a las 21:54 UTC, `/opt/sistema-bbs/desplegar.sh no` validó la revisión `3fea87cd904a9d62c23db6d0522656ebeb3d3f4c`. Se publicaron en GHCR únicamente las imágenes de ERP API (`sha256:a9e8e683486a779d907a595c4e8f4db7c437e5fb44eace3ab7fadaa9f6524aa8`) y ERP Web (`sha256:953d0a1eef17b6357b5fdcda506e0b4be24106aa1d6530297ca16c84f797321c`), reutilizando las capas compiladas del piloto. Ambos contenedores quedaron saludables. ERP conservó V30. El corte trasladó solamente imágenes y no requirió migraciones ni intervención sobre cuentas o datos.

## Plan Lector 2027

Implementación y comprobación local focalizada completadas, con aprobación manual del propietario. El ERP resuelve la asignación por matrícula de 2026. Los tres componentes están activos en producción en `467d2b3`, con el artefacto corregido de Aula API, nueve PDF privados y rechazo de consultas anónimas. Se verificaron tarjeta, apertura y descarga del PDF de tercero de Secundaria con una sesión estudiantil de producción. [Integración, carga y comprobaciones](../../../aula/README.md#despliegue-de-plan-lector-2027).

| Verificación | Estado | Evidencia y pendiente |
|---|---|---|
| Requisitos | En progreso | Diagnóstico autorizado. [Paquete CLARO](MODULA_CLARO_SIAGIE_INCREMENTO_1.json) listo para revisión previa. Importación formal pendiente. |
| Análisis funcional | Completada | Flujo de diagnóstico del incremento 1 delimitado y [maqueta](PROPUESTA_INTERACTIVA_SIAGIE.html) aprobada el 18/12/2026. |
| Arquitectura | En progreso | [API](ARQUITECTURA.md), [estados y V13](MODELO_DATOS.md). Retención y límites externos para producción pendientes. |
| Implementación | Completada | Incremento 1 integrado y disponible en ERP local. Flyway aplicó V13 sobre la base existente. |
| Verificación y pruebas | En progreso | [Resultados](PRUEBAS.md) de UI, API local con OIDC, 50 PDF sintéticos, límites y preservación de datos. Queda la comprobación manual de la pantalla en una sesión real de navegador. |

## Incremento 2

| Verificación | Estado | Evidencia y pendiente |
|---|---|---|
| Requisitos | Completada | El propietario autorizó el alcance local tras aceptar los cuatro diagnósticos. MODULA quedó expresamente postergado. |
| Análisis funcional | Completada | [Confirmación histórica y reglas de conflicto](ESPECIFICACION.md#9-incorporación-histórica-2026). |
| Arquitectura | Completada | ERP V14, Identidad V8 y outbox existente. [Memoria técnica](MEMORIA_TECNICA_SIAGIE.md#incremento-2--incorporación-histórica-2026). |
| Implementación | Completada | Confirmación en Documentos, persistencia histórica, interruptor, cuentas en resguardo y separación de la proyección académica. |
| Verificación y pruebas | Completada | El propietario validó la incorporación real y las correcciones de visibilidad. Los ajustes finales del directorio y los estados visuales se verifican con [pruebas focalizadas](PRUEBAS.md#ajustes-finales-del-directorio-y-documentos). |

## Incremento 3A

| Verificación | Estado | Evidencia y pendiente |
|---|---|---|
| Requisitos | Completada | Registro y asociación autorizados a partir de v1.21. |
| Análisis funcional | Completada | Titular, versiones, tutorías, conciliación explícita y autorización por Dirección. |
| Arquitectura | Completada | V15 y V16 en PostgreSQL, PNG en SeaweedFS privado y API ERP. [Memoria técnica](MEMORIA_TECNICA_SIAGIE.md). |
| Implementación | Completada | Administración ERP de firmas, sellos y tutorías documentales. |
| Verificación y pruebas | En progreso | Diez versiones registradas localmente. La imagen de Dirección tiene autorización general para SIAGIE 2026 y las nueve firmas de tutores esperan conciliación. [Pruebas de 3A](PRUEBAS.md#incremento-3a). |
## Incremento 3B

| Verificación | Estado | Evidencia y pendiente |
|---|---|---|
| Requisitos | Completada | Carga, automatización, versiones y publicación privada autorizadas en v1.28. |
| Análisis funcional | Completada | Ámbitos, vigencia del año documental, confirmación de tutor y publicación por edición. [Especificación](ESPECIFICACION.md#incremento-3b--libretas-siagie). |
| Arquitectura | Completada | ERP V17, outbox de Identidad existente y SeaweedFS privado. [Modelo](MODELO_DATOS.md#v17--procesamiento-y-ediciones-siagie). |
| Implementación | Completada | Procesamiento persistente, firmado, correcciones y registro privado de publicación. El acceso familiar se reserva para el incremento 4. |
| Verificación y pruebas | Completada | El piloto de incorporación de 17 libretas fue confirmado por el propietario. En V17 se verificó que Coordinación y Dirección pueden consultar la confirmación de tutoría del lote existente. Sigue pendiente la validación manual de la firma y su publicación. [Memoria técnica](MEMORIA_TECNICA_SIAGIE.md#permisos-operativos-siagie). |

La política v1.53 limita el PDF firmado a superponer imágenes. Se revirtió la corrección masiva tras respaldar y verificar las primeras versiones. Las 111 primeras ediciones están vigentes y la revisión visual individual queda a cargo del propietario. [Memoria técnica](MEMORIA_TECNICA_SIAGIE.md#reversión-y-geometría-de-solo-imágenes--coordinación-v153).

## Incremento 4

| Verificación | Estado | Evidencia y pendiente |
|---|---|---|
| Requisitos | Completada | v1.50 define la emisión aleatoria y la custodia local. Se conserva la consulta de la última edición propia sin matrícula vigente. |
| Análisis funcional | Completada | Acceso documental independiente de lo académico, con control de propiedad, publicación y estado de la cuenta en cada solicitud. |
| Arquitectura | Completada | Identidad valida la cuenta, ERP autoriza el PDF de SeaweedFS y Aula entrega la información a la sesión. Se reutiliza la vista de publicaciones de V17. |
| Implementación | Completada | V9 en Identidad, alta y recuperación con temporal, custodia local y habilitación de las 17 cuentas estudiantiles existentes. |
| Verificación y pruebas | En progreso | Pruebas focalizadas y migración local verificadas. Las 17 publicaciones se conservaron. Pendiente el primer acceso manual real. [Memoria técnica](MEMORIA_TECNICA_SIAGIE.md#contraseñas-temporales-estudiantiles--coordinación-v150). |

En v1.58 el acceso estudiantil documental pasa al registro familiar excepcional. La matrícula ordinaria conserva su entrega de contraseña temporal y cambio obligatorio. [Memoria técnica](MEMORIA_TECNICA_SIAGIE.md#registro-familiar-excepcional--coordinación-v158).

### Registro familiar 2026 y apoderamientos desde Solicitudes de acceso

| Verificación | Estado | Evidencia |
|---|---|---|
| Requisitos | Completada | Apoderamiento validado a partir de una solicitud aprobada y confirmación de contraseña por estudiante. |
| Análisis funcional | Completada | Primera activación, reactivación de acceso, revocación acotada y eliminación del bloqueo temporal automático. |
| Arquitectura | Completada | Identidad, API ERP, ERP Web y Aula Web. Contratos existentes ampliados, sin cambios de esquema. |
| Implementación | Completada | Ambos cambios activos en el corte consolidado `ce46eba` de Identidad, API ERP, ERP Web y Aula Web. |
| Verificación y pruebas | Completada | 37 pruebas y Chrome de escritorio validados en el piloto. Salud, recursos web y acceso privado confirmados en producción. Los digests configurados en `version.env` coinciden con el manifiesto y sus prefijos con las imágenes de los cuatro contenedores activos. [Registro familiar y apoderamiento institucional](MEMORIA_TECNICA_SIAGIE.md#registro-familiar-y-apoderamiento-institucional). |

### Integración del apoderamiento en la aprobación

| Verificación | Estado | Evidencia |
|---|---|---|
| Requisitos | Completada | Alta o reutilización por DNI, vínculo con hijos aprobados, contacto opcional y previsualización histórica antes de regularizar. |
| Análisis funcional | Completada | 123 solicitudes aprobadas, 80 adultos distintos y 94 pares declarados en Identidad. ERP registraba cero apoderamientos. |
| Arquitectura | Completada | Proyección auditada en Personas, consulta de vínculos en Matrículas, contrato interno de Identidad y migraciones ERP V25 y V26. |
| Implementación | Completada | Aprobación y regularización sin formularios adicionales. [Reglas y procedimiento](MEMORIA_TECNICA_SIAGIE.md#apoderamiento-por-declaración-aprobada). |
| Verificación y pruebas | Completada | Prueba sintética y compilación reutilizadas. Cotejo focalizado en producción de la misma ficha de apoderado en dos Matrículas. |

Producción activa con `35d5df2`, respaldo previo verificado y migraciones V25 y V26 aplicadas. Se regularizaron 143 solicitudes con 92 fichas y 109 vínculos nuevos. El cotejo confirmó una ficha en dos Matrículas. [Evidencia del cierre](MEMORIA_TECNICA_SIAGIE.md#producción-y-regularización-del-31122026).


## Certificados de talleres

| Verificación | Estado | Evidencia y pendiente |
|---|---|---|
| Requisitos | Completada | Alcance local autorizado en coordinación v1.104 y en el encargo de Certificados de talleres. |
| Análisis funcional | Completada | [Carga, emisión, publicación y corrección](ESPECIFICACION.md#certificados-de-talleres). |
| Arquitectura | Completada | [Migración V21 y almacenamiento privado](MODELO_DATOS.md#v21--certificados-de-talleres). |
| Implementación | Completada | ERP Documentos y Aula Mis documentos, con modelo y firma independientes de SIAGIE. |
| Verificación y pruebas | En progreso | [Pruebas automatizadas y validación local](PRUEBAS.md#certificados-de-talleres). Pendiente aceptación visual del propietario. |

### Refinamiento de escritorio

| Verificación | Estado | Evidencia y pendiente |
|---|---|---|
| Requisitos | Completada | Diseño aprobado para escritorio. Referencia de 1440 px. Móviles y tabletas aplazados. |
| Análisis funcional | Completada | Selección persistente entre vistas y confirmación expresa antes de publicar, eliminar o retirar. |
| Arquitectura | Completada | Cambios acotados al ERP web de Certificados con los contratos y migraciones existentes. |
| Implementación | Completada | Cuadrícula de selección, contadores, diálogos compartidos y transiciones con movimiento reducido. |
| Verificación y pruebas | En progreso | Compilación, diez pruebas focalizadas y recorrido de Chrome en el piloto. Queda la aceptación visual y funcional del propietario. [Memoria técnica](MEMORIA_TECNICA_SIAGIE.md#tarjetas-y-confirmaciones-de-escritorio-en-el-piloto). |

### Panel de Crear certificado en escritorio

| Verificación | Estado | Evidencia y pendiente |
|---|---|---|
| Requisitos | Completada | Desplazamiento de página, transición de entrada y salida y alineación de los cuatro campos. |
| Análisis funcional | Completada | Se conservan tarjetas, selecciones y comportamiento de los filtros. |
| Arquitectura | Completada | Ajuste en `SeleccionManualCertificados.tsx` y `documentos.css`. Los endpoints y las reglas de negocio permanecen intactos. |
| Implementación | Completada | Panel de altura natural con transiciones de 240 ms, movimiento reducido y grupo de aula con nombre accesible. |
| Verificación y pruebas | En progreso | Compilación, siete pruebas focalizadas y Chrome a 1440 px aprobados. Pendiente la revisión visual del propietario. [Memoria técnica](MEMORIA_TECNICA_SIAGIE.md#desplazamiento-y-transiciones-de-crear-certificado). |

### Filtros combinados y consulta automática

| Verificación | Estado | Evidencia y pendiente |
|---|---|---|
| Requisitos | Completada | Búsqueda académica combinada, sección adicional y consulta automática en escritorio. |
| Análisis funcional | Completada | La consulta mediante botón queda sustituida por cambios de filtro con paginación desde la primera página. |
| Arquitectura | Completada | Parámetros opcionales en las rutas de matrículas y componente de transición compartido. Se conservan autorización, elegibilidad y contrato de certificados. |
| Implementación | Completada | Filtros combinados, selección persistente y descarte de respuestas superadas. Sin migraciones. |
| Verificación y pruebas | En progreso | Compilación, once pruebas focalizadas y recorrido en Chrome a 1440 px. Pendiente aprobación definitiva del propietario. [Memoria técnica](MEMORIA_TECNICA_SIAGIE.md#filtros-combinados-y-consulta-automática-de-certificados). |

### Retorno al listado y acciones compactas

| Verificación | Estado | Evidencia y pendiente |
|---|---|---|
| Requisitos | Completada | Retorno mediante los cuatro campos, tarjetas sin iniciales y acciones compactas en Consultar certificados. |
| Análisis funcional | Completada | Se conservan filtros, selección, permisos, disponibilidad de acciones por estado y confirmaciones. |
| Arquitectura | Completada | Ajuste de ERP web. Se reutilizan la respuesta de matrículas, la transición y la iconografía institucional. |
| Implementación | Completada | Retorno inmediato con los filtros vigentes, tarjetas alineadas y acciones de 28 px. |
| Verificación y pruebas | En progreso | Compilación, ocho pruebas focalizadas y Chrome de escritorio a 1440 px correctos. Pendiente aprobación definitiva del propietario. [Memoria técnica](MEMORIA_TECNICA_SIAGIE.md#retorno-al-listado-y-acciones-compactas-de-certificados). |

La aprobación definitiva del propietario sustituye la revisión pendiente del piloto. La verificación productiva se registra por separado con el inventario vivo, la versión aplicada y la configuración privada. [Registro de publicación](MEMORIA_TECNICA_SIAGIE.md#aprobación-definitiva-y-registro-de-la-publicación).

El esquema productivo V20 superó el ensayo aislado a V23 y se confirmó la instalación de las herramientas corregidas. La activación sigue pendiente de verificar el inventario vivo y el respaldo previo.

### Corrección del Excel de certificados en producción

El propietario confirmó que el módulo ya está activo en producción. La corrección se limita al reconocimiento exacto de nombres y a la presentación de Corregir y Quitar. [Memoria técnica](MEMORIA_TECNICA_SIAGIE.md#corrección-de-nombres-siagie-en-el-excel).

| Verificación | Estado | Evidencia y pendiente |
|---|---|---|
| Requisitos | Completada | Tres formas de nombre completo y controles compactos en la revisión. |
| Análisis funcional | Completada | SIAGIE estructura apellidos y nombres. Se conserva la corrección manual ante ambigüedad. |
| Arquitectura | Completada | ERP API y ERP Web, con el contrato de importación y el esquema existentes. |
| Implementación | Completada | Normalización exacta, claves estructuradas y estilos institucionales reutilizados. |
| Verificación y pruebas | En progreso | Compilación, 46 pruebas focalizadas y Chrome en piloto aprobados. ERP API y ERP Web activos. Revisión con matrícula real aprobada en producción. Plantilla oficial 2026 activada y verificada en el despliegue siguiente. |

### Equivalencia de Dirección y Coordinación y plantilla oficial 2026

| Verificación | Estado | Evidencia |
|---|---|---|
| Requisitos | Completada | El propietario autorizó permisos operativos iguales y la activación privada de la plantilla oficial. |
| Análisis funcional | Completada | Se conserva el rol registrado, la autoría y el área exclusiva de ADMINISTRADOR. |
| Arquitectura | Completada | Política de acceso compartida en ERP API y ERP Web. Registro privado de Certificados con geometría 2 en el esquema existente. |
| Implementación | Completada | Commit `4dd4a58`, ERP API y ERP Web saludables en producción. Plantilla, firma y sello reales activos para 2026. [Despliegue 52619102226](https://github.com/CuevaBenjamin-dev/boston-aula-virtual/actions/runs/52619102226). |
| Verificación y pruebas | Completada | 32 pruebas API, 14 web y compilación aprobadas. Chrome y consultas autenticadas con Coordinación en producción. Dirección se verificó con sesiones sintéticas. La activación se comprobó sin emitir certificados reales. [Evidencia técnica](MEMORIA_TECNICA_SIAGIE.md#evidencia-del-despliegue). |

### Importación de talleres con nombres en cualquier orden

| Verificación | Estado | Evidencia |
|---|---|---|
| Requisitos | Completada | Excel de dos columnas, coincidencia exacta de palabras en cualquier orden y confirmación de nombres aproximados o ambiguos. |
| Análisis funcional | Completada | La búsqueda manual acepta fragmentos. La importación anterior solo comparaba tres órdenes fijos. La corrección del estudiante cubre todos los talleres de la fila. |
| Arquitectura | Completada | Revisión y corrección de solo lectura. Matrículas elegibles del periodo, catálogo y duplicados revalidados en el servidor. Esquema vigente. |
| Implementación | Completada | ERP Web `add6015` y ERP API `e7d0ef7` activos en producción. |
| Verificación y pruebas | Completada | Pruebas focalizadas, compilación, Chrome de escritorio y revisión productiva de las nueve filas. Dos coincidencias exactas, seis filas con sugerencias y una sin coincidencia verificable. [Resultados, digests y limitaciones](MEMORIA_TECNICA_SIAGIE.md#resultado-final-en-producción). |

### Revisión asistida e incorporación histórica por código

| Verificación | Estado | Evidencia |
|---|---|---|
| Requisitos | Completada | Identificación exacta o revisión explícita, confirmación por fila y alta SIAGIE 2026 mediante DNI o código. |
| Análisis funcional | Completada | Prenombres omitidos, variantes ortográficas y un original histórico sin DNI explican los casos remitidos. |
| Arquitectura | Completada | ERP API, ERP Web, Identidad y Aula Web. Migraciones ERP V24 e Identidad V11 y resguardo de la cuenta mediante la integración existente. |
| Implementación | Completada | Commit `ef93f66`, coincidencias explicadas, revisión conjunta e incorporación idempotente. [Memoria técnica](MEMORIA_TECNICA_SIAGIE.md#revisión-de-coincidencias-e-identificación-siagie-sin-dni). |
| Verificación y pruebas | Completada | Alta individual de CE verificada en producción. Matrícula histórica finalizada, cuenta confirmada por Identidad y primera libreta publicada y vigente con acceso privado. [Resultados](MEMORIA_TECNICA_SIAGIE.md#alta-con-carné-y-publicación-de-la-libreta-en-producción). |

La incorporación individual mediante CE estuvo suspendida por prioridad institucional y se retomó al localizar el diagnóstico exacto del PDF oficial.
