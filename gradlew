#!/usr/bin/env bash
set -euo pipefail

# Resolve project root directory containing gradlew and gradle/wrapper/gradle-wrapper.jar
PRG="$0"
while [ -h "$PRG" ]; do
    ls_out=$(ls -ld "$PRG")
    link=$(expr "$ls_out" : '.*-> \(.*\)$')
    if expr "$link" : '/.*' >/dev/null; then
        PRG="$link"
    else
        PRG="$(dirname "$PRG")/$link"
    fi
done
APP_HOME=$(cd "$(dirname "$PRG")" >/dev/null 2>&1 && pwd -P)

# Prefer a pre-installed gradle binary when available on PATH (e.g. cloud build containers)
if command -v gradle >/dev/null 2>&1; then
    exec gradle "$@"
fi

# Otherwise fall back to the bundled Gradle wrapper JAR using Java
if [ -n "${JAVA_HOME:-}" ] && [ -x "${JAVA_HOME}/bin/java" ]; then
    JAVACMD="${JAVA_HOME}/bin/java"
elif command -v java >/dev/null 2>&1; then
    JAVACMD="java"
else
    echo "ERROR: Neither 'gradle' nor 'java' (or JAVA_HOME) is available in PATH." >&2
    exit 1
fi

WRAPPER_JAR="${APP_HOME}/gradle/wrapper/gradle-wrapper.jar"
if [ ! -f "$WRAPPER_JAR" ]; then
    echo "ERROR: Gradle wrapper JAR not found at $WRAPPER_JAR" >&2
    exit 1
fi

exec "$JAVACMD" ${DEFAULT_JVM_OPTS:-"-Xmx64m" "-Xms64m"} ${GRADLE_OPTS:-} \
    "-Dorg.gradle.appname=$(basename "$0")" \
    -classpath "$WRAPPER_JAR" \
    org.gradle.wrapper.GradleWrapperMain "$@"
