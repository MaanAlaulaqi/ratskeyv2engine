@echo off
setlocal
set "APP_HOME=%~dp0"
if not defined ANDROID_HOME if not defined ANDROID_SDK_ROOT if defined LOCALAPPDATA (
    if exist "%LOCALAPPDATA%\Android\Sdk\platforms\" set "ANDROID_HOME=%LOCALAPPDATA%\Android\Sdk"
)
if defined JAVA_HOME (set "JAVA_EXE=%JAVA_HOME%\bin\java.exe") else (set "JAVA_EXE=java.exe")
"%JAVA_EXE%" -classpath "%APP_HOME%gradle\wrapper\gradle-wrapper.jar" org.gradle.wrapper.GradleWrapperMain %*
exit /b %ERRORLEVEL%
