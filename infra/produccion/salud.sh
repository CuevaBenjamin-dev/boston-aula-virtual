#!/usr/bin/env bash
set -Eeuo pipefail
cd /opt/sistema-bbs
curl --fail --silent --show-error --max-time 15 http://127.0.0.1:9000/actuator/health >/dev/null
curl --fail --silent --show-error --max-time 15 -H 'Host: aula.bostonbbs.com' http://127.0.0.1:8088/ >/dev/null
curl --fail --silent --show-error --max-time 15 -H 'Host: erp.bostonbbs.com' http://127.0.0.1:8089/ >/dev/null
for puerto_ruta in '8088/api/aula/documentos' '8089/api/erp/v1/administracion/solicitudes-acceso'; do
  estado=$(curl --silent --show-error --max-time 15 -o /dev/null -w '%{http_code}' "http://127.0.0.1:$puerto_ruta")
  [[ $estado == 401 || $estado == 403 ]]
done
echo 'Identidad, Aula y ERP disponibles; acceso anónimo a las rutas privadas rechazado.'
