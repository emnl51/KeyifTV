# KeyifTV – Ses Dili, Altyazı Yönetimi, Senkronizasyon ve Otomatik Gizlenen Alt Kontrol Çubuğu

Mevcut KeyifTV CloudStream ve Media3 oynatıcı altyapısına; gerçek Media3 ses parçası seçimi, harici/gömülü altyazı yönetimi (header/referer/format uyumluluk kontrolü dahil), anlık ±250 ms gerçek altyazı senkronizasyonu, 4 saniyede otomatik gizlenen TV alt kontrol çubuğu ve oynatma konumu ile hata geri dönüşünü koruyan birleşik kaynak değiştirme deneyimi eklenecektir.

---

### Kullanıcı Onayları ve Kritik Kararlar

> [!IMPORTANT]
> Aşağıdaki ürün ve UX kararları 1. aşamada kullanıcı tarafından onaylanmıştır ve doğrudan uygulanacaktır.

- **Altyazı Senkronizasyon Adımı (Onaylandı)**: Her ileri/geri dokunuşta **250 ms** adımlarla (`-250 ms` / `+250 ms` + `Sıfırla`) ayarlanır.
- **Kaynak Değişiminde Senkronizasyon Davranışı (Onaylandı)**: Yeni bir kaynağa geçildiğinde altyazı senkronizasyon gecikmesi otomatik olarak **0 ms** değerine sıfırlanır.
- **Alt Kontrol Çubuğu ve Kaynaklar Entegrasyonu (Onaylandı)**: Media3'ün yerleşik alt kontrol barı kapatılarak tek bir **Birleşik TV Alt Kontrol Çubuğu** sunulur; buradaki `Kaynak` düğmesi mevcut `Kaynaklar` menüsü ile senkronize çalışır ve ikinci bir kaynak sistemi oluşturulmaz.

---

### 1. Genel Bakış ve Temel Kavram

- **Ne Sağlar**: Android TV izleyicisi, video oynarken alt bölümde otomatik gizlenen TV kumandası dostu kontrol çubuğu üzerinden ses dilini değiştirebilir, CloudStream eklentilerinden veya akıştan gelen altyazıları açıp kapatabilir, altyazı kaymasını 250 ms adımlarla anında düzeltebilir ve mevcut oynatma konumunu kaybetmeden kaynak değiştirebilir.
- **Hedef Kitle / Bağlam**: Android TV ve D-pad kumandası kullanan KeyifTV izleyicileri (10-foot UI, televizyon overscan güvenli alanı).
- **Temel Değer**:
  - Sahte/tahmini liste yerine Media3 oynatıcının gerçek algıladığı ses ve altyazı parçaları kullanılır.
  - CloudStream `loadLinks()` üzerinden gelen `SubtitleFile` kayıtları HTTP başlıkları, `Referer`, `Cookie` ve format doğrulamasıyla birlikte kayıpsız aktarılır.
  - Altyazı senkronizasyonu sahte bir sayaç değil, doğrudan Media3 altyazı zamanlama motoruna etki eder ve video/ses akışını yeniden aramadan (seek etmeden) anında güncellenir.
  - WebView oynatımında desteklenmeyen Media3 kontrolleri (ses dili, altyazı, senkronizasyon) gizlenerek kullanıcı yanıltılmaz.

---

### 2. Kullanıcı Deneyimi ve Görsel Tasarım

#### Temel Kullanıcı Akışları

1. **Otomatik Gizlenen Alt Kontrol Çubuğu (Media3 & WebView)**
   - Oynatma başladığında veya kullanıcı D-pad / dokunmatik etkileşim yaptığında alt bölümde ince gradyan arka planlı KeyifTV alt çubuğu ve zaman çizelgesi görünür.
   - Hiçbir alt menü açık değilse ve video oynuyorsa **4 saniye** sonunda yalnızca overlay soluklaşarak gizlenir; video yüzeyinde boyut değişimi veya sıçrama olmaz.
   - Video duraklatıldığında kontrol çubuğu otomatik gizlenmez ve görünür kalır; oynatma devam ettirildiğinde 4 saniyelik sayaç yeniden başlar.
   - Herhangi bir menü (`Altyazı`, `Ses / Dil`, `Senkronizasyon`, `Kaynak`, `Bölümler`) açıkken sayaç durur; kullanıcı `Geri` veya `Kapat` ile menüden çıktığında sayaç yeniden başlatılır ve odak menüyü açan düğmeye geri döner.

2. **Ses / Dil Menüsü**
   - Yalnızca Media3 aktifken ve algılanan gerçek ses parçası sayısı **birden fazla (`> 1`)** olduğunda sunulur.
   - Her parça için gerçek dil kodu/adı, kanal düzeni (`Mono`, `Stereo`, `5.1`, `7.1`), varsa kodek/etiket gösterilir; bilinmeyen/tanımsız diller tahmin edilmez, açıkça `"Bilinmeyen Dil"` olarak etiketlenir.
   - Kaynak bağlantısı metadata'sındaki dil etiketi yalnızca kaynak özetinde/kartında bilgilendirme olarak gösterilir, oynatıcı ses parçası listesine karıştırılmaz.
   - Tek ses parçası olduğunda gereksiz menü düğmesi gizlenir. WebView oynatımında gösterilmez.

3. **Altyazı Yönetimi Menüsü**
   - Yalnızca Media3 aktifken sunulur.
   - `Altyazı Kapalı` seçeneğinin yanında hem **Harici (CloudStream)** hem de **Gömülü (Akış)** altyazılar kaynak türü rozetiyle ayrı ayrı listelenir.
   - Desteklenmeyen formatlar (`.sub`, `.idx`, `.sup`, `.smi` vb.) veya yükleme/çözümleme hatası veren akışlar sessizce gizlenmez ya da sahte çalışır gösterilmez; seçilemez uyumluluk/hata uyarısı ile kullanıcıya bildirilir.
   - Hiç altyazı yoksa menü açıkça `"Bu kaynakta altyazı bulunamadı"` mesajı gösterir.

4. **Altyazı Senkronizasyonu Menüsü**
   - Media3 aktifken ve desteklenen en az bir altyazı parçası varken kullanılabilir.
   - Compact kontrol kartında `-250 ms` (Erken), `+250 ms` (Gecikmeli), `Sıfırla (0 ms)` düğmeleri ve anlık milisaniye göstergesi (`-500 ms`, `0 ms`, `+250 ms`) yer alır.
   - Her basışta oynatma duraklatılmış olsa bile ekrandaki altyazı gecikmesi anında güncellenir.
   - Kaynak değiştirildiğinde senkronizasyon değeri otomatik `0 ms` olarak sıfırlanır.

5. **Birleşik Kaynak Değiştirme Akışı**
   - Alt çubuktaki `Kaynak` düğmesi mevcut sağ-üst `Kaynaklar` menüsünü açar.
   - Kullanılabilir çözümlemiş bağlantılar, varsa diğer CloudStream sağlayıcı adayları (mevcut `CloudStreamLinkResolver` ile isteğe bağlı çözümlenir) ve KeyifTV yerleşik kaynakları tek listede gösterilir.
   - Kaynak değiştirilirken mevcut sezon/bölüm ve canlı oynatma konumu korunur; yeni kaynakta ses ve altyazı parçaları baştan algılanır ve senkronizasyon `0 ms` yapılır.
   - Yeni kaynak yüklenemez veya oynatma başlamadan hata verirse önceki çalışan kaynağa ve son konumuna otomatik geri dönülür ve hata uyarısı gösterilir.

#### Görsel Kimlik ve D-Pad Tasarımı

- **Mevcut KeyifTV Tema Sistemi**: Obsidian arka plan (`#0B0E14`), Koyu Slate kartlar (`#141923` / `#1C2331`), Amber odak/aktif vurgu (`#F59E0B`), `TvOverscan` kenar boşlukları ve mevcut `KeyifTvButton`, `KeyifTvOutlinedButton`, `KeyifTvFilterChip` bileşenleri birebir kullanılır.
- **Odak Sırası ve Çakışma Önleme**: Alt çubuk `focusRestorer()` ile D-pad yatay navigasyonu korur; üst bar ve alt bar yalnızca `activeMenu == NONE` iken odak alabilir; açılır menüler açıldığında odak güvenli biçimde menü içine taşınır ve kapandığında kaynak düğmeye iade edilir.

---

### 3. Temel Ürün Kararları ve Ödünleşmeler

- **Karar 1: Gerçek Altyazı Senkronizasyonu için Özel `SyncAwareTextRenderer` (Media3 `BaseRenderer`)**
  - *Seçilen Yaklaşım*: Media3 `DefaultRenderersFactory.buildTextRenderers(...)` özelleştirilerek `SubtitleCueTimeline` tabanlı özel bir `BaseRenderer(C.TRACK_TYPE_TEXT)` uygulanacaktır. Hem modern `APPLICATION_MEDIA3_CUES` (`CueDecoder` -> `CuesWithTiming`) hem de `SubtitleDecoderFactory.DEFAULT` üzerinden gelen eski/gömülü altyazı örnekleri zaman çizelgesinde geçmiş pencere korunarak tutulur ve `effectiveTimeUs = positionUs - offsetUs` formülüyle her karede (ve duraklatılmışken anlık offset değişiminde) değerlendirilir.
  - *Neden*: `SubtitleParser` tek başına yalnızca ilk ayrıştırmada çalışır; oynatma sırasında her `-250 ms` / `+250 ms` dokunuşunda videoyu `seekTo()` ile zıplatmadan hem harici CloudStream altyazılarını hem gömülü altyazıları sıfır takılmayla anında kaydırmanın tek temiz yoludur.
  - *Elenen Alternatifler*: Ekranda değişip altyazıyı etkilemeyen sahte zamanlayıcılar (kabul edilemez) ve her dokunuşta `exoPlayer.seekTo()` çağırmak (video/ses takılmasına yol açar).

- **Karar 2: Altyazı HTTP Başlıklarının Per-URI Çözümlenmesi**
  - *Seçilen Yaklaşım*: CloudStream `SubtitleFile` içindeki `headers` (ve üst `ExtractorLink` üzerinden devralınan `referer`/`cookies`/`headers` bilgileri) `ResolvedSubtitleTrack` modeline taşınır; Media3 tarafında `ResolvingDataSource.Factory` ile yalnızca ilgili altyazı URL'sine özgü başlıklar enjekte edilir.
  - *Neden*: Bazı harici altyazı sunucuları video akışından farklı `Referer` veya özel HTTP başlığı gerektirir; Room veya loglara hassas veri yazılmadan bellek içi `PlaybackSessionStore` üzerinden güvenli biçimde korunur.

- **Karar 3: Kaynak Değişiminde Otomatik Geri Dönüş (Rollback)**
  - *Seçilen Yaklaşım*: Çalışan bir kaynak oynatılırken başka bir kaynağa geçildiğinde önceki kaynak yedeği (`previousSource`) ve güncel konum tutulur. Yeni kaynak çözümlenemez veya oynatma hazır olmadan hata dönerse otomatik olarak önceki çalışan kaynağa dönülür.
  - *Neden*: Kullanıcının mevcut izleme oturumunun bozuk bir ayna yüzünden tamamen kesilmesini önler.

---

### 4. Teknik Mimari ve Veri Stratejisi

#### Sistem Bileşen Diyagramı

```text
┌──────────────────────────────────────────────────────────────────────────┐
│                 CloudStream Bridge & In-Memory Session                 │
│                                                                          │
│  SubtitleFile(lang, url, headers) ──► CloudStreamLinkMapper              │
│                                         │ MIME + Format Doğrulaması      │
│                                         ▼                                │
│  PlaybackSessionStore ◄──── ResolvedSubtitleTrack(url, lang, headers,    │
│   (Bellek içi; Room yok)       referer, cookies, mimeType, isSupported)  │
│   + providerCandidates                                                   │
└──────────────────────────────────┬───────────────────────────────────────┘
                                   │
                                   ▼
┌──────────────────────────────────────────────────────────────────────────┐
│                      TvPlayerScreen (Orkestrasyon)                       │
│                                                                          │
│  • 4 sn Otomatik Gizleme Sayacı (Oynarken akar; Duraklatma/Menüde durur) │
│  • Birleşik Alt Çubuk: [Altyazı] [Ses/Dil (>1)] [Senkronizasyon] [Kaynak]│
│  • WebView Modunda: Media3-özel kontroller gizlenir                      │
│  • Kaynak Geçiş Yöneticisi: Konum/Bölüm Koruma + Hata Halinde Rollback   │
└───────────┬────────────────────────────────────────────┬─────────────────┘
            │ isMedia3Active == true                     │ WebView Modu
            ▼                                            ▼
┌──────────────────────────────────────┐    ┌──────────────────────────────┐
│       Media3DirectPlayerHost         │    │       WebView Oynatıcı       │
│                                      │    │                              │
│ • ResolvingDataSource (Per-URL       │    │ • Ses/Altyazı/Sync kontroller│
│   header/referer/cookie enjeksiyonu) │    │   gösterilmez                │
│ • DefaultRenderersFactory            │    │ • Yalnızca desteklenen Kaynak│
│   └─ SyncAwareTextRenderer           │    │   ve bölüm kontrolleri       │
│      └─ SubtitleCueTimeline (±ms)    │    └──────────────────────────────┘
│ • TrackInspector (onTracksChanged)   │
│   ├─ Audio Tracks (lang, ch, codec)  │
│   └─ Subtitle Tracks (Harici/Gömülü) │
└──────────────────────────────────────┘
```

#### Veri Modeli ve Durum Yönetimi

- **Köprü Modelleri (`ResolvedSubtitleTrack`, `ResolvedPlaybackSession`)**:
  - Harici altyazı kaydına `headers`, `referer`, `cookies`, `isSupported`, `unsupportedReason` alanları eklenir.
  - `ResolvedPlaybackSession`, kaynak menüsünden aynı oturum içinde diğer sağlayıcı sonuçlarını da `CloudStreamLinkResolver` ile çözümleyebilmek için mevcut aday listesini (`providerCandidates`) bellek içinde taşır; hiçbir geçici stream/altyazı URL'si veya çerez Room veritabanına yazılmaz, hassas URL/cookie/header loglanmaz.
- **Oynatıcı Durum Modelleri**:
  - `PlayerAudioTrack`: `groupIndex`, `trackIndex`, `languageCode`, `displayName`, `channelLayoutLabel`, `codecLabel`, `isSelected`. (Dil yoksa `"Bilinmeyen Dil"`, kaynak metadata diliyle karıştırılmaz.)
  - `PlayerSubtitleTrack`: `id`, `groupIndex`, `trackIndex`, `languageCode`, `displayName`, `sourceType` (`EXTERNAL_CLOUDSTREAM` / `EMBEDDED_STREAM`), `mimeType`, `isSupported`, `unsupportedReason`, `isSelected`.
  - `PlayerTrackState`: Algılanan ses/altyazı listeleri, aktif altyazı hata/uyumsuzluk uyarısı, oynatma durumu (`isPlaying`) ve anlık gecikme (`subtitleOffsetMs`).

#### Etkileşimli Bileşen ve Durum Eşlemesi

1. **`Media3DirectPlayerHost` Track & Sync Bağlantısı**:
   - `PlayerView.useController = false` yapılarak çift kontrol barı çakışması tamamen kaldırılır.
   - `Player.Listener.onTracksChanged` ve `onIsPlayingChanged` dinleyicileri gerçek ses/altyazı parçalarını ve duraklama durumunu `TvPlayerScreen` durumuna bildirir.
   - Kullanıcı `Ses / Dil` seçtiğinde `TrackSelectionParameters.setOverrideForType(...)` uygulanır.
   - Kullanıcı `Altyazı` seçtiğinde `setTrackTypeDisabled(C.TRACK_TYPE_TEXT, false)` + `TrackSelectionOverride`; `Kapalı` seçtiğinde `setTrackTypeDisabled(C.TRACK_TYPE_TEXT, true)` uygulanır.
   - Kullanıcı `Senkronizasyon` değiştirdiğinde (`-250`, `+250`, `Sıfırla`), değer anında `SyncAwareTextRenderer` örneğine iletilir ve mevcut kare/duraklatılmış kare altyazıları yeniden hesaplanır.

2. **Kaynak Değiştirme ve Rollback Akışı**:
   - Yeni kaynak seçimi tetiklendiğinde mevcut canlı konum (`currentPositionMs`) ve önceki çalışan kaynak snapshot'ı kaydedilir, `subtitleOffsetMs = 0L` yapılır.
   - Farklı bir CloudStream adayı seçilmişse `CloudStreamLinkResolver.resolveLinks(...)` aktif sezon/bölüm bilgisiyle çağrılır; başarısız olursa mevcut oynatma kesintiye uğratılmadan korunur ve hata mesajı gösterilir.
   - Doğrudan akış açılırken ilk kareye ulaşmadan `onPlaybackError` tetiklenirse `pendingSwitchBackup` devreye girerek önceki çalışan kaynağı kaydedilmiş canlı konumuyla geri yükler.

3. **Güvenlik ve Gizlilik**:
   - Loglama yalnızca sağlayıcı adı, durum, parça sayısı ve hata sınıfı gibi hassas olmayan bilgileri içerir; altyazı URL'si, stream token'ı, `Cookie`, `Authorization` veya `Referer` loglara basılmaz.
   - Eklenti izin, onay ve imza mekanizmalarına dokunulmaz.

#### Doğrulama ve Test Kapsamı

- Birim testleri (`cloudstream-bridge` + `app` JVM/Robolectric):
  - Çoklu/tek/bilinmeyen ses parçası ayrıştırma ve kaynak metadata dili ayrımı.
  - CloudStream harici `SubtitleFile` (header/referer/format kontrolü) ile gömülü Media3 altyazılarının ayırt edilmesi ve altyazısız kaynak durumu.
  - `SubtitleCueTimeline` ile ileri (`+250 ms`), geri (`-250 ms`) ve sıfırlama (`0 ms`) zamanlama testleri.
  - Kaynak değişiminde konum/bölüm korunması, senkronizasyonun `0 ms`'ye dönmesi, ses/altyazı yeniden algılanması ve hata halinde rollback davranışı.
  - Otomatik gizleme zamanlayıcısı (4 sn oynatma sırasında gizleme, menü açıkken gizlememe, duraklatıldığında görünür kalma, D-pad/dokunmatik ile yeniden açılma) ve WebView modunda Media3-özel kontrollerin gizlenmesi.
- Derleme ve kalite doğrulaması:
  - Tüm bridge + app unit/Robolectric testleri, `:app:assembleDebug` ve R8 etkin `:app:assembleRelease` derlemeleri çalıştırılacaktır.
