# Ana Ekran APK derleyici (Gradle olmadan): aapt2 -> javac -> d8 -> zipalign -> apksigner
# Kullanim:  powershell -ExecutionPolicy Bypass -File build.ps1
$ErrorActionPreference = "Stop"
$root = $PSScriptRoot
$sdk = "$env:LOCALAPPDATA\Android\Sdk"
$bt = "$sdk\build-tools\36.0.0"
$jar = "$sdk\platforms\android-34\android.jar"
$jdk = Get-ChildItem "C:\Program Files\Microsoft" -Directory -Filter "jdk-17*" -ErrorAction SilentlyContinue | Select-Object -First 1
if (-not $jdk) { throw "JDK 17 bulunamadi (C:\Program Files\Microsoft\jdk-17*)" }
if (-not (Test-Path $jar)) { throw "Android SDK platform 34 bulunamadi: $jar" }
$env:JAVA_HOME = $jdk.FullName
$env:Path = "$env:JAVA_HOME\bin;$env:Path"
# Imzalama anahtari depoda yok: kendi anahtarinizi koyun, sifresini ANAEKRAN_SIFRE ortam degiskenine yazin.
$ks = if ($env:ANAEKRAN_ANAHTAR) { $env:ANAEKRAN_ANAHTAR } else { "$root\anaekran.keystore" }
if (-not (Test-Path $ks)) { throw "anaekran.keystore yok: kendi imza anahtarinizi olusturun (README, Kaynaktan derleme)" }

function Check($what) { if ($LASTEXITCODE -ne 0) { throw "$what basarisiz (cikis kodu $LASTEXITCODE)" } }

# Proje yolu uzun; ara dosyalar Windows'un 260 karakter yol sinirina takilmasin diye kisa bir gecici klasorde.
$b = "$env:TEMP\anaekran-build"
if (Test-Path $b) { Remove-Item $b -Recurse -Force }
New-Item -ItemType Directory "$b\classes", "$b\dex" | Out-Null
$vc = [int]((Get-Date) - (Get-Date "2026-01-01")).TotalMinutes

& "$bt\aapt2.exe" compile --dir "$root\res" -o "$b\res.zip"; Check "aapt2 compile"
& "$bt\aapt2.exe" link -I $jar --manifest "$root\AndroidManifest.xml" -o "$b\unsigned.apk" "$b\res.zip" `
    --min-sdk-version 28 --target-sdk-version 34 --version-code $vc --version-name "1.0.$vc"; Check "aapt2 link"

$src = Get-ChildItem "$root\src" -Recurse -Filter *.java | ForEach-Object { $_.FullName }
& javac --release 11 -encoding UTF-8 -nowarn -classpath $jar -d "$b\classes" $src; Check "javac"

$classes = Get-ChildItem "$b\classes" -Recurse -Filter *.class | ForEach-Object { $_.FullName }
& "$bt\d8.bat" --release --min-api 28 --lib $jar --output "$b\dex" $classes; Check "d8"

Push-Location "$b\dex"
try { & "$bt\aapt.exe" add "$b\unsigned.apk" classes.dex | Out-Null; Check "aapt add" }
finally { Pop-Location }

& "$bt\zipalign.exe" -p -f 4 "$b\unsigned.apk" "$b\aligned.apk"; Check "zipalign"

& "$bt\apksigner.bat" sign --ks $ks --ks-pass env:ANAEKRAN_SIFRE --key-pass env:ANAEKRAN_SIFRE `
    --out "$root\AnaEkran.apk" "$b\aligned.apk"; Check "apksigner"

Write-Host "Hazir: $root\AnaEkran.apk (surum kodu $vc)"
