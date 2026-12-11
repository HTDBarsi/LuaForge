@echo off
rem LuaCraft command line (Windows). Finds a Java 17+ runtime to run the CLI itself; the CLI then finds or
rem downloads the Java 21 runtime used for the game. Usage: luacraft run <modfolder>
setlocal EnableExtensions
set "LC_ROOT=%~dp0"
if "%LC_ROOT:~-1%"=="\" set "LC_ROOT=%LC_ROOT:~0,-1%"
set "LC_JAVA="

if defined LUACRAFT_JAVA if exist "%LUACRAFT_JAVA%" set "LC_JAVA=%LUACRAFT_JAVA%"
if not defined LC_JAVA if defined JAVA_HOME if exist "%JAVA_HOME%\bin\java.exe" set "LC_JAVA=%JAVA_HOME%\bin\java.exe"
if not defined LC_JAVA call :findonpath
if not defined LC_JAVA if exist "%LOCALAPPDATA%\LuaCraft\bootstrap\jre\bin\java.exe" set "LC_JAVA=%LOCALAPPDATA%\LuaCraft\bootstrap\jre\bin\java.exe"
if not defined LC_JAVA (
  echo No Java runtime found; downloading a private Java 21 runtime ^(Eclipse Temurin^) for LuaCraft...
  powershell -NoProfile -ExecutionPolicy Bypass -File "%LC_ROOT%\luacraft-bootstrap.ps1"
  if exist "%LOCALAPPDATA%\LuaCraft\bootstrap\jre\bin\java.exe" set "LC_JAVA=%LOCALAPPDATA%\LuaCraft\bootstrap\jre\bin\java.exe"
)
if not defined LC_JAVA (
  echo error: could not find or install Java. Install Java 21 from https://adoptium.net/ and retry. 1>&2
  exit /b 1
)

"%LC_JAVA%" -Dfile.encoding=UTF-8 -cp "%LC_ROOT%\lib\*" dev.luacraft.launcher.cli.Main %*
exit /b %ERRORLEVEL%

:findonpath
for /f "delims=" %%J in ('where java 2^>nul') do (
  if not defined LC_JAVA set "LC_JAVA=%%J"
)
exit /b 0
