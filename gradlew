#!/bin/sh
#
# Copyright © 2015-2021 the original authors.
# Gradle wrapper script — permite compilar sin tener Gradle instalado globalmente.
#

APP_NAME="Gradle"
APP_BASE_NAME=$(basename "$0")

# Encontrar el directorio raíz del proyecto
SCRIPT_DIR=$(dirname "$0")
APP_HOME=$(cd "$SCRIPT_DIR" && pwd -P)

CLASSPATH="$APP_HOME/gradle/wrapper/gradle-wrapper.jar"

# Detectar Java
if [ -n "$JAVA_HOME" ]; then
  JAVACMD="$JAVA_HOME/bin/java"
else
  JAVACMD="java"
fi

exec "$JAVACMD" \
  -classpath "$CLASSPATH" \
  org.gradle.wrapper.GradleWrapperMain \
  "$@"
