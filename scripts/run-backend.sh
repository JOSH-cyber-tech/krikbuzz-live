#!/usr/bin/env bash
# Runs one backend against the local services from dev-services.sh. Reads .env if present.
set -euo pipefail
cd "$(dirname "$0")/.."
./scripts/dev-services.sh start >/dev/null
if [ -f .env ]; then set -a; . ./.env; set +a; fi
export JAVA_HOME="${JAVA_HOME:-/opt/homebrew/opt/openjdk@26/libexec/openjdk.jdk/Contents/Home}"
export CORS_ORIGINS="${CORS_ORIGINS:-http://localhost:3000,http://localhost:3100}"
export DATABASE_URL="${DEV_DATABASE_URL:-jdbc:postgresql://localhost:54329/krikbuzz}"
export DATABASE_USER="${DEV_DATABASE_USER:-krik}" REDIS_URL="${DEV_REDIS_URL:-redis://localhost:63799}"
mvn -q -B -f backend/pom.xml package -DskipTests
exec "$JAVA_HOME/bin/java" -jar backend/target/krikbuzz.jar
