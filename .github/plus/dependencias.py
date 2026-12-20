#!/usr/bin/env python3
"""Wholphin+: revisa las dependencias de una versión nueva de Wholphin frente a la base actual.

Para (exit 1) si: aparece una librería nueva de un grupo que no es de confianza (ni de la lista
GRUPOS_FIABLES ni de librerias-ok.txt); una versión nueva o cambiada tiene un
fallo conocido grave (ALTO o CRÍTICO) en la base pública OSV; o el gradle-wrapper.jar no es el oficial.
Uso: dependencias.py ANTES.txt DESPUES.txt GRADLE_WRAPPER_PROPERTIES GRADLE_WRAPPER_JAR
(ANTES/DESPUES = salida de «gradlew :app:dependencies» y «buildEnvironment»).
"""
import hashlib
import json
import re
import sys
import urllib.request
from pathlib import Path

RE_DEP = re.compile(r"[+\\]--- ([A-Za-z0-9_.\-]+):([A-Za-z0-9_.\-]+):([^\s(]+?)(?: -> ([^\s(]+))?(?:\s|$)")


# Grupos de librerías de quienes ya dependemos y que se aceptan aunque traigan una librería nueva.
GRUPOS_FIABLES = ("androidx.", "com.android.", "com.google.", "org.jetbrains.", "org.jellyfin.",
                  "com.squareup.", "io.coil-kt", "io.ktor", "org.jetbrains.kotlinx", "com.github.damontecres",
                  "dagger", "com.google.dagger", "javax.inject", "org.junit", "junit", "org.robolectric",
                  "io.mockk", "org.slf4j", "com.jakewharton", "org.openapitools", "org.checkerframework",
                  "com.fasterxml.", "net.java.", "org.ow2.", "commons-", "org.apache.", "io.github.peerless2012",
                  "dev.jdtech", "is.xyz", "org.bouncycastle", "org.hamcrest", "org.objenesis", "net.bytebuddy")


def fiable(nombre: str, extra: set[str]) -> bool:
    return nombre.startswith(GRUPOS_FIABLES) or any(nombre.startswith(e) for e in extra)


def leer(ruta: str) -> dict[str, str]:
    deps: dict[str, str] = {}
    for m in RE_DEP.finditer(Path(ruta).read_text(errors="replace")):
        grupo, art, ver, resuelta = m.groups()
        deps[f"{grupo}:{art}"] = resuelta or ver
    return deps


def pedir(url: str, datos: dict | None = None) -> dict:
    req = urllib.request.Request(url, data=json.dumps(datos).encode() if datos else None,
                                 headers={"Content-Type": "application/json"})
    with urllib.request.urlopen(req, timeout=60) as r:
        return json.load(r)


def graves(cambiadas: dict[str, str]) -> list[str]:
    nombres = sorted(cambiadas)
    if not nombres:
        return []
    salida: list[str] = []
    for i in range(0, len(nombres), 500):
        trozo = nombres[i:i + 500]
        res = pedir("https://api.osv.dev/v1/querybatch", {"queries": [
            {"package": {"ecosystem": "Maven", "name": n}, "version": cambiadas[n]} for n in trozo]})
        for n, r in zip(trozo, res.get("results", [])):
            for v in r.get("vulns", []) or []:
                det = pedir(f"https://api.osv.dev/v1/vulns/{v['id']}")
                sev = str((det.get("database_specific") or {}).get("severity", "")).upper()
                if sev in ("HIGH", "CRITICAL"):
                    salida.append(f"{n}:{cambiadas[n]} {v['id']} ({sev})")
    return salida


def wrapper_oficial(props: str, jar: str) -> str | None:
    m = re.search(r"gradle-([0-9][^/]*?)-(?:bin|all)\.zip", Path(props).read_text())
    if not m:
        return "no se sabe la versión de Gradle"
    with urllib.request.urlopen(f"https://services.gradle.org/distributions/gradle-{m.group(1)}-wrapper.jar.sha256",
                                timeout=60) as r:
        oficial = r.read().decode().strip()
    local = hashlib.sha256(Path(jar).read_bytes()).hexdigest()
    return None if local == oficial else f"gradle-wrapper.jar no es el oficial de Gradle {m.group(1)}"


def main() -> int:
    antes, despues, props, jar = sys.argv[1:5]
    ok = Path(__file__).with_name("librerias-ok.txt")
    extra = {l.strip() for l in ok.read_text().splitlines() if l.strip() and not l.startswith("#")} if ok.exists() else set()
    a, d = leer(antes), leer(despues)
    if not a or not d:
        print("::error::No se han podido leer las dependencias")
        return 1
    nuevas = sorted(set(d) - set(a))
    raras = [n for n in nuevas if not fiable(n, extra)]
    cambiadas = {n: v for n, v in d.items() if n in a and a[n] != v}
    fallos = graves({**cambiadas, **{n: d[n] for n in nuevas}})
    wrapper = wrapper_oficial(props, jar)
    informe = ["### Dependencias frente a la base actual",
               f"- Librerías nuevas: {', '.join(nuevas) if nuevas else 'ninguna'}",
               f"- De grupos desconocidos: {', '.join(raras) if raras else 'ninguna'}",
               f"- Versiones cambiadas: {len(cambiadas)}",
               f"- Fallos graves conocidos (OSV): {', '.join(fallos) if fallos else 'ninguno'}",
               f"- Gradle: {wrapper or 'wrapper oficial'}"]
    texto = "\n".join(informe)
    print(texto)
    Path("dependencias.md").write_text(texto + "\n")
    if raras or fallos or wrapper:
        print("::error::La versión nueva de Wholphin trae librerías de grupos desconocidos (si están bien, "
              "añadid su grupo a .github/plus/librerias-ok.txt), fallos graves conocidos o un Gradle raro")
        return 1
    return 0


if __name__ == "__main__":
    sys.exit(main())
