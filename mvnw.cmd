@REM Maven Wrapper startup batch script
@REM Downloaded from: https://github.com/apache/maven-wrapper
@echo off
setlocal

set MAVEN_PROJECTBASEDIR=%~dp0
set MAVEN_CMD_LINE_ARGS=%*

IF EXIST "%MAVEN_PROJECTBASEDIR%\.mvn\wrapper\maven-wrapper.jar" (
    "%JAVA_HOME%\bin\java.exe" -jar "%MAVEN_PROJECTBASEDIR%\.mvn\wrapper\maven-wrapper.jar" %MAVEN_CMD_LINE_ARGS%
) ELSE (
    echo Maven wrapper not found. Using Eclipse embedded Maven...
    echo Please run from Eclipse: Right-click TwoCareApplication.java ^> Run As ^> Java Application
)
