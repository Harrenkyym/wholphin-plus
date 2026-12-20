#!/usr/bin/env bash
# Wholphin+: huella de lo que se compila = base + commit de cada rama plus/*. Si no cambia, no se
# recompila (y el reloj de 3 días de pruebas no se reinicia).
set -euo pipefail
base="$1"
{ echo "base $base"; git ls-remote "https://github.com/${GITHUB_REPOSITORY}.git" 'refs/heads/plus/*' | sort -k2; } | sha256sum | cut -c1-16
