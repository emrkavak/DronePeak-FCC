## DronePeak 1.6.3-dp.1

- Donanım çekirdeği upstream FreeFCC v1.6.3 (`c1fe668`) ile birebir eşitlendi; fark yalnızca paket adı ve
  belgelenmiş 4G çıkarmasıdır (`python3 tools/verify_upstream.py` ile doğrulanabilir).
- 4G aktivasyon özelliği tamamen kaldırıldı: frameler, profil, model listesi, panel ve unix-soket yazma yolu yok.
- Bölge değişimi artık dürüst sonuç bildirir: geri okuma eşleşirse "active", eşleşmezse "FCC frames sent, but
  region still reads X" iletisi ve kehribar renkli geri okuma satırı gösterilir, hiç yazılamazsa "failed".
- Cihaz içi profil güncellemesi kaldırıldı; profil JSON’ları APK içinde gelir.
- versionCode 44 → 45: güncelleme sonrasında Authenticator aktivasyon kodu bir kez daha istenir.

Sürüm: **1.6.3-dp.1** · versionCode: **45**.
