# KeyifTV — CloudStream Repository & `.cs3` Plugin Entegrasyonu

## 1. Mimari Özet

KeyifTV'nin mevcut **TMDB kataloğu, öneri motoru, izleme geçmişi, Room önbelleği, 16 yerleşik embed kaynağı ve yerel oynatıcısı** korunarak ayrı bir **`:cloudstream-bridge`** modülü eklendi. CloudStream kullanıcı arayüzü, keşif akışı, hesap yönetimi, indirme yöneticisi veya torrent alt sistemleri projeye dahil edilmedi; yalnızca provider/extractor çalışma zamanı uyumluluk katmanı entegre edildi.

### Temel Bileşenler

1. **`:cloudstream-bridge` (Çalışma Zamanı ve Uyumluluk Modülü)**
   - **Sabit Referans Commit:** [`recloudstream/cloudstream`](https://github.com/recloudstream/cloudstream) commit `e8331f5d067547868a2aa6af966ba39c0918b2f3` üzerindeki `com.lagradost.cloudstream3.*`, `com.lagradost.cloudstream3.plugins.*` ve `com.lagradost.cloudstream3.utils.*` ABI yüzeyi.
   - **`CloudStreamRuntimeHost` & Registry:** Ortak `OkHttpClient`, `Requests` (NiceHttp) köprüsü, `CloudStreamProviderRegistry` ve `CloudStreamExtractorRegistry`.
   - **`CloudStreamPluginLoader`:** `.cs3` ZIP arşivinden `manifest.json` (`pluginClassName`, `version`, `apiVersion`) ve `classes.dex` doğrulaması, zip-slip önlemesi, SHA-256 doğrulaması, Android 14+ W^X uyumluluğu (`setReadOnly()`), `PathClassLoader` ile sınıf yükleme ve eklenti başına bağımlılık kayıt/temizleme takibi.
   - **`RepositoryManifestClient` & `PluginDownloadManager`:** Yalnızca `https://` URL'lerini kabul eden, boyut sınırlı (`1 MB` `repo.json`, `10 MB` `plugins.json`, `25 MB` `.cs3`), geçici dosya üzerinden atomik doğrulamalı depo eşitleme ve indirme katmanı.
   - **`CloudStreamPluginManager`:** Her depo için **açık güvenlik onayı (`consentGranted`)** zorunluluğu, onay olmadan eklenti indirmeyi ve çalıştırmayı engelleme, onay geri çekme (`revokeRepositoryConsent`), güncelleme ve yerel `.cs3` kaldırma.
   - **`CloudStreamSearchCoordinator`, `ProviderResultMatcher`, `CloudStreamLinkResolver`:** Etkin provider'larda eşzamanlı (`Semaphore(3)`, 8 sn zaman aşımı) ilerlemeli arama (`search()`), Türkçe karakter + IMDb ID + tür + yıl skorlaması ve belirsiz (`AMBIGUOUS`) aday işaretleme; `load()` / `loadLinks()` çağrılarının yalnızca kullanıcı seçtiğinde çalıştırılması.

2. **`:app` Entegrasyonu**
   - **`UserPreferencesRepository` (`CloudStreamPreferencesStore`):** Depo listesi, onay durumu ve eklenti durumları DataStore üzerinde saklanır; eklentilerden gelen geçici video linkleri/başlık/çerez/DRM verileri **Room veritabanına yazılmaz**, sınırlı bellek içi **`PlaybackSessionStore`** (LRU, maks. 16 oturum) üzerinde tutulur.
   - **`Settings > Eklentiler` (`SettingsPluginsSection.kt`):** Depo ekleme, per-repo güvenlik onay diyalogu (`RepositorySecurityConsentDialog`), eşitleme, etkinleştirme/devre dışı bırakma, güncelleme ve kaldırma.
   - **`SourceSelectionScreen` (`SourceSelectionScreen.kt` & `SourceSelectionViewModel.kt`):** Yalnızca `MediaDetailScreen` üzerindeki ana Oynat ve Bölüm Oynat düğmelerinden (fragman hariç) açılır. Sağlayıcı sonuçları geldikçe akışa düşer; altta `KeyifTV Yerleşik Kaynakları` grubu korunur.
   - **Oynatıcı Entegrasyonu (`Media3PlayerView.kt` & `TvPlayerScreen.kt`):** CloudStream üzerinden çözümlenen doğrudan HLS/DASH/MP4 bağlantıları **Media3 `ExoPlayer`** (`OkHttpDataSource` + özel header/Referer/Cookie + altyazı + Widevine/PlayReady/ClearKey DRM + devam konumuna sarma) ile oynatılır. Gerekirse `"Web Oynatıcıda Aç"` veya yerleşik kaynaklara geri dönüş desteklenir.

---

## 2. Güvenlik, Tehdit Modeli ve Sandbox Analizi

> **Kritik Mühendislik Gerçeği:** Kotlin/Android çalışma zamanında `PathClassLoader` ile uygulama sürecine yüklenen üçüncü parti `.cs3` bytecode'u **gerçek bir güvenlik sandbox'ı değildir**.

### Neden `try/catch`, `withTimeout`, HTTPS ve SHA-256 Sandbox Sağlamaz?
- **Aynı Süreç (In-Process) Yetkisi:** Eklenti kodu `com.keyif.tv` UID'si ve bellek alanı içinde çalışır. Uygulamanın kendi ağ izinlerine (`INTERNET`), önbellek dizinlerine ve süreç belleğine erişebilir.
- **Zaman Aşımı Sınırı:** `withTimeout` işbirlikçi coroutine iptalidir; engellenen I/O veya kontrol dışı döngü/bellek tahsisi çalışan bir eklenti iş parçacığını otomatik olarak öldürmez.
- **SHA-256 ve HTTPS Kapsamı:** Yalnızca taşıma bütünlüğünü ve bildirilen özetle uyumu denetler; imzasız veya güvenilmeyen bir depodaki kötü niyetli kodu doğrulamaz.

Bu nedenle uygulama **varsayılan olarak sıfır etkin harici depo** ile başlar ve her depo için indirme/çalıştırma öncesi kullanıcıya bu riskleri açıkça bildiren **`RepositorySecurityConsentDialog`** onayını zorunlu kılar.

### Gelecekte Ayrı Süreç (Out-of-Process IPC) Sandbox Mimarisi

İleri düzey izolasyon hedeflendiğinde `.cs3` yükleme ve çalıştırma katmanı Android'in çoklu süreç mimarisiyle şu şekilde ayrıştırılabilir:

1. **Ayrı Süreç Tanımı (`AndroidManifest.xml`):**
   - `:cloudstream-bridge` içindeki eklenti yürütücüsü ayrı bir `Service` bileşenine taşınır (`android:process=":plugin_sandbox"`, `android:exported="false"`).
   - Not: `android:isolatedProcess="true"` Android'de dosya/ağ sistem çağrılarını ve çoğu `PathClassLoader` kullanımını tamamen kestiğinden, üçüncü parti ağ kazıyıcı eklentiler için tipik uygulanabilir model `isolatedProcess` değil, **ayrı non-isolated `:plugin_sandbox` süreci + kısıtlı izin/depolama ayrımıdır** (veya ağ isteklerinin AIDL köprüsü üzerinden ana sürece vekâletle aktarılmasıyla birleştirilebilir).
2. **Binder / AIDL Sözleşmesi:**
   - Ana süreç yalnızca serileştirilebilir DTO'ları (`SearchQuery`, `SearchResultDto`, `ResolvedLinkDto`) IPC sınırından geçirir; `MainAPI` / `OkHttp` nesneleri doğrudan paylaşılmaz.
   - Çöken veya kilitlenen bir eklenti (`DeadObjectException` / bellek sızıntısı / yanıt vermeme) durumunda ana oynatıcı ve TMDB arayüzü etkilenmeden `Process.killProcess` / `unbindService` ile alt süreç sıfırlanabilir.
3. **Ödünleşimler (Trade-offs):**
   - Binder IPC serileştirme maliyeti, lambda `callback: (ExtractorLink) -> Unit` akışlarının `IExtractorCallback` AIDL arayüzüne dönüştürülmesi ve Kotlin/Android yaşam döngüsü senkronizasyonu ek karmaşıklık getirir.

---

## 3. Lisans ve Dağıtım Uyarısı

Bu entegrasyon [`recloudstream/cloudstream`](https://github.com/recloudstream/cloudstream) (`GPL-3.0`) uyumluluk API'leri referans alınarak geliştirilmiştir. **Uygulamanın GPL-3.0 lisanslı kod veya türevleriyle birleştirilmiş APK/AAB olarak kamuya dağıtılması durumunda, GPL-3.0 copyleft yükümlülüklerinin doğup doğmadığı dağıtım öncesi mutlaka bağımsız hukuki incelemeden geçirilmelidir.** Ayrıntılı üçüncü parti lisans envanteri için `THIRD_PARTY_LICENSES.md` dosyasına bakınız.

---

## 4. Test ve Derleme Doğrulama Kapsamı

- **Kotlin 2.1.0 + `.cs3` ABI Testi (`RealCs3PluginLifecycleTest`):** Gerçek Kotlin kaynak dosyası `K2JVMCompiler` (Kotlin 2.1.0) + Android SDK `d8` ile `manifest.json` + Dalvik `classes.dex` içeren `.cs3` arşivine derlenir; JVM'de ana classpath'e sızmadan ayrı `ClassLoader` ile `BasePlugin`, `MainAPI.search()`, `MainAPI.load()`, `MainAPI.loadLinks()` ve `ExtractorApi` akışı doğrulanır.
- **Not:** Bu geliştirme konteynerinde fiziksel Android TV cihazı veya canlı `adb` emülatörü bulunmadığından, gerçek ART çalışma zamanında `PathClassLoader` ile `.cs3` `classes.dex` yüklemesi ve canlı Media3 donanım kodek oynatımı gerçek cihazda ayrıca test edilmelidir.
