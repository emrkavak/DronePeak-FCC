# DronePeak kumanda arayüzü

## Kabul edilen işlevsel temel

Kullanıcının talebi üzerine FCC/CE, keepalive, LED, cihaz bilgisi ve seri numarası işlemleri
FreeFCC’nin `c1fe668b92f80d853d5f32e047296e1691590237` commit’ine (v1.6.3) eşitlendi. 4G aktivasyon özelliği
tamamen çıkarıldı (aşağıya bakın).

Korunan istisnalar:

- DronePeak adı, `com.dronepeak.app`, mevcut tercihler deposu, sürüm ve imzalama yapılandırması.
- Türkçe/İngilizce sunum. Upstream operasyon metinleri iş mantığında korunur; `TextCatalog` bunları yalnızca gösterirken çevirir.
- DronePeak APK güncelleme/kurulum akışı, doğrulama ve tanılama. Upstream v1.6.3 cihaz içi profil güncellemesini
  kaldırdı; profil JSON’ları APK içinde gelir, ayrı profil indirme adaptörü yoktur.
- TOTP aktivasyon kapısı: donanım işlemleri, boot otomatik başlatması ve keepalive yalnızca aktivasyondan sonra çalışır.
- `SerialParser`, `ApplyPolicy`, `WlmProbe` gibi eşdeğer saf ifadeler JVM testleri için ayrılmıştır.

Bu eşitleme önceki fork’a göre bilinçli işlevsel değişiklik içerir: DUML yanıtında ANY hedefe yönelik özel kabul ve
telemetriyi ayıklayarak yanıt arama kaldırılmış, upstream’in yanıt okuma/routing doğrulaması ve `device_info.json`
profili geri alınmıştır. Seri numarası işlemleri upstream yöntemiyle çalışır. Kaynak karşılaştırması
`tools/verify_upstream.py` ile tekrar edilebilir; gerçek donanımın çalıştığını kanıtlamaz.

## v1.6.3 kabul edilen istisnalar

Çekirdek (upstream-birebir) dosyalarda kabul edilen marka sızıntıları:

- `FccKeepaliveService.kt:217` — bildirim başlığı `"FreeFCC"` (kullanıcıya görünür; çekirdek dosya birebir korunduğu için değiştirilmez).
- `FccKeepaliveService.kt:52` — `WAKE_TAG = "FreeFCC:keepalive"` (yalnızca logcat; görünmez).
- `themes.xml` / manifest — `Theme.FreeFCC` dahili tema adı (kullanıcıya görünmez).
- `DiagnosticReport.kt:24` — rapor başlığı `"FreeFCC FCC diagnostic"` çekirdekte aynen kalır; gösterim, panoya
  kopyalama ve paylaşma `TextCatalog.diagnosticReport` ile `"DronePeak-FCC"` olarak yeniden markalanır. Gövde
  (frameler, ACK kodları, seriler) her dilde çekirdeğin ürettiği metin olarak kalır.
- `FccViewModel.kt:955` — güncelleme APK’sı `updates/freefcc_update.apk` olarak hazırlanır ve dosya yöneticilerinde
  `Android/data/com.dronepeak.app/files/updates/` altında kullanıcıya görünür. Çekirdek dosya birebir korunduğu
  için yol değiştirilmez; yeniden adlandırmak parity’i bozar.

4G çıkarma: `FccViewModel.kt` ve `DumlTransport.kt` içinde upstream v1.6.3’ün salt-okunur 4G link kontrolü
(`fourGMessage`, `0x205`, `check4gLink`, `is4gDonglePresent`, `WLM_ABSTRACT`, `is4gBusy`, `fourGLinkMode`) tamamen
silindi. Çıkarma saf silmedir; eklenen/değiştirilen satır parity hatasıdır. `4g.json`, `MODELS_WITH_4G`, 4G paneli
ve TextCatalog 4G girdileri yoktur. Upstream’in tanılama raporundaki salt-okunur link-mode satırları (`WlmProbe`
`0xe07`) çekirdek-birebir olarak korunur — bunlar aktivasyon özelliği değildir.

Çekirdekte bizim derlemede bilinçli olarak ölü kalan yüzey (parity gereği aynen kalır, gelecekte "bağlamayın"):
`AppState.aircraftFirmware`/`appliedVia` yazılır ama hiçbir sayfa görüntülemez; `FccViewModel.ensureInstallPermission()`
(~:851) çağırıcısızdır — DronePeak `MainActivity` kurulum iznini kurulum anında kendisi ister.

## Görsel davranış

Koyu mavi-siyah zemin ve tonal yüzey kademeleri (Night → Surface → Raised), 1dp kenarlık, panellerde 16dp ve
kontrollerde 12dp köşe kullanılır. Renk yalnızca anlam taşır: yeşil FCC, mavi bağlantı, kehribar güncelleme, kırmızı
hata/geri alma. Bölge göstergesi büyük monospace, bağlantı durumu nokta+metin hapı, seçili sekme vurgu çubuklu,
ikincil araçlar kenarlıksız tonal düğmedir. Tüm renkler `DesignTokens.kt` içindedir. Düzen eşikleri ve dokunma
alanı kuralları değişmedi.
Drone renderı dekoratiftir; bağlı model veya canlı telemetri iddiası taşımaz.

Yerleşim Android’in kullanılabilir dp ölçülerine göre seçilir. 600dp’den geniş kök pencerede menü rail’e döner;
kontrol alanı 540dp genişliğe ulaştığında iki sütun kullanır. Kısa yatay pencerelerde bu eşikler 560dp ve 460dp olur; dört yardımcı işlem tek sıraya yerleşir. Dikey görünüm aynı bileşenleri üst üste yerleştirir.
Geniş ekranlarda içerik 1040×520dp ile sınırlandırılır. Android’in fiziksel ppi değeri ekran yoğunluğu yerine kullanılmaz.

Ana kontrol ekranında hiçbir işlem kaydırma arkasına saklanmaz. Donanım meşgul/bağlantı eksik nedenleri görünürdür.
LED kumandası ayrı port kullandığından FCC kilidi sırasında açık kalır. Dokunma alanları en az 48dp, ana düğmeler
56dp’dir. Uzun ikincil durum metinleri kendi alanlarında kaydırılabilir; büyük yazıda tam satır yüksekliği ayrılır.

FCC/CE durumu yazılan komutu ve bölge geri okumasını gösterir; `ApplyPolicy` doğrulanmamış sonucu asla
"aktif" olarak sunmaz. 4G aktivasyonu kaldırıldı; tanılamadaki link-mode satırları salt-okunur raporlamadır.
Upstream’de severity alanı bulunmadığı için metinler nötrdür; metinden renk çıkarılmaz.

## Doğrulama ve önizlemeler

Bu bölümdeki sayılar 2026-10-02 yenilemesine aittir. v1.6.3 birleştirmesinin güncel doğrulaması: 131 JVM testi
(0 başarısızlık), `:app:lintDebug` 0 hata / 20 uyarı, `tools/verify_upstream.py` 28 PASS / 0 FAIL.

- `assembleDebug`, `assembleRelease` ve `testDebugUnitTest`: başarılı; 30 test, 0 başarısızlık.
- `:app:lintDebug`: 0 hata, 19 uyarı. Uyarılar SDK/dependency eskiliği, eski SDK koşulları, extraction rules ve mevcut launcher kaynaklarıyla ilgilidir.
- Kaynak eşitliği: transport, lock, servis, receiver, bütün profil JSON’ları, upstream state varsayılanları ve donanım ViewModel yöntemleri doğrulandı.
- Yerel emülatörde 20 durum/pencere görüntüsü alındı. Kontrol düğmelerinin ekran içinde kaldığı ve 48dp dokunma boyutu denetlendi.
- Gerçek uygulamada dil değiştirme ve Bilgi/Günlük sekmelerine dokunarak geçiş kontrol edildi. Donanım düğmelerine basılmadı.
- Release manifestinde debug önizleme aktivitesi bulunmadığı kontrol edildi.
- Yerel release APK mevcut anahtarla imzalandı; `apksigner verify --verbose` v3 imzasını doğruladı. Dosya: [DronePeak-design.apk](output/DronePeak-design.apk).

| Pencere | Önizleme |
| --- | --- |
| RC 2 yatay, 768×432dp | [Kontrol](output/design/rc2-fcc-tr.png) |
| Dikey, 432×768dp | [Kontrol](output/design/portrait-fcc-tr.png) |
| RC Pro 2 için yatay temsil, 960×540dp | [Kontrol](output/design/rcpro2-fcc-en.png) |
| RC Pro 2 için dikey temsil, 540×960dp | [Kontrol](output/design/rcpro2-portrait-fcc-tr.png) |
| RC 2 yoğun ekran ayarı, 640×360dp | [Kontrol](output/design/rc2-dense-fcc-tr.png) |
| %130 yazı boyutu | [Kontrol](output/design/rc2-large-text-fcc-tr.png) |

Ölçüler örnek Android pencereleridir; gerçek kumandalardaki vendor yoğunluğu ayrıca ölçülmelidir.
**Gerçek RC/aircraft bağlantısı ve DUML işlemleri test edilmedi.**

Yerel tekrar:

```sh
python3 tools/verify_upstream.py
./gradlew assembleDebug testDebugUnitTest :app:lintDebug -PdronePeakRepo=emrkavak/DronePeak-FCC
python3 tools/capture_design.py --adb "$ANDROID_HOME/platform-tools/adb" --smoke
```

Son komut açık bir yerel emülatör gerektirir; gerçek cihaz seri numaralarını kabul etmez.
`DesignPreviewActivity` yalnızca debug source set’indedir. Üretim Compose bileşenlerini sahte durumlarla ve
no-op işlem adaptörüyle render eder; ViewModel oluşturmaz, ağ/servis/hardware işlemi başlatmaz.

RC2 üzerinden mevcut kurulumun güncellenmesi için yayın sürümü `1.5.5-dp.5` / versionCode `34` olarak artırıldı. Tag: `v1.5.5-dp.5`.

## Görsel kaynağı

Final bitmap: [drone_hero.png](app/src/main/res/drawable-nodpi/drone_hero.png), 1536×1024, alpha kanallı.
Üretim: yerleşik `imagegen` aracı; CLI veya harici görsel bağlantısı kullanılmadı.
Tam üretim ve şeffaflaştırma promptları [drone-prompt.txt](output/design/drone-prompt.txt) dosyasındadır.

## Authenticator activation adapter

Version activation gates ViewModel entry points and boot autostart at DronePeak-owned call sites: `MainActivity` calls `viewModel.init()` only after activation, and `ActivationGateReceiver` (the registered boot/package-replaced receiver) checks `ActivationManager.isActivated` before starting the keepalive. The core `FccKeepaliveService` is upstream-verbatim and carries no activation checks — once started, its 2-second re-apply loop runs ungated by design. `tools/verify_upstream.py` proves full-file parity against the pinned upstream commit: it normalizes only the package rename, excludes DronePeak-owned files wholesale, and allows the documented 4G strip in `FccViewModel.kt` and `DumlTransport.kt`; it strips no activation checks because no core file contains any. DUML frame contents, transport, lock ownership and timing remain pinned. See ACTIVATION.md for setup and limitations.

## Floating shortcut

The Control header has a 48dp shortcut settings button. Its switch requests Android display-over-other-apps permission. The independent specialUse foreground service renders a 32dp app icon in a 48dp window; dragging within 24dp of any safe screen edge docks it into a 12dp inward-facing arrow at 35% opacity. Arrow taps reveal, icon taps reopen Control. The window is hidden while MainActivity is visible. Normalized position/edge and user preference persist; no BootReceiver hook is added. Stopping the shortcut never changes FCC keepalive.

Local QA artifacts live in ignored `output/shortcut/`. Test Android overlay permission grant/revocation, all four edges, rotation, notification stop, page routing, and app restart before checking on actual RC 2/RC Pro 2 firmware. JVM geometry tests do not establish DJI compatibility.

Validation: debug/release builds and 39 JVM tests passed. Full debug lint: 0 errors, 19 warnings. Android 36.1 local emulator checks passed for permission navigation, all four dock edges/reveal, existing Activity Control routing, rotation, toggle disable, permission revocation stopping the service and restoring the enabled preference on app reopen. Real DJI controller/firmware checks remain outstanding.

## 1.5.5-dp.8 shortcut and activation refresh

Shortcut navigation defaults on, including before activation. A dedicated BOOT_COMPLETED/MY_PACKAGE_REPLACED receiver starts only the overlay, without modifying the hardware BootReceiver or keepalive. First installation requires opening the app once and granting overlay permission if necessary. A confirmed close stores PackageInfo.lastUpdateTime; reinstall/update changes that timestamp and restores default-on behavior. The .7 enabled flag is intentionally superseded. Notifications route close requests to an Activity confirmation, never silently close. The icon is circular at 32dp with a 48dp target; edge arrows are 14dp at 60% opacity with a thin contrast outline.

Activation now uses a responsive flat card and one accessible field decorated as six cells. Paste, deletion, leading zeroes, rotation and language changes share one saved value. Hardware authorization and all existing FCC/CE frames remain unchanged; the Air 3S CE investigation is deferred.
