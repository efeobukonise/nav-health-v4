#!/usr/bin/env bash
# Builds and starts Nav Health. Needs Java 17 or newer (JDK, not just JRE).
set -e
cd "$(dirname "$0")"
rm -rf out && mkdir -p out
javac -encoding UTF-8 -d out $(find src/main/java -name "*.java")
cp -r src/main/resources/* out/
echo "Open http://localhost:${PORT:-8080} in your browser."
java -cp out com.nav.health.App
