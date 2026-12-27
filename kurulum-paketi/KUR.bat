@echo off
chcp 65001 >nul
title Ana Ekran kurulumu
setlocal
echo.
echo  Ana Ekran - TV kutusu kurulumu
echo  ------------------------------
echo  Once BENIOKU.txt dosyasindaki adimlari kutuda yapin.
echo.
if not exist "%~dp0kurulum.ps1" (
  echo  Once zip dosyasini bir klasore cikarin: sag tikla, "Tumunu ayikla".
  echo  Sonra o klasordeki KUR.bat dosyasina cift tiklayin.
  goto son
)
set "IP="
set /p "IP=Kutunun IP adresi (ornek 192.168.1.50): "
if not defined IP goto :eof
echo.
echo  Google TV ana ekrani kapatilsin mi? Silinmez, sonra geri acilabilir.
echo  Bazi kutularda Ev tusunun Ana Ekran acmasi icin gerekir. Emin degilseniz H deyin.
set "EK="
set "C="
set /p "C=(E/H) [H]: "
if /i "%C%"=="E" set "EK=-EskiAnaEkraniKapat"
echo.
echo  TV icin gereksiz sistem paketleri de kapatilsin mi? Silinmez. Gerekli degildir.
set "C="
set /p "C=(E/H) [H]: "
if /i "%C%"=="E" set "EK=%EK% -GereksizleriKapat"
echo.
echo  Hizlandirma ve gizlilik ayarlari da yapilsin mi? Gerekli degildir.
echo  Animasyonlar kisalir, bazi yayin uygulamalari arka planda calismaz,
echo  konum ve surekli Wi-Fi/Bluetooth taramasi kapanir.
set "C="
set /p "C=(E/H) [H]: "
if /i "%C%"=="E" set "EK=%EK% -Hizlandir"
echo.
echo  Reklam engelleme acilsin mi? Yalnizca bu kutuda calisir, modeme dokunmaz.
echo  Uygulamalardaki reklamlarin bir kismini keser; YouTube video reklamlarini kesmez.
echo  Internet takilirsa KUR.bat'i yeniden calistirip bu soruya H deyin, kapanir.
set "C="
set /p "C=(E/H) [H]: "
if /i "%C%"=="E" set "EK=%EK% -ReklamEngelle"
echo.
echo  Yapilacaklar (henuz hicbir sey degismiyor):
powershell -NoProfile -ExecutionPolicy Bypass -File "%~dp0kurulum.ps1" -Ip "%IP%" -Kuru %EK%
if errorlevel 1 goto son
echo.
set "C="
set /p "C=Uygulansin mi? (E/H) [H]: "
if /i not "%C%"=="E" goto :eof
powershell -NoProfile -ExecutionPolicy Bypass -File "%~dp0kurulum.ps1" -Ip "%IP%" %EK%
if errorlevel 1 goto son
echo.
echo  Kontrol:
powershell -NoProfile -ExecutionPolicy Bypass -File "%~dp0kurulum.ps1" -Ip "%IP%" -Dogrula
:son
echo.
pause
