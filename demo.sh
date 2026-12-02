#!/usr/bin/env bash
# 运行端到端演示（六个手工基准 + 两个随机规模实例对比）。
set -euo pipefail
ROOT="$(cd "$(dirname "$0")" && pwd)"
cd "$ROOT"
./compile.sh
JAVA_BIN="$(cat build/java-bin.path)"
exec "$JAVA_BIN" -Dexamples.dir="$ROOT/examples" -cp "$ROOT/build/classes" com.ccfb.yard.app.Demo "$@"
