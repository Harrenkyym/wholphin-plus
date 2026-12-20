#!/usr/bin/env bash
# Wholphin+: deja en la rama «integracion» la base de Wholphin ($1, un commit de upstream) más todas
# las ramas plus/* del repo. Si una rama no fusiona, PARA (exit 1): nunca sale una versión a medias.
set -euo pipefail
base="$1"
git config user.name "wholphin-plus-ci"
git config user.email "wholphin-plus-ci@users.noreply.github.com"
git remote get-url upstream >/dev/null 2>&1 || git remote add upstream https://github.com/damontecres/Wholphin.git
# Todas las etiquetas de upstream: versionCode = número de etiquetas, no puede bajar.
git fetch --force --tags upstream main
git fetch upstream "$base"
git fetch origin '+refs/heads/plus/*:refs/remotes/origin/plus/*'
git checkout -q -B integracion "$base"
: > merged.txt
fallo=0
for b in $(git for-each-ref --format='%(refname:short)' 'refs/remotes/origin/plus/*'); do
  if git merge -q --no-edit --no-ff "$b"; then
    echo "$b" >> merged.txt
  else
    git merge --abort
    echo "::error::La rama $b no fusiona sobre la base $base"
    fallo=1
  fi
done
echo "Fusionadas:"; cat merged.txt
[ "$fallo" = 0 ]
grep -qx 'origin/plus/marca' merged.txt
