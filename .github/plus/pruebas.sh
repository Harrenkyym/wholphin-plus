#!/usr/bin/env bash
# Wholphin+: pasa las pruebas de Wholphin y deja en $1 la lista de las que fallan (una por línea).
# No para por sí mismo: quien lo llama decide (plus.yml lo apunta; wholphin-nueva.yml para si la versión
# nueva rompe alguna prueba que con la base actual pasaba).
set -uo pipefail
salida="$1"
rm -rf app/build/test-results
./gradlew --no-daemon --continue testDefaultDebugUnitTest || true
python3 - "$salida" <<'PY'
import glob, sys, xml.etree.ElementTree as ET
fallan, total = [], 0
for f in glob.glob("app/build/test-results/**/*.xml", recursive=True):
    for c in ET.parse(f).getroot().iter("testcase"):
        total += 1
        if c.find("failure") is not None or c.find("error") is not None:
            fallan.append(f"{c.get('classname')} > {c.get('name')}")
open(sys.argv[1], "w").write("".join(sorted(set(f"{x}\n" for x in fallan))))
print(f"Pruebas: {total}, fallan {len(set(fallan))}")
if total == 0:
    print("::error::No se ha ejecutado ninguna prueba")
    sys.exit(1)
PY
