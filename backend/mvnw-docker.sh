#!/usr/bin/env bash
# Runs Maven on JDK 25 inside Docker, for machines without a local JDK 25.
# Testcontainers talks to the host Docker daemon through the mounted socket.
#   ./mvnw-docker.sh test
#   ./mvnw-docker.sh -Dtest=SchemaMigrationTest test
set -euo pipefail
cd "$(dirname "$0")"

MSYS_NO_PATHCONV=1 docker run --rm \
  -v "$(pwd -W 2>/dev/null || pwd):/app" \
  -v catalog-m2:/root/.m2 \
  -v //var/run/docker.sock:/var/run/docker.sock \
  -e TESTCONTAINERS_HOST_OVERRIDE=host.docker.internal \
  -w /app \
  maven:3.9-eclipse-temurin-25 mvn -B "$@"
