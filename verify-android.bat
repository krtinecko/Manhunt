@echo off
setlocal

set "studioJava=%ProgramFiles%\Android\Android Studio\jbr"
if exist "%studioJava%\bin\java.exe" set "JAVA_HOME=%studioJava%"
if not defined JAVA_HOME (
    echo Set JAVA_HOME to a JDK 25 installation or Android Studio's jbr directory. 1>&2
    exit /b 1
)

pushd "%~dp0" || exit /b 1
call gradlew.bat :app:assembleDebug :app:testDebugUnitTest :app:lintDebug %*
set "gradleExitCode=%ERRORLEVEL%"
popd
exit /b %gradleExitCode%
