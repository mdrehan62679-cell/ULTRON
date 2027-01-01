@echo off
rem ============================================================
rem  ULTRON Laptop Agent - one-click Windows installer
rem  Double-click this file. It needs Python 3.9+ installed.
rem ============================================================
title ULTRON Laptop Agent Setup
echo.
echo  ULTRON Laptop Agent Setup
echo  -------------------------
echo.

where python >nul 2>nul
if errorlevel 1 (
  echo  [X] Python nahi mila. Pehle python.org se Python install karo.
  echo      https://www.python.org/downloads/  ^(checkbox "Add to PATH" tick karna^)
  pause
  exit /b 1
)

echo  [1/3] Agent folder copy ho raha hai...
set "DEST=%USERPROFILE%\ULTRON-Laptop"
if not exist "%DEST%" mkdir "%DEST%"
copy /y "%~dp0ultron_agent.py" "%DEST%" >nul

echo  [2/3] Desktop shortcut bana raha hoon...
powershell -NoProfile -Command ^
  "$s=(New-Object -ComObject WScript.Shell).CreateShortcut([Environment]::GetFolderPath('Desktop')+'\ULTRON Laptop.lnk');" ^
  "$s.TargetPath='cmd.exe';$s.Arguments='/k python \"%DEST%\ultron_agent.py\"';" ^
  "$s.WorkingDirectory='%DEST%';$s.IconLocation='%SystemRoot%\System32\shell32.dll,13';$s.Save()"

echo  [3/3] Starting agent (first run)...
start "ULTRON Laptop Agent" cmd /k python "%DEST%\ultron_agent.py"

echo.
echo  ✅ Done! Desktop par "ULTRON Laptop" shortcut ban gaya.
echo     Agent ki window mein ADDRESS aur TOKEN likha aayega -
echo     dono phone ke ULTRON > V6 Hub ^> Laptop mein daal do.
echo.
echo  Optional .exe banana ho to: "build-exe.bat" double-click karo.
echo.
pause
