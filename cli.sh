#!/usr/bin/env bash
# 命令行求解一个实例文件，例如: ./cli.sh examples/06-yard-bay-sample.txt --solver auto --time-ms 3000
set -euo pipefail
ROOT="$(cd "$(dirname "$0")" && pwd)"
cd "$ROOT"
./compile.sh
JAVA_BIN="$(cat build/java-bin.path)"
exec "$JAVA_BIN" -Dexamples.dir="$ROOT/examples" -cp "$ROOT/build/classes" com.ccfb.yard.app.YardCli "$@"
