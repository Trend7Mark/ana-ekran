@echo off
chcp 65001 >nul
title Ana Ekran - geri alma
setlocal
echo.
echo  Eski ana ekrani ve ayarlari geri getirir, Ana Ekran uygulamasini kaldirir.
echo  Kurulumu yaptiginiz bilgisayarda ve ayni klasorde calistirin.
echo.
if not exist "%~dp0kurulum.ps1" (
  echo  Once zip dosyasini bir klasore cikarin: sag tikla, "Tumunu ayikla".
  echo  Sonra o klasordeki GERI-AL.bat dosyasina cift tiklayin.
  goto son
)
set "IP="
set /p "IP=Kutunun IP adresi: "
if not defined IP goto :eof
powershell -NoProfile -ExecutionPolicy Bypass -File "%~dp0kurulum.ps1" -Ip "%IP%" -GeriAl -Kuru
if errorlevel 1 goto son
echo.
set "C="
set /p "C=Geri alinsin mi? (E/H) [H]: "
if /i not "%C%"=="E" goto :eof
powershell -NoProfile -ExecutionPolicy Bypass -File "%~dp0kurulum.ps1" -Ip "%IP%" -GeriAl
:son
echo.
pause
