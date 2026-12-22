#!/usr/bin/env bash
set -Eeuo pipefail
umask 077
[[ $EUID == 0 && $# == 2 && $1 =~ ^[0-9a-f]{40}$ && -f $2 ]] || exit 1
commit=$1
manifest=$(realpath "$2")
fuente=$(cd -- "$(dirname -- "$0")" && pwd)
destino=/opt/sistema-bbs
[[ ! -e $destino ]] || { echo 'Ya existe una instalación. Verifica su estado antes de continuar.'; exit 1; }
for puerto in 8088 8089 9000; do
  [[ -z $(ss -Hltn "sport = :$puerto") ]] || { echo "Puerto BBS ocupado: $puerto"; exit 1; }
done
[[ -z $(docker ps -aq --filter label=com.docker.compose.project=sistema-bbs) ]]
for volumen in sistema-bbs_pg_data sistema-bbs_s3_data; do
  if docker volume inspect "$volumen" >/dev/null 2>&1; then echo 'Ya hay un volumen con nombre BBS.'; exit 1; fi
done
declare -A claves=( [identidad]=IDENTIDAD [api-erp]=ERP_API [api-aula]=AULA_API [frontend]=AULA_WEB [erp-web]=ERP_WEB )
declare -A imagenes
while IFS=' ' read -r servicio digest extra; do
  case "$servicio" in identidad|api-erp|api-aula|frontend|erp-web) ;; *) exit 1;; esac
  [[ ! -v "imagenes[$servicio]" && $digest =~ ^sha256:[0-9a-f]{64}$ && -z $extra ]] || exit 1
  imagenes[$servicio]="ghcr.io/cuevabenjamin-dev/boston-aula-virtual-$servicio@$digest"
done < "$manifest"
(( ${#imagenes[@]} == 5 ))
for servicio in "${!imagenes[@]}"; do docker pull "${imagenes[$servicio]}"; done

install -d -m 750 "$destino"
cd "$destino"
install -d -m 700 privado privado/tls privado/custodia privado/respaldos
install -m 644 "$fuente"/{compose.yaml,01-bases.sql,Caddyfile,Caddyfile.erp,inventario.sql} .
install -m 750 "$fuente"/{restaurar-inicial,respaldar,desplegar,salud}.sh .
for variable in POSTGRES_PASSWORD S3_ACCESS_KEY S3_SECRET_KEY OIDC_CLIENT_SECRET ERP_CLIENT_SECRET ERP_WEB_CLIENT_SECRET; do
  printf '%s=%s\n' "$variable" "$(openssl rand -hex 32)" >> privado/sistema.env
done
for servicio in identidad api-erp api-aula frontend erp-web; do
  printf '%s_IMAGE=%s\n%s_COMMIT=%s\n' "${claves[$servicio]}" "${imagenes[$servicio]}" "${claves[$servicio]}" "$commit" >> version.env
done
docker compose --env-file privado/sistema.env --env-file version.env config --quiet
docker volume create sistema-bbs_s3_data >/dev/null
echo 'Infraestructura BBS preparada. Restaura el respaldo antes de iniciar sus API.'
