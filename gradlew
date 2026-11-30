#!/bin/sh
APP_HOME=$(CDPATH= cd -- "$(dirname -- "$0")" && pwd -P) || exit 1
# Use the current user's Android Studio SDK when no SDK override is set.
if [ -z "${ANDROID_HOME:-}" ] && [ -z "${ANDROID_SDK_ROOT:-}" ] && [ -n "${HOME:-}" ]; then
    for sdk in "$HOME/Android/Sdk" "$HOME/Library/Android/sdk"; do
        if [ -d "$sdk/platforms" ]; then
            export ANDROID_HOME="$sdk"
            break
        fi
    done
fi
if [ -n "$JAVA_HOME" ]; then JAVA_CMD="$JAVA_HOME/bin/java"; else JAVA_CMD=java; fi
exec "$JAVA_CMD" -classpath "$APP_HOME/gradle/wrapper/gradle-wrapper.jar" org.gradle.wrapper.GradleWrapperMain "$@"
