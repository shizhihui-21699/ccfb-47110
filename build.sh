#!/usr/bin/env bash
# 构建并运行零依赖自测（退出码即测试结果）。
set -euo pipefail
ROOT="$(cd "$(dirname "$0")" && pwd)"
cd "$ROOT"
./compile.sh
JAVA_BIN="$(cat build/java-bin.path)"
"$JAVA_BIN" -Dexamples.dir="$ROOT/examples" \
  -cp "$ROOT/build/classes:$ROOT/build/test-classes" \
  com.ccfb.yard.test.SolverSelfTest
