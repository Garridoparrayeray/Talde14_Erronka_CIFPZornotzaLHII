@echo off
chcp 65001 >nul
setlocal

set "ROOT=%~dp0"
if "%ROOT:~-1%"=="\" set "ROOT_DIR=%ROOT:~0,-1%"
cd /d "%ROOT_DIR%"

echo.
echo ====================================================
echo   BERMEOKO UDALA - INICIAR
echo ====================================================
echo.

echo [1/3] Comprobando Docker Desktop...
docker info >nul 2>&1
if errorlevel 1 (
    echo.
    echo  [ERROR] Docker Desktop no esta en marcha.
    echo  Abre Docker Desktop, espera a que este listo y vuelve a intentarlo.
    echo.
    pause
    exit /b 1
)

echo [2/3] Arrancando base de datos, web y Adminer...
docker compose up -d db web adminer
if errorlevel 1 (
    echo.
    echo  [ERROR] Error al arrancar los contenedores Docker.
    echo.
    pause
    exit /b 1
)

echo [3/3] Esperando a que MariaDB este lista...
set /a COUNT=0
:wait_db
set "DB_HEALTH="
for /f "delims=" %%H in ('docker inspect -f "{{.State.Health.Status}}" erronka_db 2^>nul') do set "DB_HEALTH=%%H"
if /i "%DB_HEALTH%"=="healthy" goto db_ready
set /a COUNT+=1
if %COUNT% GEQ 30 (
    echo.
    echo  [AVISO] erronka_db no esta healthy tras 60s ^(%DB_HEALTH%^).
    echo  Revisa Docker Desktop antes de abrir la aplicacion.
    echo.
    pause
    exit /b 1
)
timeout /t 2 /nobreak >nul
goto wait_db

:db_ready
echo.
echo ====================================================
echo   TODO LISTO!
echo.
echo   Siguiente paso:
echo     - Aplicacion:     gestion\Galdutakoak\Galdutakoak.exe
echo     - Web publica:    Web Bermeo.url  (http://localhost:8000)
echo     - Adminer (BD):   http://localhost:8081
echo                       Server: db ^| User: admin ^| Pass: admin123 ^| DB: erronka_galduak
echo.
echo   Usuarios de la app (password: 1234):
echo     - admin    (Administratzailea)
echo     - langile1 (Langilea)
echo     - ikusle1  (Ikuslea)
echo.
echo   Al terminar: ejecuta Detener.bat
echo ====================================================
echo.
pause
