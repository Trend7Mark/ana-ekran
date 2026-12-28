# Ana Ekran kurulum betiği (Google TV / Android TV kutuları, Android 9 ve üstü)
#
#   kurulum.ps1 -Ip 192.168.1.50 -Kuru       # hiçbir şeyi değiştirmeden ne yapılacağını yaz
#   kurulum.ps1 -Ip 192.168.1.50             # kur
#   kurulum.ps1 -Ip 192.168.1.50 -Dogrula    # yalnızca kontrol et
#   kurulum.ps1 -Ip 192.168.1.50 -GeriAl     # eski ayarları geri getir ve Ana Ekran'ı kaldır
#
# İsteğe bağlı (yazılmazsa yapılmaz):
#   -EskiAnaEkraniKapat   Google TV ana ekranını kapatır (silmez)
#   -GereksizleriKapat    TV'de işe yaramayan sistem paketlerini kapatır (silmez)
#   -Hizlandir            Animasyonları kısaltır, bazı yayın uygulamalarını arka planda kısıtlar, konumu ve sürekli taramayı kapatır
#   -TvyiKapat            Kutu kapanınca HDMI üzerinden TV'yi de kapatır
#   -ReklamEngelle        Kutunun DNS'ini AdGuard yapar (modeme dokunmaz). Yazılmazsa daha önce bu betikle açılmışsa kapatılır
#
# Hiçbir uygulama silinmez. Değişen ayarların eski değerleri geri-al-<adres>.json dosyasına yazılır.
param(
    [Parameter(Mandatory = $true)][string]$Ip,
    [switch]$Kuru, [switch]$Dogrula, [switch]$GeriAl,
    [switch]$EskiAnaEkraniKapat, [switch]$GereksizleriKapat, [switch]$Hizlandir, [switch]$TvyiKapat, [switch]$ReklamEngelle,
    [switch]$Zorla   # TV olmayan cihazda da kur (deneme için)
)
$ErrorActionPreference = "Continue"
try { [Console]::OutputEncoding = [Text.Encoding]::UTF8 } catch {}
$root = $PSScriptRoot
# Ekrana yazılan her satır, gönderilebilecek rapor dosyasına da gider (adres ve seri numarası gizlenerek)
$raporYolu = Join-Path $root "ana-ekran-rapor.txt"
$script:satirlar = New-Object Collections.Generic.List[string]
$script:tv = $null
function Write-Host {
    param([Parameter(Position = 0)]$Object = "", $ForegroundColor)
    $script:satirlar.Add("$Object")
    if ($ForegroundColor) { Microsoft.PowerShell.Utility\Write-Host $Object -ForegroundColor $ForegroundColor }
    else { Microsoft.PowerShell.Utility\Write-Host $Object }
}
function Bitir([int]$kod) {
    try {
        $is = if ($Kuru) { "deneme" } elseif ($Dogrula) { "kontrol" } elseif ($GeriAl) { "geri alma" } else { "kurulum" }
        $s = @("==== $(Get-Date -Format 'yyyy-MM-dd HH:mm') · $is · sonuç $kod") + $script:satirlar
        if ($script:tv -and (& adb -s $script:tv get-state 2>$null) -eq "device") {
            $s += "-- cihaz"
            foreach ($o in "ro.product.manufacturer", "ro.product.brand", "ro.product.model", "ro.build.version.release", "ro.build.version.sdk",
                "ro.build.version.security_patch", "ro.product.cpu.abi", "ro.sf.lcd_density") { $s += "$o = $(& adb -s $script:tv shell getprop $o)" }
            $s += "ekran = $(& adb -s $script:tv shell wm size)"
            $s += "ev = $((& adb -s $script:tv shell 'cmd package resolve-activity --brief -a android.intent.action.MAIN -c android.intent.category.HOME') -join ' ')"
            $s += "surum = $(((& adb -s $script:tv shell dumpsys package com.anaekran.tv) | Select-String 'versionCode' | Select-Object -First 1))"
            # Çökme varsa yalnızca hata türü ve kod satırı; iletinin içeriği (başlık, adres) alınmaz
            $bizim = $false; $c = @()
            foreach ($l in (& adb -s $script:tv logcat -d -b crash -v raw 2>$null)) {
                if ($l -match '^Process: ([^,\s]+)') { $bizim = $Matches[1] -eq "com.anaekran.tv" }
                elseif ($bizim -and $l -cmatch '^\s*at com\.anaekran\.|^(Caused by: )?([\w$]+\.)+[\w$]*(Exception|Error)') { $c += ($l -creplace '((Exception|Error)[A-Za-z]*):.*', '$1') }
            }
            $c = @($c | Select-Object -Last 40)
            $s += "-- cokme satirlari: $(@($c).Count)"; $s += $c
        }
        $m = ($s -join [Environment]::NewLine) -replace '\d{1,3}(\.\d{1,3}){3}', '<adres>' -replace 'adb-[^\s]+_adb-tls[^\s]*', '<kutu>'
        $m = $m.Replace($env:USERPROFILE, '<klasor>').Replace($root, '<paket>')
        if ($Kuru) { [IO.File]::WriteAllText($raporYolu, $m + [Environment]::NewLine, (New-Object Text.UTF8Encoding $true)) }
        else { [IO.File]::AppendAllText($raporYolu, $m + [Environment]::NewLine, (New-Object Text.UTF8Encoding $true)) }
        if ($kod -ne 0) { Microsoft.PowerShell.Utility\Write-Host "Sorun sürerse şu dosyayı paketi veren kişiye gönderin: ana-ekran-rapor.txt" -ForegroundColor Cyan }
    } catch {}
    exit $kod
}

# Yanıt gelmezse boş yazı döner; boş yanıt hiçbir zaman "evet" sayılmaz
function Sor([string]$soru) { $y = Read-Host $soru; return ("$y").Trim() }

# ---- adb (Google'ın bağlantı aracı) ----
$env:Path = "$(Join-Path $root 'platform-tools');$env:LOCALAPPDATA\Android\Sdk\platform-tools;$env:Path"
if (-not (Get-Command adb -ErrorAction SilentlyContinue)) {
    $adres = "https://dl.google.com/android/repository/platform-tools-latest-windows.zip"
    Write-Host "Kutuya bağlanmak için Google'ın 'platform-tools' aracı gerekiyor (yaklaşık 8 MB, dl.google.com)."
    Write-Host "Yalnızca bu klasöre açılır, bilgisayara kurulmaz. Google'ın lisansı: https://developer.android.com/tools/releases/platform-tools"
    if (@("e", "evet") -notcontains (Sor "İndirilsin mi? (E/H) [H]")) { Write-Host "İndirilmedi. Hiçbir şey değiştirilmedi." -ForegroundColor Yellow; Bitir 1 }
    $zip = Join-Path $root "platform-tools.zip"; $gecici = Join-Path $root "platform-tools-yeni"
    try {
        [Net.ServicePointManager]::SecurityProtocol = [Net.ServicePointManager]::SecurityProtocol -bor [Net.SecurityProtocolType]::Tls12
        $ProgressPreference = "SilentlyContinue"
        Invoke-WebRequest -Uri $adres -OutFile $zip -UseBasicParsing -ErrorAction Stop
        Expand-Archive $zip $gecici -Force -ErrorAction Stop
        $imza = Get-AuthenticodeSignature (Join-Path $gecici "platform-tools\adb.exe")
        if ($imza.Status -ne "Valid" -or $imza.SignerCertificate.Subject -notmatch "O=Google LLC") { throw "imza doğrulanamadı ($($imza.Status))" }
        Move-Item (Join-Path $gecici "platform-tools") (Join-Path $root "platform-tools") -ErrorAction Stop
        Write-Host "  + Araç indirildi" -ForegroundColor Green
    } catch {
        Write-Host "Araç indirilemedi: $($_.Exception.Message)" -ForegroundColor Red
        Write-Host "İnternet bağlantısını kontrol edip yeniden deneyin."
        Bitir 1
    } finally { Remove-Item $zip, $gecici -Recurse -Force -ErrorAction SilentlyContinue }
}
$Ip = $Ip.Trim()
if ($Ip -notmatch '^\d{1,3}(\.\d{1,3}){3}(:\d+)?$' -and $Ip -notmatch '^emulator-\d+$') { Write-Host "Adres anlaşılmadı: $Ip (örnek: 192.168.1.50)" -ForegroundColor Red; Bitir 1 }
$apk = Join-Path $root "AnaEkran.apk"
$pkt = "com.anaekran.tv"
$ev = "$pkt/.RihtimActivity"
$dinleyici = "$pkt/$pkt.MediaListener"
$tus = "$pkt/$pkt.TvKeyService"
# Google'ın ana ekranları: Google TV ve eski Android TV. Başka markanın kendi ana ekranı kapatılmaz (kutunun başka işlerini de yapıyor olabilir)
$eskiEvler = @("com.google.android.apps.tv.launcherx", "com.google.android.tvlauncher")
$kapat = @(
    "com.google.android.syncadapters.calendar", "com.android.adservices.api",
    "com.android.ondevicepersonalization.services", "com.android.federatedcompute.services",
    "com.android.dynsystem", "com.android.healthconnect.controller", "com.android.cameraextensions",
    "com.android.nearby.halfsheet", "com.android.hotspot2.osulogin", "com.google.android.partnersetup",
    "com.android.health.connect.backuprestore", "com.android.wallpaperbackup"
)
# Ana Ekran'ın ekran koruyucusu bu sistem ayarlarını kendisi yönetir; geri alırken eski değerlerine döner
$saklanan = @("system/screen_off_timeout", "secure/sleep_timeout", "secure/attentive_timeout", "global/stay_on_while_plugged_in",
    "secure/screensaver_components", "secure/screensaver_enabled", "secure/screensaver_activate_on_sleep", "secure/screensaver_activate_on_dock",
    "secure/enabled_accessibility_services", "secure/accessibility_enabled")

# -Hizlandir: ayarlar ve arka planda çalışması kısıtlanan uygulamalar (yalnızca kurulu olanlar)
$hizli = [ordered]@{
    "global/window_animation_scale" = "0.5"; "global/transition_animation_scale" = "0.5"; "global/animator_duration_scale" = "0.5"
    "global/wifi_scan_always_enabled" = "0"; "global/ble_scan_always_enabled" = "0"
}
$arkaPlan = @("com.turkcell.ott", "com.dsmart.go.android", "com.amazon.amazonvideo.livingroom", "com.ottplay.ottplay")
$reklamDns = "dns.adguard-dns.com"

$script:hata = 0
function Sh([string]$cmd) {
    # Boş hata satırı PowerShell'de tür adına dönüşüyor; asıl iletiyi gizlemesin
    $o = (& adb -s $tv shell $cmd 2>&1 | ForEach-Object { "$_" } | Where-Object { $_ -ne "System.Management.Automation.RemoteException" } | Out-String).Trim()
    if ($o -match "^error: (device offline|device '.*' not found|no devices)|^adb(\.exe)?: device") {
        Write-Host "Kutuyla bağlantı koptu. Kutu açık ve aynı ağda mı? Betiği yeniden çalıştırabilirsiniz." -ForegroundColor Red
        Bitir 2
    }
    return $o
}
function Yap([string]$ne, [string]$cmd) {
    if ($Kuru) { Write-Host "  [yapılacak] $ne"; return }
    $o = Sh $cmd
    if ($o -match "Unknown permission") { Write-Host "  · $($ne): bu kutuda yok, atlandı"; return }
    if ($o -match "Exception|Error|Failure|not found|Unknown") { Write-Host "  ! $ne -> $(($o -split "`n")[0])" -ForegroundColor Yellow; $script:hata++ }
    else { Write-Host "  + $ne" }
}
function Bak([bool]$iyi, [string]$ne) {
    if ($iyi) { Write-Host "  + $ne" -ForegroundColor Green } else { Write-Host "  - EKSİK: $ne" -ForegroundColor Red; $script:hata++ }
}
function Var([string]$p) { return [bool]((Sh "pm list packages $p") -split "`n" | Where-Object { $_.Trim() -eq "package:$p" }) }
function Kapali([string]$p) { return [bool]((Sh "pm list packages -d $p") -split "`n" | Where-Object { $_.Trim() -eq "package:$p" }) }
function EskiyeDon([string]$ad, [string]$deger) {
    $y = $ad -split '/'
    if ($deger -eq "null" -or $deger -eq "") { Yap "$($y[1]) eski hâline döndü" "settings delete $($y[0]) $($y[1])" }
    else { Yap "$($y[1]) eski hâline döndü" "settings put $($y[0]) $($y[1]) '$deger'" }
}
function KonumYaz([bool]$acik, [string]$ne) {
    if ($sdk -ge 31) { Yap $ne "cmd location set-location-enabled $("$acik".ToLower())" }
    else { Yap $ne "settings put secure location_mode $(if ($acik) { 3 } else { 0 })" }
}
# Ad çözülüp yanıt geliyor mu? Her seferinde başka ad: önbellekteki eski yanıt yanıltmasın
function InternetVar([string]$ad) { return ((Sh "ping -c 1 -W 4 $ad") -match "bytes from") }
function EvKim { return (Sh "cmd package resolve-activity --brief -a android.intent.action.MAIN -c android.intent.category.HOME") }

# ---- Bağlantı ve uygunluk ----
function Durum([string]$a) { return (& adb -s $a get-state 2>&1 | ForEach-Object { "$_" } | Out-String).Trim() }
# Kablosuz hata ayıklamanın kapısı her açılışta değişir; aynı ağdaki duyurudan bulunur
function KablosuzKapi([string]$ip) {
    $o = (& adb mdns services 2>&1 | ForEach-Object { "$_" }) | Where-Object { $_ -match '_adb-tls-connect' -and $_ -match ([regex]::Escape($ip) + ':(\d+)') } | Select-Object -First 1
    if ($o -match ([regex]::Escape($ip) + ':(\d+)')) { return $Matches[0] }
    return $null
}
function Baglan([string]$a) {
    if ($a -match ':') { & adb connect $a 2>&1 | Out-Null }
    $d = Durum $a
    if ($d -match "unauthorized|authorizing") {
        Write-Host "TV'ye bakın: 'hata ayıklamaya izin verilsin mi?' penceresinde 'Her zaman izin ver'i işaretleyip Tamam deyin (60 saniye bekleniyor)." -ForegroundColor Cyan
        for ($i = 0; $i -lt 30 -and $d -ne "device"; $i++) { Start-Sleep 2; $d = Durum $a; if ($i % 5 -eq 4 -and $d -ne "device" -and $a -match ':') { & adb connect $a 2>&1 | Out-Null } }
    }
    return ($d -eq "device")
}
Write-Host "Bağlanılıyor: $Ip"
& adb start-server 2>&1 | Out-Null
$tv = if ($Ip -match '^\d{1,3}(\.\d{1,3}){3}$') { "$($Ip):5555" } else { $Ip }
$oldu = Baglan $tv
if (-not $oldu -and $Ip -notmatch '^emulator') {
    $yalin = ($Ip -split ':')[0]
    $k = KablosuzKapi $yalin
    if ($k -and $k -ne $tv) { $tv = $k; $oldu = Baglan $tv }
    if (-not $oldu) {
        Write-Host ""
        Write-Host "Kutu doğrudan bağlanmadı. Yeni kutular 'Kablosuz hata ayıklama' ve eşleştirme kodu ister:" -ForegroundColor Yellow
        Write-Host "  TV'de: Ayarlar > Sistem > Geliştirici seçenekleri > Kablosuz hata ayıklama > aç > 'Cihazı eşleme koduyla eşle'."
        Write-Host "  O pencere açık kalsın; içindeki kapı (port) ve kod aşağıda sorulacak. Böyle bir seçenek yoksa boş bırakıp Enter'a basın."
        $kapi = (Sor "  Pencerede IP adresinden sonra, ':' işaretinin arkasındaki sayı") -replace '^.*:', ''
        if ($kapi -match '^\d{2,5}$') {
            $kod = (Sor "  6 haneli kod") -replace '\D', ''
            $o = (& adb pair "$($yalin):$kapi" $kod 2>&1 | ForEach-Object { "$_" } | Out-String)
            if ($o -match "Successfully paired") {
                Write-Host "  + Eşleştirildi" -ForegroundColor Green
                for ($i = 0; $i -lt 8 -and -not ($k = KablosuzKapi $yalin); $i++) { Start-Sleep 1 }
                if (-not $k) {
                    $p2 = (Sor "  Kablosuz hata ayıklama sayfasındaki 'IP adresi ve bağlantı noktası'nda ':' arkasındaki sayı") -replace '^.*:', ''
                    if ($p2 -match '^\d{2,5}$') { $k = "$($yalin):$p2" }
                }
                if ($k) { $tv = $k; $oldu = Baglan $tv }
            } else { Write-Host "  ! Eşleştirilemedi. Kod birkaç dakikada değişir; pencereyi kapatıp açın ve yeniden deneyin." -ForegroundColor Yellow }
        }
    }
}
if (-not $oldu) {
    Write-Host "Kutuya bağlanılamadı. Hiçbir şey değiştirilmedi. Şunlara bakın:" -ForegroundColor Red
    Write-Host "  - Kutu açık ve bilgisayarla aynı ağda mı? (misafir ağı olmaz)"
    Write-Host "  - IP adresi doğru mu? (Ayarlar > Ağ ve internet)"
    Write-Host "  - Geliştirici seçeneklerinde hata ayıklama açık mı?"
    Bitir 1
}
$script:tv = $tv
# Kayıt kutunun kendisine bağlı: IP ya da kapı değişse de geri alma çalışsın. Eski paketin kaydı da tanınır.
$kimlik = ((Sh "getprop ro.serialno") -creplace '[^0-9A-Za-z]', ''); if (-not $kimlik) { $kimlik = ($Ip -split ':')[0] -replace '\.', '-' }
$kayitYolu = Join-Path $root "geri-al-$kimlik.json"
$eskiKayit = Join-Path $root ("geri-al-" + ($tv -replace '[^0-9A-Za-z]', '-') + ".json")
if (-not (Test-Path $kayitYolu) -and (Test-Path $eskiKayit)) { $kayitYolu = $eskiKayit }
$sdk = [int](Sh "getprop ro.build.version.sdk")
Write-Host "Cihaz: $(Sh 'getprop ro.product.manufacturer') $(Sh 'getprop ro.product.model')  (Android $(Sh 'getprop ro.build.version.release'))"
if ($sdk -lt 28) { Write-Host "Ana Ekran Android 9 ve üstünde çalışır. Hiçbir şey değiştirilmedi." -ForegroundColor Red; Bitir 1 }
if (-not $Zorla -and (Sh "pm list features") -notmatch "android\.software\.leanback") {
    Write-Host "Bu cihaz Android TV / Google TV değil. Hiçbir şey değiştirilmedi." -ForegroundColor Red; Bitir 1
}

# ---- Yalnızca kontrol ----
if ($Dogrula) {
    $d = Sh "dumpsys package $pkt"
    Bak (Var $pkt) "Ana Ekran kurulu"
    Bak ((EvKim) -match [regex]::Escape($pkt)) "Varsayılan ana ekran: Ana Ekran"
    Bak ((Sh "settings get secure enabled_notification_listeners") -match "MediaListener") "Son izlenenler için bildirim erişimi"
    Bak ((Sh "settings get secure enabled_accessibility_services") -match "TvKeyService") "Kumanda tuşu hizmeti"
    Bak ($d -match "WRITE_SECURE_SETTINGS: granted=true") "Ekran koruyucu izni"
    Bak ($d -match "android.permission.DUMP: granted=true") "Sıcaklık bilgisi izni"
    if ($script:hata -eq 0) { Write-Host "Her şey yerinde." -ForegroundColor Green } else { Write-Host "$($script:hata) eksik var." -ForegroundColor Yellow }
    Bitir $script:hata
}

# ---- Geri alma ----
if ($GeriAl) {
    if (-not (Test-Path $kayitYolu)) { Write-Host "$kayitYolu yok: bu kutu için kayıt bulunamadı, hiçbir şey değiştirilmedi." -ForegroundColor Red; Bitir 1 }
    $k = Get-Content $kayitYolu -Raw -Encoding UTF8 | ConvertFrom-Json
    Write-Host "`nGeri alınıyor"
    foreach ($p in @($k.kapatilan)) { if ($p) { Yap "$p yeniden açıldı" "pm enable $p" } }
    if ($k.ev -and $k.ev -match '/') { Yap "Eski ana ekran seçildi" "cmd package set-home-activity --user 0 $($k.ev)" }
    if ($Kuru) { Write-Host "  [yapılacak] Ana Ekran kaldırılacak (adı, şehri ve son izlenen kayıtları da silinir)" }
    elseif (-not $k.vardi) {
        $o = (& adb -s $tv uninstall $pkt 2>&1 | ForEach-Object { "$_" } | Out-String)
        if ($o -match "Success") { Write-Host "  + Ana Ekran kaldırıldı" } else { Write-Host "  ! Kaldırılamadı: $o" -ForegroundColor Yellow; $script:hata++ }
    } else { Write-Host "  · Ana Ekran bu paketten önce de kuruluydu, kaldırılmadı" }
    foreach ($a in $k.ayarlar.PSObject.Properties) { EskiyeDon $a.Name $a.Value }
    foreach ($p in @($k.kisitlanan)) { if ($p -and (Var $p)) { Yap "$p arka planda yeniden serbest" "cmd appops set $p RUN_ANY_IN_BACKGROUND default" } }
    if ($k.konumKapatildi) { KonumYaz $true "Konum yeniden açıldı" }
    # Sonraki kurulum o günkü ayarları yeniden kaydetsin; bu kayıt yine de silinmez
    if (-not $Kuru -and $script:hata -eq 0) { Move-Item -LiteralPath $kayitYolu (Join-Path $root "geri-alindi-$kimlik.json") -Force }
    if ($script:hata -eq 0) { Write-Host "Geri alma tamam." -ForegroundColor Green } else { Write-Host "Geri alma $($script:hata) uyarıyla bitti." -ForegroundColor Yellow }
    Bitir $script:hata
}

# ---- Kurulum ----
if (-not (Test-Path $apk)) { Write-Host "AnaEkran.apk bu klasörde yok." -ForegroundColor Red; Bitir 1 }
# İlk kurulumdaki kayıt korunur: ikinci çalıştırma "eski" değerlerin üstüne yazmasın
$kayit = $null
if (Test-Path $kayitYolu) { $kayit = Get-Content $kayitYolu -Raw -Encoding UTF8 | ConvertFrom-Json }
else {
    $a = [ordered]@{}
    foreach ($s in $saklanan) { $y = $s -split '/'; $a[$s] = (Sh "settings get $($y[0]) $($y[1])") }
    $kayit = [pscustomobject]@{ vardi = (Var $pkt); ev = ((EvKim) -split "`n")[-1].Trim(); kapatilan = @(); ayarlar = [pscustomobject]$a }
}
function Kaydet { if (-not $Kuru) { $kayit | ConvertTo-Json -Depth 4 | Out-File $kayitYolu -Encoding utf8 } }
function KapatPaket([string]$p) {
    if (-not (Var $p) -or (Kapali $p)) { return }
    if (-not $Kuru) { $kayit.kapatilan = @($kayit.kapatilan) + $p; Kaydet }   # önce kayıt: yarıda kesilse de geri alınabilsin
    Yap "$p kapatıldı (silinmedi)" "pm disable-user --user 0 $p"
}
# Eski paketin kaydında olmayan alanlar
foreach ($a in @(@("kisitlanan", @()), @("konumKapatildi", $false), @("reklam", $false))) {
    if (-not $kayit.PSObject.Properties[$a[0]]) { $kayit | Add-Member -NotePropertyName $a[0] -NotePropertyValue $a[1] }
}
# Ayarı değiştirmeden önce eski değerini kayda ekler
function Degistir([string]$ad, [string]$deger, [string]$ne) {
    $y = $ad -split '/'
    $eski = Sh "settings get $($y[0]) $($y[1])"
    if ($eski -eq $deger) { return }
    if (-not $Kuru -and -not $kayit.ayarlar.PSObject.Properties[$ad]) { $kayit.ayarlar | Add-Member -NotePropertyName $ad -NotePropertyValue $eski; Kaydet }
    Yap $ne "settings put $($y[0]) $($y[1]) $deger"
}
function ReklamKapat {
    foreach ($ad in "global/private_dns_mode", "global/private_dns_specifier") {
        $e = $kayit.ayarlar.PSObject.Properties[$ad]
        if ($e) { EskiyeDon $ad $e.Value; if (-not $Kuru) { $kayit.ayarlar.PSObject.Properties.Remove($ad) } }
    }
    $kayit.reklam = $false; Kaydet
}
Kaydet

Write-Host "`n[1] Ana Ekran"
if ($Kuru) { Write-Host "  [yapılacak] AnaEkran.apk kurulacak" } else {
    $o = (& adb -s $tv install -r $apk 2>&1 | ForEach-Object { "$_" } | Out-String)
    if ($o -match "Success") { Write-Host "  + Ana Ekran kuruldu" } else {
        $neden = switch -Regex ($o) {
            "UPDATE_INCOMPATIBLE" { "Kutuda başka biri tarafından imzalanmış bir Ana Ekran var. Önce onu kaldırın."; break }
            "VERSION_DOWNGRADE" { "Kutudaki sürüm bu paketten daha yeni; kurmaya gerek yok."; break }
            "INSUFFICIENT_STORAGE" { "Kutuda yer kalmamış. Birkaç uygulama kaldırıp yeniden deneyin."; break }
            "OLDER_SDK" { "Kutunun Android sürümü çok eski."; break }
            "USER_RESTRICTED|VERIFICATION|ABORTED" { "Kutu kurulumu engelledi. TV'de çıkan pencereyi onaylayıp yeniden deneyin."; break }
            default { "$o".Trim() }
        }
        Write-Host "  ! Kurulamadı: $neden" -ForegroundColor Red; Bitir 1
    }
}
# -f 32: yeni kurulan, henüz hiç açılmamış uygulamaya da ulaşsın
Yap "Ana ekran düzeni seçildi" "am broadcast -f 32 -n $pkt/.ExportReceiver --es home rihtim"
if (-not $Kuru) { Start-Sleep 2 }

Write-Host "`n[2] İzinler"
Yap "Son izlenenler için bildirim erişimi" "cmd notification allow_listener $dinleyici"
Yap "Ekran koruyucu ayarları" "pm grant $pkt android.permission.WRITE_SECURE_SETTINGS"
Yap "Ekran süresi ayarı" "appops set $pkt WRITE_SETTINGS allow"
Yap "Sıcaklık bilgisi" "pm grant $pkt android.permission.DUMP"
Yap "Bellek bilgisi" "pm grant $pkt android.permission.PACKAGE_USAGE_STATS"
Yap "Bellek bilgisi (kullanım erişimi)" "appops set $pkt GET_USAGE_STATS allow"
Yap "Diğer uygulamalarda yarım kalanlar" "pm grant $pkt android.permission.READ_TV_LISTINGS"
Yap "Kendi güncellemesini kurabilmesi" "appops set $pkt REQUEST_INSTALL_PACKAGES allow"
if ($sdk -ge 33) { Yap "Kumanda hizmetine izin" "appops set $pkt ACCESS_RESTRICTED_SETTINGS allow" }
# Kutudaki öbür erişilebilirlik hizmetleri (ör. ekran okuyucu) korunur
$acik = Sh "settings get secure enabled_accessibility_services"
if ($acik -eq "null") { $acik = "" }
if ($acik -notmatch "TvKeyService") {
    $yeni = (@($acik, $tus) | Where-Object { $_ }) -join ":"
    Yap "Kumanda tuşu hizmeti" "settings put secure enabled_accessibility_services '$yeni'"
}
Yap "Kumanda tuşu hizmeti açık" "settings put secure accessibility_enabled 1"

Write-Host "`n[3] Varsayılan ana ekran"
Yap "Ana Ekran seçildi" "cmd package set-home-activity --user 0 $ev"
if ($EskiAnaEkraniKapat) {
    if ($Kuru) { Write-Host "  [yapılacak] Google TV ana ekranı kapatılacak (silinmez)" }
    elseif ((EvKim) -match [regex]::Escape($pkt)) {
        foreach ($p in $eskiEvler) { KapatPaket $p }
        if ((EvKim) -notmatch [regex]::Escape($pkt)) {
            Write-Host "  ! Ana ekran beklenen gibi değil; Google TV ana ekranı geri açılıyor." -ForegroundColor Red
            foreach ($p in $eskiEvler) { if (Var $p) { Sh "pm enable $p" | Out-Null } }; $script:hata++
        }
    } else { Write-Host "  ! Ana Ekran varsayılan olamadı; Google TV ana ekranı açık bırakıldı." -ForegroundColor Yellow; $script:hata++ }
}
if ($GereksizleriKapat) {
    Write-Host "`n[4] TV'de işe yaramayan sistem paketleri (silinmez)"
    foreach ($p in $kapat) { KapatPaket $p }
}
if ($Hizlandir) {
    Write-Host "`n[5] Hızlandırma ve gizlilik"
    foreach ($a in $hizli.Keys) { Degistir $a $hizli[$a] "$(($a -split '/')[1]) = $($hizli[$a])" }
    foreach ($p in $arkaPlan) {
        if (-not (Var $p) -or (Sh "cmd appops get $p RUN_ANY_IN_BACKGROUND") -match "ignore|deny") { continue }
        if (-not $Kuru) { $kayit.kisitlanan = @(@($kayit.kisitlanan) + $p | Where-Object { $_ }); Kaydet }
        Yap "$p kapalıyken arka planda çalışmayacak" "cmd appops set $p RUN_ANY_IN_BACKGROUND ignore"
    }
    if (@("0", "null", "") -notcontains (Sh "settings get secure location_mode")) {
        if (-not $Kuru) { $kayit.konumKapatildi = $true; Kaydet }
        KonumYaz $false "Konum kapatıldı (hava durumu seçilen şehre göre çalışır)"
    }
}
if ($TvyiKapat) {
    Write-Host "`n[6] Kutu kapanınca TV de kapansın"
    Degistir "global/hdmi_control_send_standby_on_sleep" "to_tv" "Kutu kapanınca TV'ye kapanma komutu gidecek"
}
$dnsAdi = Sh "settings get global private_dns_specifier"
$dnsKipi = Sh "settings get global private_dns_mode"
if ($ReklamEngelle) {
    Write-Host "`n[7] Reklam engelleme (AdGuard DNS, yalnızca bu kutuda)"
    if ($dnsKipi -eq "hostname" -and $dnsAdi -eq $reklamDns) { Write-Host "  · Zaten açık" }
    elseif ($dnsKipi -eq "hostname") { Write-Host "  · Kutuda başka bir özel DNS seçili ($dnsAdi); ona dokunulmadı" -ForegroundColor Yellow }
    elseif ($Kuru) { Write-Host "  [yapılacak] Özel DNS = $reklamDns; internet gelmezse kendiliğinden geri alınır" }
    elseif (-not (InternetVar "www.google.com")) { Write-Host "  ! Kutuda internet denenemedi; reklam engelleme açılmadı." -ForegroundColor Yellow; $script:hata++ }
    else {
        $kayit.reklam = $true; Kaydet
        Degistir "global/private_dns_specifier" $reklamDns "Reklam engelleyen DNS seçildi"
        Degistir "global/private_dns_mode" "hostname" "Özel DNS açıldı"
        $iyi = 0   # iki ayrı ad çözülmeli
        foreach ($ad in "www.wikipedia.org", "www.mozilla.org", "www.trtworld.com", "www.cloudflare.com", "www.debian.org") {
            Start-Sleep 3
            if (InternetVar $ad) { $iyi++; if ($iyi -ge 2) { break } }
        }
        if ($iyi -ge 2) { Write-Host "  + İnternet çalışıyor" }
        else {
            Write-Host "  ! Bu ağda reklam engelleyen DNS çalışmadı; eski hâline döndürülüyor." -ForegroundColor Yellow; $script:hata++
            ReklamKapat
        }
    }
} elseif ($kayit.reklam) {
    Write-Host "`n[7] Reklam engelleme kapatılıyor"
    if ($dnsAdi -eq $reklamDns) { ReklamKapat } elseif (-not $Kuru) { $kayit.reklam = $false; Kaydet }
}
if ($Kuru) { Write-Host "`nHiçbir şey değiştirilmedi."; Bitir 0 }
Sh "am start -n $ev" | Out-Null
if ((EvKim) -notmatch [regex]::Escape($pkt)) { Write-Host "  ! Ev tuşu hâlâ eski ana ekranı açıyor. KUR.bat'ı yeniden çalıştırıp 1'i (önerilen) seçin." -ForegroundColor Yellow; $script:hata++ }
Write-Host ""
if ($script:hata -eq 0) { Write-Host "Kurulum tamam. TV'de adınızı ve şehrinizi seçin." -ForegroundColor Green }
else { Write-Host "Kurulum $($script:hata) uyarıyla bitti; '!' satırlarına bakın." -ForegroundColor Yellow }
Bitir 0
