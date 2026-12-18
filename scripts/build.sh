#!/usr/bin/env bash
# Build helper for Embersmith. Usage: scripts/build.sh [gradle task...]
set -euo pipefail

cd "$(dirname "$0")/.."

if [ -z "${JAVA_HOME:-}" ] && [ -d /home/unfayd/toolchains/jdk-21.0.13.1+2 ]; then
    export JAVA_HOME=/home/unfayd/toolchains/jdk-21.0.13.1+2
fi

task="${1:-assembleDebug}"
case "$task" in
    test) ./gradlew :app:testDebugUnitTest ;;
    install) ./gradlew :app:installDebug ;;
    lint) ./gradlew :app:lintDebug ;;
    *) ./gradlew ":app:${task#:app:}" ;;
esac
