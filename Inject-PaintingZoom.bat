@echo off
setlocal
cd /d "%~dp0"

if not exist "%~dp0PaintingZoom.jar" (
  echo [PaintingZoom] PaintingZoom.jar was not found next to this script.
  echo Please EXTRACT the entire ZIP folder first before running Inject-PaintingZoom.bat!
  powershell -NoProfile -Command "Add-Type -AssemblyName PresentationFramework; [System.Windows.MessageBox]::Show('Please extract the entire ZIP folder first before running PaintingZoom!', 'PaintingZoom', 'OK', 'Warning')" >nul 2>&1
  pause
  exit /b 1
)

start "" javaw -jar "%~dp0PaintingZoom.jar"
endlocal
