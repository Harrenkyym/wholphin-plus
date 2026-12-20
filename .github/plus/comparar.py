#!/usr/bin/env python3
"""Wholphin+: compara el APK nuevo con el que tienen hoy las teles (canal estable).

Para (exit 1) si el nuevo pide un permiso de Android que el estable no tenía, o lleva una dirección
web (dominio) que el estable no llevaba, salvo que esté en permisos-ok.txt / dominios-ok.txt.
Uso: comparar.py ESTABLE.apk NUEVO.apk AAPT2 DIR_LISTAS
"""
import re
import subprocess
import sys
import zipfile
from pathlib import Path

RE_URL = re.compile(rb"https?://([A-Za-z0-9](?:[A-Za-z0-9-]{0,62}[A-Za-z0-9])?(?:\.[A-Za-z0-9](?:[A-Za-z0-9-]{0,62}[A-Za-z0-9])?)+)")


def permisos(aapt2: str, apk: str) -> set[str]:
    salida = subprocess.run([aapt2, "dump", "permissions", apk], check=True, capture_output=True, text=True).stdout
    return set(re.findall(r"uses-permission(?:-sdk-23)?: name='([^']+)'", salida))


def dominios(apk: str) -> set[str]:
    hosts: set[str] = set()
    with zipfile.ZipFile(apk) as z:
        for n in z.namelist():
            if n.endswith(".dex") or n == "resources.arsc" or n.startswith("assets/"):
                for m in RE_URL.finditer(z.read(n)):
                    hosts.add(m.group(1).decode().lower())
    return hosts


def lista(ruta: Path) -> set[str]:
    if not ruta.exists():
        return set()
    return {l.strip().lower() for l in ruta.read_text().splitlines() if l.strip() and not l.startswith("#")}


def main() -> int:
    estable, nuevo, aapt2, dir_listas = sys.argv[1:5]
    d = Path(dir_listas)
    p_nuevos = sorted(permisos(aapt2, nuevo) - permisos(aapt2, estable) - lista(d / "permisos-ok.txt"))
    d_nuevos = sorted(dominios(nuevo) - dominios(estable) - lista(d / "dominios-ok.txt"))
    informe = ["### Comparación con el APK estable"]
    informe.append("- Permisos nuevos: " + (", ".join(p_nuevos) if p_nuevos else "ninguno"))
    informe.append("- Direcciones nuevas: " + (", ".join(d_nuevos) if d_nuevos else "ninguna"))
    texto = "\n".join(informe)
    print(texto)
    Path("comparacion.md").write_text(texto + "\n")
    if p_nuevos or d_nuevos:
        print("::error::El APK nuevo pide permisos o lleva direcciones que el estable no tenía. Si están bien, "
              "añadidlos a .github/plus/permisos-ok.txt o dominios-ok.txt en plus/marca.")
        return 1
    return 0


if __name__ == "__main__":
    sys.exit(main())
