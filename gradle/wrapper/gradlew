#!/usr/bin/env sh
set -eu

APP_HOME="$(CDPATH="" cd -- "$(dirname -- "$0")" && pwd)"
APP_BASE_NAME="${0##*/}"

find_java() {
    if [ -n "${JAVA_HOME:-}" ]; then
        if [ -x "$JAVA_HOME/bin/java" ]; then
            printf '%s\n' "$JAVA_HOME/bin/java"
            return 0
        fi
    fi
    if command -v java >/dev/null 2>&1; then
        command -v java
        return 0
    fi
    return 1
}

JAVACMD="$(find_java || true)"
if [ -z "$JAVACMD" ]; then
    echo "ERROR: JAVA_HOME is not set and no 'java' command could be found in your PATH." >&2
    exit 1
fi

CLASSPATH="$APP_HOME/gradle/wrapper/gradle-wrapper.jar"
exec "$JAVACMD" ${DEFAULT_JVM_OPTS:-} ${JAVA_OPTS:-} -classpath "$CLASSPATH" org.gradle.wrapper.GradleWrapperMain "$@"
