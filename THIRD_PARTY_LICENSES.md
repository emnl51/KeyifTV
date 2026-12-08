# KeyifTV — Üçüncü Parti Lisans ve Uyum Bildirimleri

Bu belge, KeyifTV CloudStream entegrasyonu ile birlikte kullanılan veya referans alınan üçüncü parti kütüphanelerin ve kaynak kodların lisans bilgilerini listeler.

| Bileşen / Kütüphane | Kaynak / Koordinat | Lisans | Kullanım Notu |
|---|---|---|---|
| **CloudStream (API Referansı)** | `https://github.com/recloudstream/cloudstream` (Commit `e8331f5d067547868a2aa6af966ba39c0918b2f3`) | **GNU GPL-3.0** | `:cloudstream-bridge` içindeki `MainAPI`, `BasePlugin`, `ExtractorApi` ve model uyumluluk yüzeyi referansı. |
| **NiceHttp** (`com.github.Blatzar:NiceHttp`) | `libs.nicehttp` (`v0.4.17`) | **MIT License** | CloudStream eklentilerinin kullandığı `Requests` HTTP istemci uyumluluğu. |
| **Jsoup** | `org.jsoup:jsoup` (`v1.18.3`) | **MIT License** | Sağlayıcı ve extractor HTML ayrıştırma desteği. |
| **AndroidX Media3** (`exoplayer`, `hls`, `dash`, `ui`, `datasource-okhttp`) | `androidx.media3:media3-*` (`1.5.1`) | **Apache License 2.0** | CloudStream doğrudan HLS/DASH/MP4 akışlarının oynatılması. |
| **OkHttp** | `com.squareup.okhttp3:okhttp` (`4.12.0`) | **Apache License 2.0** | Depo manifestleri, `.cs3` indirme, Media3 ve NiceHttp ağ katmanı. |
| **AndroidX / Jetpack / Room / DataStore / TV Material / Compose** | `androidx.*` | **Apache License 2.0** | Uygulama arayüzü, navigasyon, ayar saklama ve yerel önbellek. |
| **Kotlin & Kotlinx Coroutines / Serialization** | `org.jetbrains.kotlin*`, `org.jetbrains.kotlinx*` | **Apache License 2.0** | Dil çalışma zamanı, eşzamanlılık ve JSON serileştirme. |
| **Ktor Client & Coil** | `io.ktor:*`, `io.coil-kt.coil3:*` | **Apache License 2.0** | TMDB istemcisi ve görsel önbellekleme. |
| **Robolectric & JUnit4** | `org.robolectric:robolectric`, `junit:junit` | **MIT / EPL 1.0** | Yalnızca yerel JVM birim ve arayüz testleri (APK içine dahil edilmez). |

## GPL-3.0 Copyleft Dağıtım Uyarısı

CloudStream ana projesi **GNU General Public License v3.0 (GPL-3.0)** altındadır. `:cloudstream-bridge` uyumluluk katmanı CloudStream v3 eklenti API'leriyle ikili/kaynak uyumu sağlamak amacıyla `e8331f5d067547868a2aa6af966ba39c0918b2f3` sürüm yüzeyini takip eder.

**Birleştirilmiş APK veya AAB paketini üçüncü kişilere dağıtmadan önce**, GPL-3.0 lisanslı türev kod içerip içermediğiniz ve kaynak kod paylaşım yükümlülüklerinin doğup doğmadığı konusunda mutlaka hukuki inceleme yapılmalıdır.
