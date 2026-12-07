@rem
@rem Copyright 2015 the original author or authors.
@rem Licensed under the Apache License, Version 2.0
@rem Extended with automatic first-run gradle-wrapper.jar bootstrap for source archives.
@rem

@if "%DEBUG%"=="" @echo off
@rem ##########################################################################
@rem  Gradle startup script for Windows
@rem ##########################################################################

if "%OS%"=="Windows_NT" setlocal

set DIRNAME=%~dp0
if "%DIRNAME%"=="" set DIRNAME=.
set APP_BASE_NAME=%~n0
set APP_HOME=%DIRNAME%

for %%i in ("%APP_HOME%") do set APP_HOME=%%~fi

set DEFAULT_JVM_OPTS="-Xmx64m" "-Xms64m"

if defined JAVA_HOME goto findJavaFromJavaHome

set JAVA_EXE=java.exe
%JAVA_EXE% -version >NUL 2>&1
if %ERRORLEVEL% equ 0 goto ensureWrapperJar

echo. 1>&2
echo ERROR: JAVA_HOME is not set and no 'java' command could be found in your PATH. 1>&2
echo Please install JDK 25 and set JAVA_HOME to your JDK 25 installation directory. 1>&2
goto fail

:findJavaFromJavaHome
set JAVA_HOME=%JAVA_HOME:"=%
set JAVA_EXE=%JAVA_HOME%/bin/java.exe

if exist "%JAVA_EXE%" goto ensureWrapperJar

echo. 1>&2
echo ERROR: JAVA_HOME is set to an invalid directory: %JAVA_HOME% 1>&2
echo Please set JAVA_HOME to your JDK 25 installation directory. 1>&2
goto fail

:ensureWrapperJar
set WRAPPER_JAR=%APP_HOME%\gradle\wrapper\gradle-wrapper.jar
if exist "%WRAPPER_JAR%" goto execute

echo First run detected: downloading gradle-wrapper.jar...
if not exist "%APP_HOME%\gradle\wrapper" mkdir "%APP_HOME%\gradle\wrapper"

set WRAPPER_URL_1=https://raw.githubusercontent.com/gradle/gradle/v9.9.3/gradle/wrapper/gradle-wrapper.jar
set WRAPPER_URL_2=https://raw.githubusercontent.com/gradle/gradle/dcc5ee0ec88270575344e6afd490f96d96f84ab3/gradle/wrapper/gradle-wrapper.jar
set WRAPPER_URL_3=https://raw.githubusercontent.com/gradle/gradle/master/gradle/wrapper/gradle-wrapper.jar

powershell -NoProfile -ExecutionPolicy Bypass -Command "$urls = @('%WRAPPER_URL_1%', '%WRAPPER_URL_2%', '%WRAPPER_URL_3%'); [Net.ServicePointManager]::SecurityProtocol = [Net.SecurityProtocolType]::Tls12; foreach ($u in $urls) { try { Invoke-WebRequest -UseBasicParsing -Uri $u -OutFile '%WRAPPER_JAR%'; if (Test-Path '%WRAPPER_JAR%') { break } } catch {} }"
if not exist "%WRAPPER_JAR%" (
    where curl.exe >NUL 2>&1
    if %ERRORLEVEL% equ 0 (
        curl.exe -fSL "%WRAPPER_URL_1%" -o "%WRAPPER_JAR%" || curl.exe -fSL "%WRAPPER_URL_2%" -o "%WRAPPER_JAR%" || curl.exe -fSL "%WRAPPER_URL_3%" -o "%WRAPPER_JAR%"
    )
)

if not exist "%WRAPPER_JAR%" (
    echo. 1>&2
    echo ERROR: Could not download gradle-wrapper.jar automatically. 1>&2
    echo Check your internet connection or manually place gradle-wrapper.jar in: 1>&2
    echo   %WRAPPER_JAR% 1>&2
    goto fail
)

:execute
set CLASSPATH=%APP_HOME%\gradle\wrapper\gradle-wrapper.jar

"%JAVA_EXE%" %DEFAULT_JVM_OPTS% %JAVA_OPTS% %GRADLE_OPTS% "-Dorg.gradle.appname=%APP_BASE_NAME%" -classpath "%CLASSPATH%" org.gradle.wrapper.GradleWrapperMain %*

:end
if %ERRORLEVEL% equ 0 goto mainEnd

:fail
set EXIT_CODE=%ERRORLEVEL%
if %EXIT_CODE% equ 0 set EXIT_CODE=1
if not ""=="%GRADLE_EXIT_CONSOLE%" exit %EXIT_CODE%
exit /b %EXIT_CODE%

:mainEnd
if "%OS%"=="Windows_NT" endlocal

:omega
