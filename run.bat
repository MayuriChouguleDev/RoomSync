@echo off
setlocal
cd /d "%~dp0"
where java >nul 2>&1
if errorlevel 1 (echo Java 21 is required. & pause & exit /b 1)
where python >nul 2>&1
if errorlevel 1 (echo Python 3 is required for machine learning. & pause & exit /b 1)
python run_local.py
pause
