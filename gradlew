#!/bin/sh
#
# Copyright 2015 the original author or authors.
# Licensed under the Apache License, Version 2.0
# Extended with automatic first-run gradle-wrapper.jar bootstrap for source archives.
#

set -eu

APP_HOME=$(cd -P -- "$(dirname -- "$0")" && pwd -P)
APP_BASE_NAME=$(basename -- "$0")

if [ -n "${JAVA_HOME:-}" ]; then
    JAVACMD="$JAVA_HOME/bin/java"
    if [ ! -x "$JAVACMD" ]; then
        echo "ERROR: JAVA_HOME is set to an invalid directory: $JAVA_HOME" >&2
        exit 1
    fi
else
    JAVACMD="java"
    if ! command -v java >/dev/null 2>&1; then
        echo "ERROR: JAVA_HOME is not set and 'java' is not in PATH. Install JDK 25." >&2
        exit 1
    fi
fi

WRAPPER_JAR="$APP_HOME/gradle/wrapper/gradle-wrapper.jar"
if [ ! -f "$WRAPPER_JAR" ]; then
    echo "First run detected: downloading gradle-wrapper.jar..."
    mkdir -p "$APP_HOME/gradle/wrapper"
    URL_1="https://raw.githubusercontent.com/gradle/gradle/v9.9.3/gradle/wrapper/gradle-wrapper.jar"
    URL_2="https://raw.githubusercontent.com/gradle/gradle/dcc5ee0ec88270575344e6afd490f96d96f84ab3/gradle/wrapper/gradle-wrapper.jar"
    URL_3="https://raw.githubusercontent.com/gradle/gradle/master/gradle/wrapper/gradle-wrapper.jar"
    if command -v curl >/dev/null 2>&1; then
        curl -fSL "$URL_1" -o "$WRAPPER_JAR" || curl -fSL "$URL_2" -o "$WRAPPER_JAR" || curl -fSL "$URL_3" -o "$WRAPPER_JAR"
    elif command -v wget >/dev/null 2>&1; then
        wget -qO "$WRAPPER_JAR" "$URL_1" || wget -qO "$WRAPPER_JAR" "$URL_2" || wget -qO "$WRAPPER_JAR" "$URL_3"
    else
        echo "ERROR: Neither curl nor wget found to bootstrap gradle-wrapper.jar." >&2
        exit 1
    fi
fi

CLASSPATH="$WRAPPER_JAR"
exec "$JAVACMD" -Xmx64m -Xms64m ${JAVA_OPTS:-} ${GRADLE_OPTS:-} \
    "-Dorg.gradle.appname=$APP_BASE_NAME" \
    -classpath "$CLASSPATH" \
    org.gradle.wrapper.GradleWrapperMain "$@"
