@echo off
title Social Media Control Center Dashboard Launcher
echo =======================================================
echo   SOCIAL MEDIA AUTOMATION CONTROL CENTER LAUNCHER
echo =======================================================
echo.

cd "%~dp0\automation-dashboard"

echo [*] Checking and installing Python dependencies...
python -m pip install -r requirements.txt
if %ERRORLEVEL% neq 0 (
    echo [ERROR] Failed to install dependencies. Make sure Python is in your PATH.
    pause
    exit /b 1
)

echo [*] Opening Dashboard in browser...
start http://127.0.0.1:8000

echo [*] Starting FastAPI Backend server...
python app.py
if %ERRORLEVEL% neq 0 (
    echo [ERROR] Server crashed or closed.
    pause
)
