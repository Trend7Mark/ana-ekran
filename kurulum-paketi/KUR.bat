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
echo  Nasil kurulsun?
echo    1 = Onerilen: Google TV ana ekrani ve gereksiz sistem paketleri kapanir,
echo        hizlandirma ve gizlilik ayarlari yapilir, kutu kapaninca TV de kapanir.
echo    2 = Yalnizca ana ekran: kutunun obur ayarlarina dokunulmaz.
echo    3 = Kendim seceyim: her biri tek tek sorulur.
echo  Hicbir uygulama silinmez. GERI-AL.bat hepsini eski haline dondurur.
set "EK="
set "C="
set /p "C=(1/2/3) [1]: "
if "%C%"=="2" goto reklam
if "%C%"=="3" goto sor
if not defined C set "C=1"
if "%C%"=="1" goto onerilen
echo  Anlasilmadi. KUR.bat dosyasini yeniden calistirip 1, 2 ya da 3 yazin.
goto son

:onerilen
set "EK=-EskiAnaEkraniKapat -GereksizleriKapat -Hizlandir -TvyiKapat"
goto reklam

:sor
echo.
echo  Google TV ana ekrani kapatilsin mi? Silinmez, sonra geri acilabilir.
echo  Bazi kutularda Ev tusunun Ana Ekran acmasi icin gerekir.
set "C="
set /p "C=(E/H) [H]: "
if /i "%C%"=="E" set "EK=%EK% -EskiAnaEkraniKapat"
echo.
echo  TV icin gereksiz sistem paketleri de kapatilsin mi? Silinmez.
set "C="
set /p "C=(E/H) [H]: "
if /i "%C%"=="E" set "EK=%EK% -GereksizleriKapat"
echo.
echo  Hizlandirma ve gizlilik ayarlari da yapilsin mi?
echo  Animasyonlar kisalir, bazi yayin uygulamalari arka planda calismaz,
echo  konum ve surekli Wi-Fi/Bluetooth taramasi kapanir.
set "C="
set /p "C=(E/H) [H]: "
if /i "%C%"=="E" set "EK=%EK% -Hizlandir"
echo.
echo  Kutu kapaninca TV de kapansin mi? Destekleyen TV'lerde calisir.
set "C="
set /p "C=(E/H) [H]: "
if /i "%C%"=="E" set "EK=%EK% -TvyiKapat"

:reklam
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
