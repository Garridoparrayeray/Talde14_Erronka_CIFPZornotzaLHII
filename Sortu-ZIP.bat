@echo off
chcp 65001 >nul
setlocal

REM ====================================================
REM  GALDUTAKOAK - Banaketa-ZIPa sortu (Windows 10/11)
REM
REM  Proiektuaren karpetaren ondoan sortzen du:
REM    ..\Galdutakoak.zip
REM  Barruan "Galdutakoak\" karpeta, .git eta konpilazio-
REM  fitxategirik gabe. Abiarazte-gida.pdf barne dago.
REM
REM  Gomendioa: exekutatu lehenik java-app\build-windows.bat
REM  .exe-a ZIPean sartzeko (gestion\Galdutakoak).
REM ====================================================

cd /d "%~dp0"
set "STAGE=%TEMP%\galdutakoak_zip"
set "ZIPA=%~dp0..\Galdutakoak.zip"

echo.
echo ====================================================
echo   GALDUTAKOAK - ZIPa sortu
echo ====================================================
echo.

if exist "gestion\Galdutakoak\Galdutakoak.exe" goto exe_ok
echo  [OHARRA] Ez dago gestion\Galdutakoak\Galdutakoak.exe
echo  ZIPak ez du .exe-rik eramango ^(B bidea bakarrik^).
echo  .exe-a sortzeko: java-app\build-windows.bat
echo.
choice /c BE /m " Jarraitu .exe gabe? [B=Bai, E=Ez]"
if errorlevel 2 exit /b 1
:exe_ok

echo [1/3] Fitxategiak prestatzen...
if exist "%STAGE%" rmdir /s /q "%STAGE%"
robocopy "%~dp0." "%STAGE%\Galdutakoak" /E ^
  /XD .git .idea .vscode target installer logs artikulu_irudiak db_data ^
  /XF *.lnk store.dat artikuluak.xml *.log Galdutakoak.zip ^
  /NFL /NDL /NJH /NJS /NP >nul
if errorlevel 8 (
    echo  [ERROREA] robocopy-k huts egin du.
    pause
    exit /b 1
)

echo [2/3] ZIPa konprimatzen...
if exist "%ZIPA%" del /q "%ZIPA%"
tar -a -c -f "%ZIPA%" -C "%STAGE%" Galdutakoak >nul 2>&1
if errorlevel 1 (
    powershell -NoProfile -Command "Compress-Archive -Path '%STAGE%\Galdutakoak' -DestinationPath '%ZIPA%' -Force"
)
if not exist "%ZIPA%" (
    echo  [ERROREA] Ezin izan da ZIPa sortu.
    pause
    exit /b 1
)

echo [3/3] Aldi baterako fitxategiak ezabatzen...
rmdir /s /q "%STAGE%"

echo.
echo ====================================================
echo   PRESTATUTA!
echo.
for %%Z in ("%ZIPA%") do echo   %%~fZ
echo.
echo   Bidali ZIP hau. Hartzaileak Abiarazte-gida.pdf
echo   irakurri behar du lehenik.
echo ====================================================
echo.
pause
