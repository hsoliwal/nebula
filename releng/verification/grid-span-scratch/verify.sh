#!/usr/bin/env bash
# SPDX-License-Identifier: EPL-2.0
set -euo pipefail
root="$(cd "$(dirname "${BASH_SOURCE[0]}")/../../.." && pwd)"
source="$root/widgets/grid/org.eclipse.nebula.widgets.grid/src/org/eclipse/nebula/widgets/grid/GridCellSpanManager.java"
test="$root/releng/verification/grid-span-scratch"
out="$(mktemp -d)"
trap 'rm -rf "$out"' EXIT
javac --release 17 -Xlint:all -Werror -d "$out" \
  "$source" "$test/Rectangle.java" "$test/GridSpanPlanProof.java"
javap -c -p -classpath "$out" org.eclipse.nebula.widgets.grid.GridCellSpanManager > "$out/bytecode.txt"
if grep -Fq 'java/util/Iterator' "$out/bytecode.txt"; then
  echo 'FAIL: iterator bytecode remains in cell span lookup' >&2
  exit 1
fi
java -ea -cp "$out" org.eclipse.nebula.widgets.grid.GridSpanPlanProof
