@echo off
setlocal
cd /d "%~dp0.."

py -3 -c "import sys; sys.exit(sys.version_info < (3, 9))" >nul 2>nul
if not errorlevel 1 goto use_py
python -c "import sys; sys.exit(sys.version_info < (3, 9))" >nul 2>nul
if not errorlevel 1 goto use_python
set "CARPOOL_BUNDLED_PYTHON=%USERPROFILE%\.cache\codex-runtimes\codex-primary-runtime\dependencies\python\python.exe"
if exist "%CARPOOL_BUNDLED_PYTHON%" goto use_bundled
echo Install Python 3.9 or newer, then run this file again.
pause
exit /b 1

:use_py
py -3 scripts\shared_carpool_server.py
goto finished

:use_python
python scripts\shared_carpool_server.py
goto finished

:use_bundled
"%CARPOOL_BUNDLED_PYTHON%" scripts\shared_carpool_server.py

:finished
if errorlevel 1 (
    pause
    exit /b 1
)
