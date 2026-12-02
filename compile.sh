#!/usr/bin/env bash
# 编译主代码与自测代码（零外部依赖，仅需 JDK 17+）。
set -euo pipefail
ROOT="$(cd "$(dirname "$0")" && pwd)"
cd "$ROOT"

detect_jdk() {
  if [ -n "${JAVAC:-}" ] && [ -x "$JAVAC" ]; then
    JAVA_BIN="${JAVA_BIN:-$(dirname "$JAVAC")/java}"
    return 0
  fi
  if [ -n "${JAVA_HOME:-}" ] && [ -x "$JAVA_HOME/bin/javac" ]; then
    JAVAC="$JAVA_HOME/bin/javac"
    JAVA_BIN="$JAVA_HOME/bin/java"
    return 0
  fi
  if [ -x /opt/homebrew/opt/openjdk@17/bin/javac ]; then
    JAVAC=/opt/homebrew/opt/openjdk@17/bin/javac
    JAVA_BIN=/opt/homebrew/opt/openjdk@17/bin/java
    return 0
  fi
  if command -v javac >/dev/null 2>&1; then
    JAVAC="$(command -v javac)"
    JAVA_BIN="$(command -v java)"
    return 0
  fi
  echo "ERROR: 未找到 JDK 17+（可设置 JAVA_HOME 或 JAVAC）" >&2
  exit 1
}
detect_jdk

mkdir -p build/classes build/test-classes
printf '%s\n' "$JAVA_BIN" > build/java-bin.path

find src/main/java -name '*.java' | sort > build/main-sources.txt
"$JAVAC" -encoding UTF-8 --release 17 -d build/classes @"$ROOT/build/main-sources.txt"

if [ -d src/test/java ]; then
  find src/test/java -name '*.java' | sort > build/test-sources.txt
  "$JAVAC" -encoding UTF-8 --release 17 -cp build/classes -d build/test-classes @"$ROOT/build/test-sources.txt"
fi

echo "编译完成: build/classes (java: $JAVA_BIN)"
