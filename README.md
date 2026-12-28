# Ana Ekran

Google TV ve Android TV kutuları için Türkçe, sade bir ana ekran. Reklam ve öneri şeridi yok.

> **Deneme sürümü.** Yalnızca Skyworth 4K Google TV Box'ta kullanılıyor. Başka markalarda henüz denenmedi.
> 1.0.521237 sürümünün kurulumu ve geri alınması sanal bir Android cihazda baştan sona denendi, başka marka bir kutuda henüz denenmedi.

![Şehir seçimi](resimler/ilk-acilis-sehir.png)

## Neler var?

- **Devam et:** YouTube ve Prime Video'da son izlediklerin; destekleyen öbür uygulamalarda yarım kalanlar.
- **Şu an TV'de:** kanallar ve yayın akışı. TV+ uygulaması kuruluysa görünür, izlemek için TV+ üyeliği gerekir.
- **Hava durumu:** 81 il için, uyarılarla birlikte.
- **Ekran koruyucu:** hava manzarası, gece saati ya da son izlenen.
- **Kumanda tuşları:** YouTube, Netflix gibi tuşlara istediğin uygulamayı atama.
- **Çocuk kilidi**, uyku zamanlayıcısı, bağlantı durumu ve temalar.

## Neler gerekli?

- Android 9 ya da üstü bir **Google TV / Android TV** kutusu
- Aynı ağa bağlı bir **Windows bilgisayar** (yalnızca kurulum için)
- Yaklaşık 10 dakika

Telefon, tablet ve Android TV olmayan kutularda kurulum kendiliğinden durur, hiçbir şeyi değiştirmez.

## Kurulum

### 1. Paketi indir

**[AnaEkran-Kurulum.zip dosyasını indir](https://github.com/Trend7Mark/ana-ekran/raw/main/indir/AnaEkran-Kurulum.zip)** (sürüm 1.0.521237).
Sonra sağ tıkla, **Tümünü ayıkla** de. Yeşil **Code > Download ZIP** düğmesi kurulum için değildir.

Windows indirirken ya da KUR.bat'ı açarken uyarabilir, çünkü paket tanınmış bir yayıncının imzasını taşımaz. Dosyayı bu sayfadan indirdiysen
**Ek bilgi > Yine de çalıştır** diyebilirsin. Emin olmak istersen dosyanın SHA-256 değeri:
`233e0900cdd78325d86644c2840d863a8a1b2e5e438e543ce60e9c4512c0a589`

### 2. Kutuyu hazırla

1. **Ayarlar > Sistem > Hakkında** sayfasında **Android TV OS derlemesi** satırına 7 kez bas.
2. **Ayarlar > Sistem > Geliştirici seçenekleri** içinde **USB hata ayıklama**yı aç. Varsa **Ağ üzerinden hata ayıklama**yı da aç.
3. **Ayarlar > Ağ ve internet** içinde bağlı ağı seç, IP adresini not al (örnek: 192.168.1.50).

Menü adları kutunun markasına göre biraz değişebilir.

### 3. Bilgisayardan kur

1. Ayıkladığın klasörde **KUR.bat**'a çift tıkla, IP adresini yaz.
2. Google'ın bağlantı aracı yoksa indirmek için izin ister, **E** de.
3. TV'de izin penceresi çıkarsa **Her zaman izin ver**'i işaretle, **Tamam** de.
4. Soruları yanıtla. Önce yapılacaklar listelenir; sen onaylamadan hiçbir şey değişmez.

**Nasıl kurulsun?**

| Seçenek | Ne yapar? |
|---|---|
| **1. Önerilen** (Enter) | Ana Ekran'ı kurar ve aşağıdaki dört ayarı da yapar |
| **2. Yalnızca ana ekran** | Kutunun öbür ayarlarına dokunmaz |
| **3. Kendim seçeyim** | Dört ayarı tek tek sorar |

Önerilen kurulumdaki ayarlar:

- **Google TV ana ekranı kapanır**, reklam ve öneri şeritleri onunla gider.
- **Gereksiz sistem paketleri kapanır.** Kutunda olmayanlar atlanır.
- **Hızlandırma ve gizlilik:** animasyonlar kısalır; bazı yayın uygulamalarının arka planda çalışması, konum ve sürekli
  Wi-Fi/Bluetooth taraması kapanır.
- **Kutu kapanınca TV de kapanır** (destekleyen TV'lerde).

Hiçbir uygulama silinmez, hepsi `GERI-AL.bat` ile geri alınır.

Ardından **reklam engelleme** ayrıca sorulur. Kararsızsan **H** de; ayrıntısı aşağıda.

### 4. TV'de bitir

Adını yaz, şehrini seç. Hepsi bu. Sonra kutudan hata ayıklamayı kapatabilirsin.

![Ad sorusu](resimler/ilk-acilis-ad.png)

## Reklam engelleme hakkında

- Uygulamalardaki reklamların bir kısmını keser. **YouTube'un video reklamlarını ve kanalların yayın içi reklamlarını kesmez.**
- Kutunun açtığı adreslerin adları AdGuard'a sorulur.
- Bazı kutularda uzun uykudan sonra internetin geç gelmesine yol açabilir. Olursa KUR.bat'ı yeniden çalıştırıp bu soruya **H** de.

## Sorun olursa

| Sorun | Çözüm |
|---|---|
| Kutuya bağlanılamadı | Kutu açık mı, bilgisayarla aynı ağda mı, IP doğru mu? Misafir ağı çalışmaz. |
| Eşleştirme kodu istiyor | Geliştirici seçenekleri > **Kablosuz hata ayıklama** > **Cihazı eşleme koduyla eşle**. Betik kodu nereye yazacağını söyler. |
| Ev tuşu eski ekranı açıyor | KUR.bat'ı yeniden çalıştır, **1**'i seç. |
| Reklam engellemeden sonra internet yok | KUR.bat'ı yeniden çalıştır, o soruya **H** de. Ya da kutuda **Ayarlar > Ağ ve internet > Özel DNS > Otomatik**. |

Çözülmezse [sorun bildir](../../issues). Paket klasöründeki `ana-ekran-rapor.txt` işe yarar: kutunun modeli, Android sürümü ve kurulum
adımları vardır; adın, izlediklerin ve IP adresin yazılmaz. **Herkese açık bir sayfaya koyacağın için önce sen de oku.**

## Geri alma

Yalnızca eski ana ekrana dönmek için bilgisayar gerekmez: Ana Ekran › Ayarlar › Ana ekran › **Eski ana ekrana dön**.

Her şeyi geri almak için **GERI-AL.bat**'a çift tıkla. Kurulumu yaptığın bilgisayarda ve aynı klasörde çalıştır; eski ayarların kaydı oradadır.
Eski ana ekran ve ayarlar geri gelir, Ana Ekran kaldırılır.

## Gizlilik

- Hesap açtırmaz. Reklam ve kullanım takibi yoktur.
- Adın ve izleme kayıtların kutuda kalır.
- Şu bilgileri internetten alır: hava durumu (Meteoroloji, olmazsa Open-Meteo), yayın akışı (TV+), video kapakları (YouTube). Bu siteler
  her internet isteğinde olduğu gibi evinin IP adresini görür.
- İstediği izinlerin nedeni `kurulum-paketi/BENIOKU.txt` dosyasında yazar.

## Kaynaktan derleme

Gradle kullanılmaz. Windows'ta JDK 17, Android SDK platform 34 ve build-tools 36.0.0 gerekir.
Kendi imza anahtarını `anaekran/anaekran.keystore` olarak koy ve şifresini `ANAEKRAN_SIFRE` ortam değişkenine yaz, sonra
`anaekran/build.ps1` betiğini çalıştır. Başka anahtarla imzalanan uygulama, buradaki sürümün üstüne kurulamaz.

## Bilgi

Kişisel bir projedir. Adı geçen kanal ve uygulamalarla, Meteoroloji Genel Müdürlüğü'yle ve Google'la bağlantısı yoktur.
Adlar ve logolar sahiplerine aittir.

## Lisans

Kod [MIT lisansıyla](LICENSE.txt) paylaşılır: kullanabilir, değiştirebilir ve dağıtabilirsin; garanti verilmez.
Kanal ve uygulama logoları ile adları bu lisansın dışındadır, sahiplerine aittir.
