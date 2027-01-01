@echo off
rem ============================================================
rem  ULTRON Laptop Agent -> single ULTRON-Laptop.exe builder
rem  Double-click once; afterwards dist\ULTRON-Laptop.exe is a
rem  standalone exe you can copy anywhere (no Python needed).
rem ============================================================
title ULTRON Laptop EXE Builder
echo.
where python >nul 2>nul
if errorlevel 1 (
  echo  [X] Python nahi mila. Pehle Python install karo (python.org, Add to PATH).
  pause & exit /b 1
)
echo  PyInstaller install ho raha hai (one time)...
python -m pip install --quiet pyinstaller || (echo  [X] pip fail & pause & exit /b 1)
echo  EXE ban raha hai (2-4 minute)...
python -m PyInstaller --onefile --name ULTRON-Laptop --console "%~dp0ultron_agent.py"
echo.
echo  ✅ Done:  %~dp0dist\ULTRON-Laptop.exe
echo  Is exe ko double-click karo — address + token print hoga.
echo.
pause
