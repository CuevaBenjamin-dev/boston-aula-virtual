#!/usr/bin/env bash
set -Eeuo pipefail
[[ $EUID == 0 ]] || exit 1
fuente=$(cd -- "$(dirname -- "$0")" && pwd)
privado=/opt/sistema-bbs/privado
sitio=/etc/nginx/sites-available/sistema-bbs.conf
enlace=/etc/nginx/sites-enabled/sistema-bbs.conf
acceso=/etc/nginx/snippets/sistema-bbs-acceso.conf
[[ -f "$privado/restauracion-inicial.ok" && ! -e $sitio && ! -L $enlace && ! -e $acceso ]]
/opt/sistema-bbs/salud.sh
for host in erp aula identidad; do
  openssl x509 -in "$privado/tls/origen.pem" -noout -checkhost "$host.bostonbbs.com" | grep -Fq 'does match certificate'
done
openssl x509 -in "$privado/tls/origen.pem" -noout -checkend 86400
nginx -t
limpiar() {
  local status=$?
  trap - EXIT
  if (( status != 0 )); then rm -f -- "$enlace" "$sitio" "$acceso"; fi
  exit "$status"
}
trap limpiar EXIT
install -m 644 "$fuente/nginx-acceso-previo.conf" "$acceso"
install -m 644 "$fuente/nginx.conf" "$sitio"
ln -s "$sitio" "$enlace"
nginx -t
systemctl reload nginx
echo 'Sitios BBS instalados con acceso previo limitado a loopback.'
