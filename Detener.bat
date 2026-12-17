@echo off
chcp 65001 >nul
setlocal

set "ROOT=%~dp0"
if "%ROOT:~-1%"=="\" set "ROOT_DIR=%ROOT:~0,-1%"
cd /d "%ROOT_DIR%"

echo.
echo ====================================================
echo   BERMEOKO UDALA - DETENER
echo ====================================================
echo.
echo Parando contenedores Docker ^(los datos en db_data se conservan^)...
docker compose stop
if errorlevel 1 (
    echo.
    echo  [AVISO] No se pudieron parar los contenedores ^(Docker cerrado o ya parado^).
    echo.
    pause
    exit /b 1
)

echo.
echo Sistema detenido correctamente. Los datos siguen guardados.
echo.
pause
