# Saf Media3 Yerleşik Alt Kontrol Düzeni ve Sadeleştirilmiş Üst Bar Planı

Bu güncelleme, oynatıcı ekranının alt kısmındaki tüm özel arayüz çubuklarını ve bildirimleri kaldırarak alt alanı tamamen Media3 oynatıcının kendi varsayılan butonlarına ve ilerleme çubuğuna bırakır. Sağ üst köşedeki özel `Altyazı / Ses` butonu kaldırılarak yalnızca `Kaynaklar` ve `Sezon & Bölümler` butonları korunur; böylece alt oynatıcı ses, altyazı ve ayar kontrollerini yerel olarak üstlenir.

## Kullanıcı İncelemesi ve Kritik Kararlar

> [!IMPORTANT]
> Etkileşimli soru aşamasında verdiğiniz yanıtlara göre aşağıdaki tasarım kararları kesinleştirilmiştir:

- **Onaylanan Karar 1 — Varsayılan Tüm Media3 Butonları**: Media3 oynatıcının kendi yerleşik kontrol menüsündeki tüm varsayılan butonlar (oynat/duraklat, ileri/geri sar, önceki/sonraki, ayarlar/ses/kalite, altyazı seçimi ve zaman çubuğu) gizlenmeden açık bırakılır.
- **Onaylanan Karar 2 — Sağ Üst Menü Sadeleştirmesi**: Sağ üst köşede yalnızca `Kaynaklar` ve dizilerde `Sezon & Bölümler` butonları kalır; ayrı `Altyazı / Ses` butonu üst bardan kaldırılır.
- **Onaylanan Karar 3 — Alt Bölgede Sıfır Özel Çubuk**: Alt kısımda Media3'ün kendi kontrol çubuğu dışında hiçbir özel durum şeridi veya ek bilgi çubuğu gösterilmez (Web oynatıcı ve fragman modları dahil).

## 1. Genel Bakış ve Temel Konsept

- **Ne Yapar**: Media3 `PlayerView` kontrol çubuğunu varsayılan tüm düğmeleriyle görünür kılar, sağ üstten `Altyazı / Ses` butonunu çıkarır ve alt tarafta Compose tabanlı tüm ek durum/bildirim katmanlarını kaldırır.
- **Hedef Kitle / Kullanım Bağlamı**: Media3'ün yerel Android TV kontrol çubuğuna (zaman çubuğu, ayarlar/ses/altyazı menüleri ve oynatma düğmeleri) alışık olan ve alt alanda sadece oynatıcının kendi kontrollerini görmek isteyen TV kumandası kullanıcıları.
- **Temel Kazanım**: Çift kontrol karmaşası olmadan tamamen saf, yerel Media3 oynatma deneyimi ve sadeleştirilmiş üst kaynak/bölüm erişimi.

## 2. Kullanıcı Deneyimi ve Görsel Tasarım

- **Temel Kullanıcı Akışları**:
  1. **Media3 Doğrudan Oynatım Açılışı**: Kontrol arayüzü açıldığında alt kısımda Media3'ün varsayılan kontrol düzeni (zaman çubuğu, süre bilgisi, ayarlar/ses, altyazı, oynatma düğmeleri) tam işlevsel şekilde belirir; ilk kumanda odağı zaman çubuğu üzerinde başlar.
  2. **Ses, Altyazı ve Oynatma Hızı Kontrolleri**: Kullanıcı Media3'ün kendi yerleşik ayarlar ve altyazı butonlarını kullanarak ses parçası, video kalitesi, altyazı ve oynatma hızını doğrudan Media3 menüsünden yönetir.
  3. **Sağ Üst Kaynak ve Bölüm Erişimi**: Kullanıcı yukarı tuşuyla üst bara çıktığında sol tarafta `Geri` butonu ve başlık/kalite bilgilerini, sağ tarafta ise yalnızca `Kaynaklar` ve (dizilerde) `Sezon & Bölümler` butonlarını görür; bu butonlar sağ kenar çekmecesini açar.
  4. **Web Oynatıcı / Fragman Modu**: Doğrudan akış dışı kaynaklarda alt bölüm tamamen boş bırakılır; kaynak ve başlık bilgisi yalnızca üst başlık şeridinde yer alır.
- **Görsel Kimlik ve Tema**:
  - *Estetik Yönelim*: Yalın, yerel Android TV Media3 odaklı koyu arayüz; yalnızca üst şerit ve sağ çekmecelerde Keyif TV Amber (`#F59E0B`) odak çerçeveleri.
  - *Renk Paleti ve Atmosfer*: Üstte okunaklılığı sağlayan yumuşak obsidyen gradyan perdeleme (`#0B0E14`), alt kısımda yalnızca Media3'ün kendi kontrol yüzeyi ve amber renkli zaman çubuğu.
  - *Bileşen Düzeni ve Yerleşim*:
    - Üst-Sol: `Geri` butonu, medya başlığı, `Sxx Byy` ve kalite rozetleri, aktif kaynak ve izleme süresi satırı.
    - Üst-Sağ: `Kaynaklar` ve (diziler için) `Sezon & Bölümler` butonları.
    - Alt Alan: Yalnızca Media3 yerleşik oynatıcı arayüzü (ek Compose çubuğu veya alt bildirim yok; olası kaynak geri dönüş uyarısı gerekirse üst orta alana taşınır).
- **Etkileşimli Geri Bildirim ve Hareket**:
  - Üst bar ve Media3 yerel kontrol çubuğu aynı hareketsizlik zamanlayıcısıyla birlikte görünür ve gizlenir.
  - Sağ üst çekmece (`Kaynaklar` veya `Sezon & Bölümler`) açıldığında Media3 kontrol çubuğu ve odağı geçici olarak kilitlenip gizlenir; çekmece kapandığında odak açıldığı butona döner.

## 3. Temel Ürün Kararları ve Ödünleşimler

- **Karar 1 — Tüm Varsayılan Media3 Butonlarının Açılması**:
  - *Seçilen Yaklaşım*: Media3 oynatıcı görünümünde `exo_settings`, `exo_subtitle`, önceki/sonraki, geri/ileri sar ve oynat butonlarının gizlenmesine yönelik tüm kısıtlamalar kaldırılır; yalnızca altyazı stil görünümü ve Keyif TV Amber zaman çubuğu rengi korunur.
  - *Neden*: Kullanıcının Media3 oynatıcıda alışık olduğu ses, altyazı, hız ve oynatma düğmelerinin eksiksiz sunulması.
- **Karar 2 — Sağ Üstte Yalnızca Kaynaklar ve Sezon & Bölümler**:
  - *Seçilen Yaklaşım*: Üst sağdaki `Altyazı / Ses` butonu kaldırılır; CloudStream sunucu/sağlayıcı geçişleri için `Kaynaklar`, dizi bölüm geçişleri için `Sezon & Bölümler` korunur.
  - *Neden*: Ses ve altyazı kontrolleri Media3'ün kendi alt menüsünde yer aldığı için üstteki yineleyen buton gereksiz kalabalığı önlemek üzere çıkarılır.
- **Karar 3 — Alt Bölgede Özel Çubuk Olmaması**:
  - *Seçilen Yaklaşım*: Alt kısımda bulunan özel durum çubuğu ve Media3 parça özet satırı kaldırılır; kaynak geri dönüş uyarısı gerekirse alt kısım yerine üst orta bildirim alanında gösterilir.
  - *Neden*: Alt alanın her oynatıcı modunda yalnızca oynatıcının kendi arayüzüne ait olmasını sağlar.

## 4. Teknik Mimari ve Veri Stratejisi *(Teknik Referans)*

- **Bileşen ve Odak Akışı Diyagramı**:

```
┌────────────────────────────────────────────────────────────────────────────┐
│ TvPlayerScreen (Oynatıcı Ekranı ve Kumanda Yönlendiricisi)                 │
├────────────────────────────────────────────────────────────────────────────┤
│                                                                            │
│  ┌──────────────────────────────────────────────────────────────────────┐  │
│  │ Üst Katman (controlsVisible == true)                                 │  │
│  │  • Sol: [Geri] · Başlık · [Sxx Byy] · [Kalite] · Aktif Kaynak Özeti  │  │
│  │  • Sağ: [Kaynaklar]   [Sezon & Bölümler]                             │  │
│  └──────────────────────────────────────────────────────────────────────┘  │
│                       ▲                            ▲                       │
│         Yukarı (Up)   │                            │ Kapat / Geri          │
│                       ▼                            ▼                       │
│  ┌───────────────────────────────────┐   ┌──────────────────────────────┐  │
│  │ Saf Media3 Yerleşik Kontrol Çubuğu│   │ Sağ Kenar Çekmece Menüsü     │  │
│  │ (Alt bölgede tek bileşen)         │   │  • Kaynaklar & Sağlayıcılar  │  │
│  │  • Zaman Çubuğu (İlk odak)        │   │  • Sezon & Bölümler          │  │
│  │  • Tüm Varsayılan Butonlar Açık   │   │    (Önceki/Sonraki dahil)    │  │
│  │    (Oynat, Sar, Ayarlar, Altyazı) │   └──────────────────────────────┘  │
│  └───────────────────────────────────┘                                     │
│                                                                            │
│  * Alt kısımda özel Compose durum çubuğu veya ek bildirim şeridi yok       │
└────────────────────────────────────────────────────────────────────────────┘
```

- **Durum ve Etkileşim Eşlemesi**:
  - *Media3 Varsayılan Kontrol Yapılandırması*: `PlayerView` üzerinde yerleşik denetleyici tam varsayılan düğme setiyle (`useController = true`) açık bırakılır; yalnızca üst Compose katmanı görünürlüğü ve çekmece odak kilidi eşzamanlı yönetilir.
  - *İlk Odak ve D-Pad Geçişi*: Kontroller açıldığında zaman çubuğu odağı alır; medya butonları ile üst bar arasında yukarı/aşağı geçişler korunur ve zaman çubuğunda `OK/Enter` tuşu oynat/duraklat işlevini sürdürür.
  - *Üst Bar ve Çekmece Durumu*: Sağ üstte yalnızca `Kaynaklar` ve dizilerde `Sezon & Bölümler` tetikleyicileri oluşturulur; alt taraftaki özel durum bileşenleri oynatıcı ekranından tamamen kaldırılır.
