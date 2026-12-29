#!/usr/bin/env bash
set -Eeuo pipefail
umask 077
cd /opt/sistema-bbs
[[ $EUID == 0 && $# == 2 && ($1 == yes || $1 == no) && $2 =~ ^[0-9a-f]{40}$ ]] || exit 1
permitir_migraciones=$1
commit=$2
exec 8>privado/operacion.lock
flock -n 8
compose=(docker compose --env-file privado/sistema.env)
trabajo=$(mktemp -d privado/despliegue.XXXXXXXX)
contenedor=
limpiar() {
  if [[ -n "$contenedor" ]]; then docker rm "$contenedor" >/dev/null; fi
  rm -rf -- "$trabajo"
}
trap limpiar EXIT
cp version.env "$trabajo/anterior.env"
cp version.env "$trabajo/propuesta.env"

declare -A vars=( [identidad]=IDENTIDAD_IMAGE [api-erp]=ERP_API_IMAGE [api-aula]=AULA_API_IMAGE [frontend]=AULA_WEB_IMAGE [erp-web]=ERP_WEB_IMAGE )
declare -A db=( [identidad]=identidad_boston [api-erp]=erp_boston_nuevo [api-aula]=aula_boston )
declare -A etiquetas=( [identidad]=IDENTIDAD_COMMIT [api-erp]=ERP_API_COMMIT [api-aula]=AULA_API_COMMIT [frontend]=AULA_WEB_COMMIT [erp-web]=ERP_WEB_COMMIT )
declare -A vistos
elegidos=()
migracion=no
huella() {
  "${compose[@]}" --env-file version.env exec -T postgres psql -XAt -v ON_ERROR_STOP=1 -U boston -d "$1" \
    -c 'SELECT installed_rank,version,script,checksum,success FROM flyway_schema_history ORDER BY installed_rank'
}
# Aísla el manifiesto de los comandos Docker y Compose que también pueden leer stdin.
exec 3<&0
while IFS=' ' read -r servicio digest extra <&3; do
  case "$servicio" in identidad|api-erp|api-aula|frontend|erp-web) ;; *) exit 1;; esac
  [[ ! -v "vistos[$servicio]" && $digest =~ ^sha256:[0-9a-f]{64}$ && -z $extra ]] || exit 1
  vistos[$servicio]=1
  imagen="ghcr.io/cuevabenjamin-dev/boston-aula-virtual-$servicio@$digest"
  docker pull "$imagen" >/dev/null
  propuestas="${vars[$servicio]}=$imagen"
  sed -i "/^${vars[$servicio]}=/d; /^${etiquetas[$servicio]}=/d" "$trabajo/propuesta.env"
  printf '%s\n%s=%s\n' "$propuestas" "${etiquetas[$servicio]}" "$commit" >> "$trabajo/propuesta.env"
  elegidos+=("$servicio")
  if [[ -v "db[$servicio]" ]]; then
    huella "${db[$servicio]}" > "$trabajo/$servicio.flyway"
    contenedor=$(docker create "$imagen")
    docker cp "$contenedor:/app/app.jar" "$trabajo/app.jar"
    docker rm "$contenedor" >/dev/null
    contenedor=
    python3 - "$trabajo/app.jar" "$trabajo/$servicio.flyway" > "$trabajo/$servicio.pendientes" <<'PY'
from pathlib import Path
import re, sys, zipfile

previous = {line.split("|")[2] for line in Path(sys.argv[2]).read_text().splitlines() if line}
with zipfile.ZipFile(sys.argv[1]) as jar:
    current = {name.rsplit("/", 1)[-1] for name in jar.namelist()
               if re.fullmatch(r"BOOT-INF/classes/db/migration/V[^/]+__[^/]+[.]sql", name)}
if not current or (previous - current):
    sys.exit("El artefacto omite migraciones versionadas aplicadas")
print("\n".join(sorted(current - previous)), end="")
PY
    if [[ -s "$trabajo/$servicio.pendientes" ]]; then
      migracion=yes
      printf '%s tiene migraciones nuevas:\n' "$servicio"
      cat "$trabajo/$servicio.pendientes"
      printf '\n'
    fi
  fi
done </dev/null
exec 3<&-
(( ${#elegidos[@]} ))
printf 'Componentes del manifiesto: %s\n' "${elegidos[*]}"
"${compose[@]}" --env-file "$trabajo/propuesta.env" config --quiet
if [[ $migracion == yes ]]; then
  [[ $permitir_migraciones == yes ]] || { echo 'Autoriza las migraciones para continuar.'; exit 1; }
  ./respaldar.sh --bloqueo-heredado --conservar-anteriores
fi
mkdir -p privado/versiones
cp "$trabajo/anterior.env" "privado/versiones/$(date -u +%Y%m%dT%H%M%SZ).env"
cp "$trabajo/propuesta.env" version.env.nueva
mv version.env.nueva version.env
if "${compose[@]}" --env-file version.env up -d --wait --wait-timeout 240 --no-deps "${elegidos[@]}" && ./salud.sh; then
  printf 'Despliegue validado: %s\n' "$commit"
  exit 0
fi
for servicio in "${elegidos[@]}"; do
  if [[ -v "db[$servicio]" ]] && ! huella "${db[$servicio]}" | cmp -s "$trabajo/$servicio.flyway" -; then
    "${compose[@]}" --env-file version.env stop "${elegidos[@]}" >/dev/null
    echo 'Cambió el esquema o no puede comprobarse. Servicios seleccionados detenidos para recuperación controlada.'
    exit 1
  fi
done
cp "$trabajo/anterior.env" version.env.nueva
mv version.env.nueva version.env
"${compose[@]}" --env-file version.env up -d --wait --wait-timeout 240 --no-deps "${elegidos[@]}"
./salud.sh
echo 'Falló la actualización. Se restauraron las imágenes anteriores.'
exit 1
