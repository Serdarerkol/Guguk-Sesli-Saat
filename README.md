# Guguk Sesli Saat

Android için **tamamen reklamsız, sıfır dış bağımlılıklı, ekran okuyucu (TalkBack) dostu** sesli saat uygulaması.

## Özellikler

- **Önce Guguk Sesi, Sonra Saat:** Her seslendirmeden önce sentezlenmiş guguk saati sesi (*gu-guk*) çalar, ardından saati Türkçe okur.
  - Ses tonu: `Gerçekçi ahşap guguk (Orijinal - Varsayılan)` (mekanik körük/mandal tıkırtısı, ahşap düdük harmonikleri ve oda akustiği) veya `Klasik yumuşak flüt`.
  - Sayı seçenekleri: `2 kez gu-guk (Klasik)`, `1 kez gu-guk`, `Saate göre (1–12 kez)` veya `Kapalı`.
  - Guguk sesi sonrası bekleme süresi ayarlanabilir (`150 ms` – `1200 ms`).
  - Özel zaman ve ara dakikalarda guguk sesi çalınması isteğe bağlı açılıp kapatılabilir.
- **24 Saat Düzenine Göre Net Türkçe Seslendirme:**
  - Tüm TTS motorlarında (Google, Samsung, eSpeak vb.) tutarlı okuma için sayılar doğrudan Türkçe kelimelere çevrilir.
  - 3 okuma düzeni:
    - **Doğal 24 saat:** `Saat sıfır sıfır`, `Saat on dört`, `Saat on dört, sıfır beş`
    - **Tam 24 saat (sıfır sıfır ile):** `Saat sıfır dokuz, sıfır sıfır`, `Saat on dört, sıfır sıfır`
    - **Kısa:** `Sıfır sıfır`, `On dört`, `On dört, otuz`
- **Esnek Zamanlama:**
  - `00:00` – `23:00` arası her saat için ayrı açma/kapama (hızlı önayarlar: *Tümü*, *Gündüz 08–22*, *Çalışma 09–18*, *Hiçbiri*).
  - Tekrar aralığı: sadece saat başı (`:00`), her `30` dakikada veya her `15` dakikada.
  - Aktif gün seçimi (*Her gün*, *Hafta içi*, *Hafta sonu* veya tek tek günler).
  - Saat başı ayarından bağımsız sınırsız **özel zaman (`HH:mm`)** ekleme ve güvenli onaylı silme.
- **Ekran Okuyucularla Çakışmadan Çalışma:**
  - **Akıllı bekleme:** Erişilebilirlik sesi (`USAGE_ASSISTANCE_ACCESSIBILITY`) aktifken TalkBack ve benzeri ekran okuyucuların susmasını bekler.
  - **Audio Ducking (`AUDIOFOCUS_GAIN_TRANSIENT_MAY_DUCK`):** Müzik/video sesini hafifçe kısar; ekran okuyucuyu asla durdurmaz.
  - **Ayrı TTS motoru ve ses perdesi/hızı seçimi:** Saati TalkBack'ten farklı bir ses motoru, hız veya ton ile okuyarak sesleri kolayca ayırt edebilirsiniz.
  - **Ses kanalı seçimi:** *Medya (Önerilen)*, *Alarm*, *Bildirim* veya *Erişilebilirlik*.
  - **Görüşme koruması:** Telefon veya internet görüşmesi sırasında sessiz kalır.
  - **Tam erişilebilir arayüz:** Başlık rolleri, açıklayıcı etiketler, `CheckBox` durum bildirimleri, yüksek kontrastlı açık/koyu tema ve sessiz `Durdur` bildirimi.
- **Güvenilir Arka Plan Çalışması:**
  - `AlarmManager.setAlarmClock` ile derin uyku (Doze) modunda bile tam zamanında uyanma.
  - Cihaz yeniden başlatıldığında, uygulama güncellendiğinde veya saat/saat dilimi değiştiğinde alarmları otomatik yeniden planlama.
  - Android 12+ tam zamanlı alarm, Android 13+ bildirim ve pil optimizasyonu durumları için uygulama içi yönlendirme.

## APK Oluşturma

### GitHub Actions ile (Otomatik)
`main` dalına her gönderimde (veya *Actions → Build APK → Run workflow* ile) `GugukSesliSaat-apk` artifact'ı altında `app-debug.apk` üretilir.

### Yerel olarak Gradle ile
Gereksinimler: JDK 17+, Android SDK (`compileSdk 35`), Gradle 8.8+.

```bash
gradle assembleDebug
```

Çıktı APK dosyası:
```text
app/build/outputs/apk/debug/app-debug.apk
```

## Gereksinimler
- **Android:** Android 8.0 (API 26) veya üzeri ve Türkçe destekli bir TTS motoru
- **iOS:** iOS 16.0 veya üzeri (`ios/GugukSesliSaat.xcodeproj`)

## iOS (iPhone / iPad) Sürümü
iOS sürümü `ios/` dizininde SwiftUI ve `AVFoundation` kullanılarak oluşturulmuştur:
- **Canlı Masaüstü Modu:** Uygulama açıkken sentezlenmiş guguk sesi + `AVSpeechSynthesizer` ile sınırsız canlı seslendirme.
- **Kilitli Ekran / Arka Plan Bildirimleri:** `UNUserNotificationCenter` için `Library/Sounds/` altına `[guguk sesi + bekleme + Türkçe saat]` WAV sesleri önceden üretilir ve yaklaşan 60 zamanlama `.timeSensitive` bildirim olarak planlanır.
- **Derleme:** `ios/GugukSesliSaat.xcodeproj` dosyasını Mac üzerinde Xcode ile açıp imzalayarak iPhone'a yükleyebilir veya GitHub Actions (*Build iOS App*) iş akışıyla imzasız `.ipa` üretebilirsiniz.

