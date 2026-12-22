#!/usr/bin/env bash
set -Eeuo pipefail
umask 077
cd /opt/sistema-bbs
[[ $EUID == 0 && $# == 1 && -d $1 && ! -e privado/restauracion-inicial.ok ]] || exit 1
origen=$(realpath -- "$1")
exec 8>privado/operacion.lock
flock -n 8
( cd "$origen"; sha256sum -c SHA256SUMS )
compose=(docker compose --env-file privado/sistema.env --env-file version.env)
for servicio in identidad api-erp api-aula seaweedfs; do
  [[ -z $( "${compose[@]}" ps --status running -q "$servicio" ) ]] || { echo 'Hay servicios BBS activos.'; exit 1; }
done
"${compose[@]}" up -d --wait postgres
docker image inspect alpine:3.22 >/dev/null 2>&1 || docker pull alpine:3.22 >/dev/null
docker volume inspect sistema-bbs_s3_data >/dev/null 2>&1 || docker volume create sistema-bbs_s3_data >/dev/null
s3=(docker run --rm --network none --mount type=volume,source=sistema-bbs_s3_data,target=/data)
"${s3[@]}" alpine:3.22 sh -c 'test -z "$(ls -A /data)"'
bases=(identidad_boston erp_boston_nuevo aula_boston)
for base in "${bases[@]}"; do
  [[ $( "${compose[@]}" exec -T postgres psql -XAt -U boston -d "$base" -c \
    "select count(*) from pg_tables where schemaname='public'" ) == 0 ]] || { echo 'La base destino debe estar vacía.'; exit 1; }
  "${compose[@]}" exec -T postgres pg_restore -l < "$origen/$base.dump" >/dev/null
done
for base in "${bases[@]}"; do
  "${compose[@]}" exec -T postgres pg_restore --single-transaction --exit-on-error --no-owner --no-acl \
    -U boston -d "$base" < "$origen/$base.dump"
  "${compose[@]}" exec -T postgres psql -XAt -U boston -d "$base" < inventario.sql |
    cmp - "$origen/$base.inventario"
done
"${s3[@]}" -i alpine:3.22 tar -C /data -xzf - < "$origen/seaweedfs.tar.gz"
"${s3[@]}" alpine:3.22 sh -c 'cd /data && find . -type f -exec sha256sum {} + | LC_ALL=C sort' |
  cmp - "$origen/seaweedfs.inventario"
# Las sesiones, autorizaciones y llaves OIDC locales quedan en el respaldo, aisladas de producción.
"${compose[@]}" exec -T postgres psql -X -v ON_ERROR_STOP=1 -U boston -d identidad_boston \
  -c 'TRUNCATE spring_session, spring_session_attributes, oauth2_authorization, claves_firma'
for base in erp_boston_nuevo aula_boston; do
  "${compose[@]}" exec -T postgres psql -X -v ON_ERROR_STOP=1 -U boston -d "$base" \
    -c 'TRUNCATE spring_session, spring_session_attributes, oauth2_authorized_client'
done
credenciales=CREDENCIALES_ESTUDIANTILES_SIAGIE_2026.md
if [[ -f "$origen/$credenciales" ]]; then
  install -m 600 "$origen/$credenciales" "privado/custodia/$credenciales"
fi
touch privado/restauracion-inicial.ok
echo 'Restauración inicial comprobada contra el inventario privado de origen.'
