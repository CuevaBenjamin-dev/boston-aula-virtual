#!/usr/bin/env bash
set -Eeuo pipefail
umask 077
cd /opt/sistema-bbs
[[ $EUID == 0 ]] || exit 1
bloqueo_heredado=no
dejar_detenido=no
conservar_anteriores=no
for opcion in "$@"; do
  case "$opcion" in
    --bloqueo-heredado) bloqueo_heredado=yes ;;
    --dejar-detenido) dejar_detenido=yes ;;
    --conservar-anteriores) conservar_anteriores=yes ;;
    *) echo "Opción de respaldo no reconocida."; exit 1 ;;
  esac
done
exec 9>privado/operacion.lock
if [[ $bloqueo_heredado == no ]]; then flock -n 9; fi
compose=(docker compose --env-file privado/sistema.env --env-file version.env)
[[ $( "${compose[@]}" ps --status running -q postgres ) ]] || exit 1
destino="privado/respaldos/$(date -u +%Y%m%dT%H%M%SZ)"
mkdir -m 700 "$destino"
reanudar() {
  local status=$?
  trap - EXIT
  "${compose[@]}" up -d --no-deps --wait --wait-timeout 240 seaweedfs identidad api-erp api-aula erp-web frontend erp-proxy proxy || status=1
  exit "$status"
}
if [[ $dejar_detenido == no ]]; then trap reanudar EXIT; fi

# Prepara la imagen auxiliar antes de pausar las escrituras de BBS.
docker image inspect alpine:3.22 >/dev/null 2>&1 || docker pull alpine:3.22 >/dev/null
"${compose[@]}" stop proxy erp-proxy api-aula api-erp identidad seaweedfs >/dev/null
for base in identidad_boston erp_boston_nuevo aula_boston; do
  "${compose[@]}" exec -T postgres pg_dump -U boston -Fc --no-owner --no-acl "$base" > "$destino/$base.dump"
  "${compose[@]}" exec -T postgres pg_restore -l < "$destino/$base.dump" >/dev/null
done
docker run --rm --network none --mount type=volume,source=sistema-bbs_s3_data,target=/data,readonly \
  alpine:3.22 tar -C /data -czf - . > "$destino/seaweedfs.tar.gz"
tar -tzf "$destino/seaweedfs.tar.gz" >/dev/null
tar -C privado -czf "$destino/configuracion-privada.tar.gz" custodia sistema.env
cp version.env "$destino/version.env"
( cd "$destino"; sha256sum ./*.dump ./*.tar.gz version.env > SHA256SUMS; sha256sum -c SHA256SUMS >/dev/null )
touch "$destino/verificado"
if [[ $conservar_anteriores == no ]]; then
  while IFS= read -r -d '' manifiesto; do
    copia=$(dirname "$manifiesto")
    case "$copia" in privado/respaldos/[0-9]*T[0-9]*Z) rm -rf -- "$copia";; esac
  done < <(find privado/respaldos -mindepth 2 -maxdepth 2 -type f -name verificado -mtime +30 -print0)
fi
printf 'Respaldo verificado: %s\n' "$destino"
