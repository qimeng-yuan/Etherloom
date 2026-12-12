@echo off
setlocal

REM Keep all Gradle caches strictly inside this workspace directory
set "GRADLE_USER_HOME=%~dp0.gradle-home"
if not exist "%GRADLE_USER_HOME%" mkdir "%GRADLE_USER_HOME%"

REM Use workspace/configured JDK 21 if JAVA_HOME is not already set
if not defined JAVA_HOME (
    if exist "D:\JAVA\JAVA 21\bin\java.exe" (
        set "JAVA_HOME=D:\JAVA\JAVA 21"
    )
)
if defined JAVA_HOME (
    set "PATH=%JAVA_HOME%\bin;%PATH%"
)

if exist "%~dp0gradlew.bat" (
    call "%~dp0gradlew.bat" %*
) else if exist "D:\gradle-8.14\bin\gradle.bat" (
    call "D:\gradle-8.14\bin\gradle.bat" %*
) else (
    gradle %*
)
endlocal
