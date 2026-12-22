"""Punto de corte privado, una sola vez, desde el Compose habitual de Windows."""
from pathlib import Path
import datetime
import hashlib
import os
import shutil
import subprocess
import sys

if sys.platform != "win32":
    sys.exit("Ejecuta desde el entorno Windows de Sistema BBS.")

raiz = Path(__file__).resolve().parents[2]
os.chdir(raiz)
privado = Path(os.environ["LOCALAPPDATA"]) / "BostonBBS"
destino = privado / f'migracion-produccion-{datetime.datetime.now():%Y%m%d-%H%M%S}'
destino.mkdir()
sid = subprocess.check_output(["whoami", "/user", "/fo", "csv", "/nh"], text=True).strip().split(",")[-1].strip('"')
subprocess.run(["icacls", str(destino), "/inheritance:r", "/grant:r", f"*{sid}:(OI)(CI)F"],
               check=True, stdout=subprocess.DEVNULL)
compose = ["docker", "compose", "-f", str(raiz / "compose.yaml")]
bases = ("identidad_boston", "erp_boston_nuevo", "aula_boston")
servicios = ("proxy", "erp-proxy", "api-aula", "api-erp", "identidad", "seaweedfs")
inventario = Path(__file__).with_name("inventario.sql").read_bytes()
postgres = [*compose, "exec", "-T", "postgres"]
s3 = ["docker", "run", "--rm", "--network", "none",
      "--mount", "type=volume,source=boston-aula_s3_data,target=/data,readonly", "alpine:3.22"]

def archivo(nombre, comando, entrada=None):
    with (destino / nombre).open("xb") as salida:
        subprocess.run(comando, input=entrada, stdout=salida, check=True)

disponibles = subprocess.check_output([*compose, "ps", "--status", "running", "--services"], text=True).splitlines()
if not set(servicios + ("postgres",)).issubset(disponibles):
    sys.exit("El origen debe estar operativo antes de la copia.")

subprocess.run(["docker", "volume", "inspect", "boston-aula_s3_data"],
               check=True, stdout=subprocess.DEVNULL)
subprocess.run(["docker", "pull", "alpine:3.22"], check=True, stdout=subprocess.DEVNULL)
try:
    subprocess.run([*compose, "stop", *servicios], check=True, cwd=raiz)
    for base in bases:
        archivo(base + ".dump", [*postgres, "pg_dump", "-U", "boston", "-Fc", "--no-owner", "--no-acl", base])
        with (destino / (base + ".dump")).open("rb") as copia:
            subprocess.run([*postgres, "pg_restore", "-l"], stdin=copia, stdout=subprocess.DEVNULL, check=True)
        archivo(base + ".inventario", [*postgres, "psql", "-XAt", "-U", "boston", "-d", base], inventario)
    archivo("seaweedfs.tar.gz", [*s3, "tar", "-C", "/data", "-czf", "-", "."])
    archivo("seaweedfs.inventario", [*s3, "sh", "-c",
            "cd /data && find . -type f -exec sha256sum {} + | LC_ALL=C sort"])
    custodia = privado / "custodia-estudiantil" / "CREDENCIALES_ESTUDIANTILES_SIAGIE_2026.md"
    if custodia.exists():
        shutil.copyfile(custodia, destino / custodia.name)
finally:
    subprocess.run([*compose, "up", "-d", "--no-build", "--no-recreate", "--wait", "--wait-timeout", "240", *servicios],
                   check=True, cwd=raiz)
archivos = sorted(destino.iterdir())
with (destino / "SHA256SUMS").open("x", encoding="ascii", newline="\n") as manifiesto:
    for ruta in archivos:
        with ruta.open("rb") as entrada:
            manifiesto.write(f"{hashlib.file_digest(entrada,'sha256').hexdigest()}  {ruta.name}\n")
print("Copia privada verificada:", destino)
