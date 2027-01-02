# Producción de Sistema BBS

## Alcance

Proyecto Compose `sistema-bbs` en `/opt/sistema-bbs`, con PostgreSQL y SeaweedFS exclusivos y sin puertos externos propios. Nginx frontal termina HTTPS. Caddy enruta dentro del proyecto. El volumen `sistema-bbs_s3_data` se aprovisiona una vez y Compose lo monta como externo. Una actualización ordinaria conserva ese mismo volumen.

| Servicio | URL | Destino Nginx |
|---|---|---|
| Aula Virtual | https://aula.bostonbbs.com | 127.0.0.1:8088 |
| ERP | https://erp.bostonbbs.com | 127.0.0.1:8089 |
| Identidad | https://identidad.bostonbbs.com | 127.0.0.1:9000 |

OIDC usa retornos públicos exactos. Las cookies se limitan a HTTPS, SameSite Lax y 12 horas. Los recursos versionados se pueden almacenar un año. HTML se revalida. Sesiones, autenticación, API y objetos privados se excluyen de caché.

## Instalación inicial

1. En GitHub ejecutar **Desplegar Sistema BBS en producción** desde `main`, con **todos** y **solo_imagenes**. Descargar el artefacto `imagenes-bbs-<sha>` y conservar el SHA completo. Dar al Docker del VPS acceso de lectura a GHCR por un canal privado si lo requiere el registro.
2. Transferir solo `infra/produccion` de ese commit y el manifiesto a una carpeta privada del VPS. Desde dicha carpeta ejecutar `sudo bash ./instalar.sh SHA_COMPLETO ./imagenes-bbs`. Prepara los archivos root-owned de BBS y genera secretos independientes en `privado/sistema.env`.
3. En la raíz del repositorio local ejecutar `python infra/produccion/exportar-local.py` durante la ventana de traslado. Pausa únicamente BBS, captura las tres bases y SeaweedFS y restablece los servicios locales. Transferir por SSH la copia verificada a un directorio privado del VPS. Ejecutar `sudo /opt/sistema-bbs/restaurar-inicial.sh /ruta/privada/de/la/copia`. Solo acepta bases y volumen vacíos. Contrasta inventarios de tablas y archivos, conserva contraseñas y aparta las sesiones y las llaves OIDC de origen.
4. Desde `/opt/sistema-bbs`, ejecutar `sudo docker compose --env-file privado/sistema.env --env-file version.env up -d --wait --wait-timeout 240` y `sudo ./salud.sh`. Verificar los recuentos y consumo del proyecto.
5. Instalar una cadena TLS válida en `privado/tls/origen.pem` y la clave correspondiente en `privado/tls/origen.key` con modo 0600. Debe cubrir los tres nombres. Ejecutar `sudo bash ./instalar-nginx.sh` desde la carpeta de instalación. Añade solo el sitio y el fragmento BBS, valida antes de recargar y habilita acceso previo solo en loopback.
6. Validar desde el VPS o por un túnel SSH el certificado, OIDC, cambio obligatorio, cierre de sesión, roles, registro familiar y documentos. Comprobar visualización y descarga del documento propio y rechazo a terceros con una sesión autorizada. Comparar inventarios y verificar los servicios preexistentes. Evitar registros ficticios persistentes.
7. Crear en Cloudflare exclusivamente los tres A proxied. Si la zona ya usa Full (strict), conservarlo. De lo contrario, aplicar `strict` con una regla SSL limitada a los hosts de BBS. Excluir de caché todas las rutas salvo estáticos versionados y comprobar la precedencia frente a las reglas existentes. Tras la aceptación, retirar el bloqueo solo de `/etc/nginx/snippets/sistema-bbs-acceso.conf`, validar con `sudo nginx -t` y recargar. Comprobar las tres URLs y cabeceras desde el exterior. [Cloudflare Full (strict)](https://developers.cloudflare.com/ssl/origin-configuration/ssl-modes/full-strict/) · [SSL por host](https://developers.cloudflare.com/rules/configuration-rules/settings/#ssl).
8. Instalar `sistema-bbs-respaldo.service` y `sistema-bbs-respaldo.timer` en `/etc/systemd/system/`. Aplicar `sudo systemctl daemon-reload` y `sudo systemctl enable --now sistema-bbs-respaldo.timer`. Verificar con `systemctl list-timers sistema-bbs-respaldo.timer`. El respaldo diario de las 03:15 pausa únicamente BBS, conserva 30 días verificados y requiere otra copia privada ante pérdida del VPS.

## Actualizaciones y recuperación

1. Desarrollar en local, ejecutar las pruebas de los componentes afectados e integrar el commit revisado en `main`. El push ejecuta CI.
2. En **Actions → Desplegar Sistema BBS en producción → Run workflow**, seleccionar `main` y **todos** o un componente compatible. Dejar **solo_imagenes** desmarcado y marcar **migraciones** solo después de revisar y autorizar los cambios de esquema. [Ejecución manual en GitHub Actions](https://docs.github.com/en/actions/how-tos/write-workflows/choose-when-workflows-run/trigger-a-workflow).
3. Configurar el entorno GitHub `bbs-produccion` con la variable `BBS_SSH_USER` y los secretos `BBS_SSH_HOST`, `BBS_SSH_PRIVATE_KEY` y `BBS_SSH_KNOWN_HOSTS`. Usar una clave de automatización dedicada con comando forzado, sin túneles ni sesión interactiva, y la huella SSH verificada. El modo **solo_verificar** comprueba SSH, el permiso de despliegue y la salud de Identidad sin tocar servicios ni publicar imágenes. La única autorización sudo de automatización necesaria es el script root-owned `/opt/sistema-bbs/desplegar.sh`. Los cambios de infraestructura requieren instalación administrativa por separado.
4. El workflow publica imágenes con el SHA de Git, aplica digests a los servicios seleccionados y comprueba salud. Ante migraciones nuevas exige autorización y respaldo. Utiliza los volúmenes de producción. Si falla, revierte las imágenes solo si pudo comprobar que Flyway conserva el mismo esquema.
5. Consultar `/opt/sistema-bbs/version.env` para ver el commit y digest de cada servicio. Las versiones previas quedan en `privado/versiones`. Para revertir un componente compatible, preparar una línea `servicio sha256:digest_anterior` y ejecutar `sudo /opt/sistema-bbs/desplegar.sh no SHA_ANTERIOR < manifiesto`. Si el esquema cambió, preparar una corrección hacia adelante o ensayar la restauración en volúmenes aislados y autorizar el corte. Verificar el manifiesto SHA-256 de la copia privada antes de restaurar.

Para una versión que deba publicar imágenes antes de una ventana de migración, incluir `[bbs-imagenes]` en el mensaje del último commit del push a `main`. GitHub publica las imágenes y el manifiesto sin aplicar el cambio al VPS. Tras verificar la copia previa y ensayar las migraciones, usar en el VPS el manifiesto íntegro del mismo SHA con `sudo /opt/sistema-bbs/desplegar.sh yes SHA < manifiesto`. El script lee el manifiesto desde un descriptor independiente. Contrastar todas sus líneas con `version.env`, la identidad inmutable de las imágenes y los contenedores activos. Si la restauración completa pudiera descartar escrituras posteriores, conservar primero el estado actual y verificar una corrección hacia adelante o una recuperación ensayada antes del corte.

El respaldo manual de la ventana de actualización admite `sudo ./respaldar.sh --conservar-anteriores`. El desplegador también usa esa opción para su respaldo de migraciones. El temporizador diario conserva su política de retención.

Los pushes ordinarios a `main` comparan el código con la última ejecución automática que aplicó cambios en el VPS. Las ejecuciones que solo publican imágenes se excluyen de esa base. Después de una activación manual completa y verificada, el operador puede registrar su SHA en la variable de entorno de GitHub `BBS_BASE_MANUAL` en `bbs-produccion`. El workflow exige que ese SHA forme parte de la historia de `main`, utiliza la base más reciente y verifica que el VPS confirme los servicios completos del manifiesto y el mismo SHA. El despliegue normal conserva la clave SSH y la regla sudo existentes. Una migración nueva sigue requiriendo autorización explícita y respaldo verificado.

Para un hotfix coordinado de ERP, marcar el commit con `[bbs-manual]` y ejecutar el workflow de producción en `main` con `componente=erp`. Esa opción publica y aplica juntas las imágenes `api-erp` y `erp-web`, y exige la confirmación de ambas entradas del manifiesto. Mantener `migraciones=false` en cambios de código sin migraciones.

### Permisos del ERP y plantilla oficial de talleres

Dirección y Coordinación operan con permisos equivalentes desde el ERP. Las credenciales, el rol registrado y la autoría de las acciones se conservan. La administración de cuentas sigue reservada a ADMINISTRADOR.

La plantilla oficial 2026 se registra desde una sesión ERP de cualquiera de los dos roles con `POST /api/erp/v1/documentos/certificados-talleres/plantilla`, CSRF y multipart con los campos `modelo` y `firma`. Usar el PDF original y el PNG autorizado desde custodia privada. El servidor valida el PDF por huella, conserva el contenido visible y la transparencia del PNG al normalizarlo, almacena ambos en el bucket privado de Certificados y activa la geometría 2. Verificar `GET /api/erp/v1/documentos/certificados-talleres/plantilla?anio=2026` con sesión y comprobar el rechazo anónimo. La validación productiva se realiza sin emitir, publicar ni retirar certificados.

El despliegue de equivalencia y activación del 29/12/2026 se realizó con `componente=erp` y `migraciones=false`. El workflow confirmó los dos contenedores saludables y las pruebas autenticadas confirmaron el acceso de Coordinación y el rechazo a la administración de cuentas. La plantilla oficial quedó activa con la imagen real aprobada. [Evidencia, versión y digests](../erp/modulos/documentos/MEMORIA_TECNICA_SIAGIE.md#evidencia-del-despliegue).

### Revisar una importación de talleres en producción

En **Documentos → Certificados de talleres → Importar Excel**, seleccionar el periodo y revisar un XLSX de dos columnas, **Nombre completo** y **Talleres**. Los talleres se separan por comas. La revisión identifica por nombre completo en cualquier orden. Para un nombre aproximado o ambiguo, usar **Revisar**, comprobar las evidencias y la matrícula oficial y confirmar la selección para todos los talleres de la fila. La revisión vuelve a validar elegibilidad y duplicados, y muestra qué combinaciones pueden crearse. Revisar y corregir tienen efectos de solo lectura. El despliegue de este cambio actualiza el par ERP API y ERP Web con `migraciones=false`.

La primera corrección se verificó en producción con ERP Web del commit `add6015` y ERP API del commit `e7d0ef7`. El ajuste intermedio de similitud actualizó solo `api-erp`. Tras un despliegue, recargar Documentos antes de revisar nuevamente el archivo. Ante una fila sin candidato, verificar el nombre oficial y la matrícula del periodo antes de incluirla en la emisión. [Evidencia de producción y digests activos](../erp/modulos/documentos/MEMORIA_TECNICA_SIAGIE.md#resultado-final-en-producción).

### Incorporación histórica por código y revisión de talleres

Para esta actualización, ejecutar el workflow con `componente=siagie` y `migraciones=true`. Aplica juntos Identidad, ERP API, ERP Web y Aula Web. El desplegador exige y verifica el respaldo privado antes de instalar V24 de ERP y V11 de Identidad. Una reversión que toque esquema requiere ensayar la recuperación y preservar escrituras posteriores.

Confirmar únicamente el original que sustenta la incorporación. Si el PDF contiene DNI válido, ese será el usuario. De lo contrario se conserva el código textual en la matrícula histórica y en Identidad. La opción individual `codigoComoCe` exige respaldo institucional explícito. Verificar el estado de la cuenta desde Identidad sin activar ni revelar credenciales fuera de los canales existentes. Revisar el Excel sigue siendo una operación de solo lectura.

La revisión de coincidencias se realiza mediante **Revisar**, que aparece en las filas pendientes. Contrastar las evidencias y la matrícula, seleccionar un candidato y confirmar. La confirmación de revisión abarca los talleres de la misma fila y conserva las validaciones de periodo, catálogo y duplicados. Cancelar o descartar conserva la revisión original.

El despliegue `ef93f66` verificó el respaldo previo, aplicó las dos migraciones y activó los cuatro componentes. Se comprobó la salud institucional y la coincidencia de los recursos web de ERP y Aula con GHCR. Para una incorporación sin DNI, cotejar Personas, Matrículas, el registro histórico y la cuenta de Identidad antes de confirmar el PDF original. Si hay coincidencias previas, conciliarlas mediante el flujo institucional. [Ejecución y evidencia](../erp/modulos/documentos/MEMORIA_TECNICA_SIAGIE.md#activación-y-respaldo-en-producción).

Si el diagnóstico devuelve `HASH_REPETIDO`, identificar el original exacto por su huella y comprobar el modo y el titular del lote previo. Reutilizar la posición del diagnóstico elegible a través de `POST /api/erp/v1/documentos/siagie/lotes/{id}/archivos/{posicion}/incorporar`. Usar `codigoComoCe` solo con autorización individual expresa y `aceptarTutor=false` para el alta que debe conservar el tutor ya vinculado. Si el diagnóstico no es visible, usar el inventario privado de solo lectura del VPS. No registrar documentos personales, huellas ni referencias de lotes reales en el repositorio. [Comprobaciones de la incorporación individual](../erp/modulos/documentos/MEMORIA_TECNICA_SIAGIE.md#continuación-del-alta-individual-en-producción).

### Despliegue de registro familiar 2026 y apoderamientos

La opción `siagie` del workflow `produccion.yaml` selecciona `identidad`, `api-erp`, `erp-web` y `frontend`. El despliegue consolidado pasa `migraciones=false` porque ambos cambios usan el esquema existente. En el VPS, `desplegar.sh` coteja Flyway antes de activar los contenedores y exige respaldo previo cuando hay migraciones nuevas autorizadas. El cambio de imágenes reutiliza los volúmenes y la configuración vigentes. Para verificar el corte, cotejar el manifiesto de GHCR con `version.env`, las imágenes de los contenedores activos y los recursos web públicos. Comprobar la salud institucional y que las rutas privadas rechazan el acceso anónimo. [Alcance y resultados](../erp/modulos/documentos/MEMORIA_TECNICA_SIAGIE.md#registro-familiar-y-apoderamiento-institucional).

### Despliegue de Personas y Certificados de trabajo V30

El 01/01/2027 a las 21:17 UTC el procedimiento habitual validó la revisión `1b3950c3181623d55efd617b2d2dc4327f53040b`. El propietario autorizó el corte tras la revisión manual de los dos recorridos en escritorio. La publicación en GHCR reutilizó las capas compiladas del piloto y se limitó a tres componentes. Se ejecutó `/opt/sistema-bbs/desplegar.sh yes` con el manifiesto de la revisión. El script detectó únicamente `V30__retiro_registros_erroneos.sql` en ERP y verificó el respaldo privado `/opt/sistema-bbs/privado/respaldos/20270101T211459Z` antes de activar las imágenes. El respaldo pausó temporalmente BBS y reanudó los servicios. Identidad conservó las migraciones hasta V12 y Aula conservó sus imágenes.

| Componente | Digest del manifiesto aplicado |
|---|---|
| Identidad | `sha256:41e99e2cfecd657f306d64c682e9b96d9f89a215fd7e30d9558b995ed03fddbe` |
| ERP API | `sha256:c53ecd232b1f2e247a3afc5c9c04b525e888ea193991420658f3eb4f3b3d9728` |
| ERP Web | `sha256:ce105b4bb38fb2fb28c1ca26c0c8156a303b3b76dcbe084b358a73a44457d87d` |

El desplegador confirmó los tres contenedores saludables. Se cotejaron en GHCR los digests y, en ambos JAR, la configuración propia y los archivos de Flyway. El ERP público sirvió `/assets/index-PE8bHIJx.js` idéntico a la imagen publicada. Documentos, el inicio de sesión y el registro familiar respondieron por HTTPS. Personas, certificados laborales y administración de cuentas devolvieron HTTP 401 sin sesión. El cotejo funcional autenticado en producción requiere una sesión de Dirección o Coordinación. Las comprobaciones efectuadas no emitieron certificados ni eliminaron fichas o cuentas.

### Despliegue del retiro coordinado y permisos del Aula

Revisión `7b36f261a7e18db1e5f29aa641a3934a7bc25342` validada el 02/01/2027 a las 02:07 UTC. El procedimiento oficial detectó como únicas migraciones nuevas ERP `V31__permisos_aula_y_retiro_coordinado.sql` e Identidad `V13__retiro_coordinado_erp.sql`. Verificó el respaldo preventivo `/opt/sistema-bbs/privado/respaldos/20270102T020519Z`, conservó la configuración y los volúmenes de producción y confirmó los cinco contenedores saludables.

| Componente | Digest del manifiesto aplicado |
|---|---|
| identidad | `sha256:cf07d74266b427cdc2d99723d3c450f66c993a69cae841e52e78706a8fe5a9e1` |
| api-erp | `sha256:3f506f5f8fed7409a0c864821dabda77957bcd284bee71b852aa2461331b2791` |
| erp-web | `sha256:f41f69f98a8e5ff88af7bd66a6cc14b4055dfeb74fa89282566524d22808dbda` |
| api-aula | `sha256:745f152efd1af09358b96109c23fc0c9c604b63ba7003a38012ae55785945e24` |
| frontend | `sha256:7070c87f5c9c5ac39b0463f6e248652366dede4d1caf5d26f2ae272a334fbb2a` |

El corte reutilizó las validaciones aprobadas del piloto. Se cotejaron la configuración y las migraciones de los JAR con el commit. Las comprobaciones de producción se limitaron al procedimiento de salud y migraciones. Se enviaron únicamente las imágenes y su manifiesto.
