@echo off
setlocal
cd /d "%~dp0"

if exist "build" rmdir /S /Q "build"
mkdir "build\classes"

javac -encoding UTF-8 --release 25 -d "build\classes" "src\paintzoom\PaintZoomHook.java" "src\paintzoom\PaintZoomCore.java" "src\paintzoom\PaintZoomAgent.java" "src\paintzoom\Main.java"
if errorlevel 1 (
  echo COMPILE FAILED.
  exit /b 1
)

(
  echo Manifest-Version: 1.0
  echo Main-Class: paintzoom.Main
  echo Agent-Class: paintzoom.PaintZoomAgent
  echo Can-Retransform-Classes: true
  echo.
) > "build\MANIFEST.MF"

jar cfm "PaintingZoom.jar" "build\MANIFEST.MF" -C "build\classes" .
if errorlevel 1 (
  echo JAR FAILED.
  exit /b 1
)

echo Built %cd%\PaintingZoom.jar successfully.
endlocal
