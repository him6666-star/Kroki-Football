# TV Kumanda (Android) — notlar

LG webOS TV'ler (ör. 49UF8507, webOS 2.0) için Wi‑Fi kumanda. TV'ye `ws://TV_IP:3000` (SSAP) ile bağlanır; ilk bağlantıda TV ekranında onay ister, sonra anahtarı saklar.

| Ne | Nerede |
|---|---|
| Kumandanın kendisi (tek HTML) | `../tv-kumanda/index.html` |
| Android ayarları (dikey, izinler, ws:// izni, Wake-on-LAN köprüsü `TvWol`, kızılötesi köprüsü `TvIr`, ikon, açılış) | `patch_android.py`, `icons/`, `splash/` |

- Özellikler: güç (kapat; aç = Wake-on-LAN), yön tuşları/OK, geri/ana ekran/çıkış, ses/kanal (basılı tutunca tekrar), medya tuşları, kaynak seçimi, fare/touchpad, uygulama listesi ve başlatma, TV'ye yazı yazma, rakamlar ve renkli tuşlar, ağda otomatik TV bulma, kızılötesi (telefonda IR verici varsa; LG NEC kodları, 38 kHz; Ayarlar > Kontrol yöntemi: Otomatik/Wi‑Fi/Kızılötesi).
- `androidScheme: http` şart: https sayfadan düz `ws://` bağlantısı engellenir.
- Derleme: GitHub Actions > "TV Kumanda APK" > Run workflow (yalnızca elle çalışır). Çıktı: test APK (`tv-kumanda-apk-1.0.N`).
- Paket adı `com.tvkumanda.lg`, test imzası `tv-kumanda-debug.keystore` (şifre android).
- Eşleştirme manifesti `lgtv2` (MIT) paketinin `pairing.json`'ından.

## TV+ kutusu (Sagemcom DIW362 UHD)
- Wi‑Fi kumandası (Android TV protokolü) kaldırıldı: kutu bu evde telefonun ağından görünmüyor. TV+ yalnızca kızılötesi.

## LG bağlantısı (yerel WebSocket)
- WebView'in WebSocket'i yerine `java/TvWs.java` (JS köprüsü `TvWs`): önce ws://IP:3000, açılmazsa wss://IP:3001 (TV'nin öz imzalı sertifikası kabul edilir). Çalışan port `tv.port` olarak saklanır.
- Arama telefonun gerçek alt ağında 3000/3001 portu açık cihazları tarar. Bağlanamayınca "Bağlantı kontrolü" kutusu port durumlarını gösterir (open/closed/timeout).

## TV+ kızılötesi (Sagemcom kod aileleri)
- Wi‑Fi bağlı değilken TV+ ekranındaki tuşlar kızılötesiyle gider; "kod seti" tuşu 3 aileyi denetir, seçilen `tvk_boxir` olarak saklanır.
- Sagemcom 1: Nokia32 tarzı (RCI88), 38 kHz, baytlar 26 70 (T<<7|26) komut. Kaynak: Pierogi keysets/sagemcom.cpp (SagemcomSTB2) + Flipper-IRDB RCI88 ham sinyalleriyle doğrulandı (Güç, OK).
- Sagemcom 2: RC6 mod 6, 32 bit (MCE tarzı), 36 kHz, OEM 0x8070, 0x26, komut. Kaynak: Pierogi SagemcomSTB1.
- Sagem 3: NEC, adres 0x87/0x5E. Kaynak: probonopd/irdb Sagem.
- Ses/sessiz/kaynak/tv⏻ her zaman LG'ye gider.
- **Kod avı** (kod seti penceresi › "Kod avı: deneyerek bul"): 1) NEC (256 adres) → RC5 (32) → RC6 mod 0 (256) → Samsung (256) taranır; her adrese 26 örnek komut (RC5'te 64'ün hepsi) gönderilir, kullanıcı "Tepki verdi!"ye basınca son 12 sn'deki gruplar tek tek doğrulanır. 2) Bulunan adreste komutlar 1,3 sn arayla tek tek gönderilir; tepki verince son 3 komut tekrar denenip tuşa eşlenir. Sonuç `tvk_boxcustom` ("Bulunan kodlar") olarak kaydedilir. İlerleme `tvk_hunt`'ta, kaldığı yerden devam eder.
- **Kamerayla otomatik bul** (kod seti › 📷): kutunun yeşil ışığı sürekli yanar, tanıdığı bir IR karesinde ~0,1 sn söner (kullanıcı videosuyla ölçüldü: yeşil kanal ~130 → ~20). Arka kamera (getUserMedia, 160x120) ışığın parlaklığını izler; ışık otomatik bulunur ya da görüntüde dokunularak seçilir (`tvk_camroi`).
  Akış: ön kontrol (rastgele 4 yabancı kod; ≥3'ünde sönerse yöntem iptal) → hızlı tarama (her adrese komut 0,1,2) → derin tarama (HSAMPLE) → sönme anına zamanca en yakın ~14 kare tek tek doğrulanır → bulunan adreste 256 komut 0,26 sn arayla gönderilir, sönmeler gecikme tahminiyle komutlara bağlanıp tek tek doğrulanır → geçerli komutlar listelenir, kullanıcı "Gönder" ile deneyip tuş seçer → "Bulunan kodlar" seti. İlerleme `tvk_camhunt`.
  IR gönderimi Java'da tek iş parçacıklı kuyrukta (sayfa takılmaz). Manifest: CAMERA izni (Capacitor getUserMedia iznini kendisi ister).
