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
recarga_enviada=no
limpiar() {
  local status=$?
  trap - EXIT
  if (( status != 0 )); then
    rm -f -- "$enlace" "$sitio" "$acceso"
    if [[ $recarga_enviada == yes ]]; then
      nginx -t && systemctl reload nginx || true
    fi
  fi
  exit "$status"
}
trap limpiar EXIT
install -m 644 "$fuente/nginx-acceso-previo.conf" "$acceso"
install -m 644 "$fuente/nginx.conf" "$sitio"
ln -s "$sitio" "$enlace"
nginx -t
recarga_enviada=yes
systemctl reload nginx
# La recarga envía una señal. El certificado cambia cuando los nuevos workers aceptan TLS.
esperada=$(openssl x509 -in "$privado/tls/origen.pem" -noout -sha256 -fingerprint)
for app in erp aula identidad; do
  host="$app.bostonbbs.com"
  lista=no
  for intento in {1..15}; do
    if presentada=$(timeout 2 openssl s_client -connect 127.0.0.1:443 -servername "$host" </dev/null 2>/dev/null |
        openssl x509 -noout -sha256 -fingerprint 2>/dev/null) && [[ $presentada == "$esperada" ]]; then
      lista=yes
      break
    fi
    sleep 0.2
  done
  if [[ $lista == no ]]; then
    echo "Nginx no presentó el certificado BBS esperado para $host." >&2
    exit 1
  fi
done
echo 'Sitios BBS instalados con acceso previo limitado a loopback.'
