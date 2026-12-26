# Boxvi ve TorBox API kapsamı

**26 Aralık 2026** · [Resmî dokümantasyon](https://api.torbox.app/docs) · [OpenAPI 3.1.0](https://api.torbox.app/openapi.json) · [114 işlemin kaynak bağlantıları](TORBOX-API.md)

Boxvi, TorBox hesabındaki dosyaları bulmaya, oynatmaya ve cihaza kaydetmeye odaklanıyor. Mevcut sürümde API anahtarıyla giriş yapılabiliyor. Telefondan TV'ye geçince uzun bir anahtarı kumandayla girmek gerekiyor. Büyük arşivlerde de arama, telefona yüklenmiş sayfalarla sınırlı. **Önce TV girişini, hesap genelinde aramayı ve kuyruğu tamamlamayı öneriyorum.**

## Sayılar neyi ifade ediyor?

| Ölçü | Sonuç |
|---|---:|
| Benzersiz URL yolu | 103 |
| HTTP yöntemi ve yol çifti | 114 |
| Boxvi'nin çağırdığı işlem | 17 |
| Çağrılmayan güncel işlem | 94 |
| TorBox'ın kullanımdan kaldırdığı işlem | 3 |
| Ayar modelinde adı ve temel türü eşleşen alan | 62 / 62 |

Aynı yola yapılan GET ve POST iki ayrı işlem sayıldı. 17 işlem, 111 güncel işlemin yaklaşık %15,3'ü. Bu oran kullanıcı özelliklerinin tamamlanma yüzdesini göstermez. Örneğin 62 ayar aynı PUT üzerinden güncelleniyor. Diğer yönde, torrent ekleme çağrısı var ama dosya yükleme seçeneği yok.

Bu inceleme TorBox'ın yayımladığı ana v1 API tanımıyla sınırlı. Atlasın 114 yöntem ve yol başlığı şemayla eşleşti. [Kütüphane isteği](../core/src/lib.rs), [servis yolları](../core/src/services.rs), [oturum ve komutlar](../core/src/runtime.rs), [ayarlar](../core/src/settings.rs) ve [ekran akışı](../core/src/flow.rs) incelendi. Denetim gerçek hesaba bağlanmadı. Özelliklerin geçmişte hangi gerekçeyle ertelendiğini kod tek başına kanıtlamaz. Aşağıdaki gerekçeler mevcut tasarım ve resmî sözleşme üzerinden yapılan değerlendirmedir.

## Bugün hangi akışlar çalışacak şekilde kodlanmış?

| Akış | Çağrılan işlemler | Sınır |
|---|---|---|
| Kütüphane | GET `downloads/mylist` | Üç kaynak birlikte, 50'şer kayıt. Arama yerel. |
| Hesap ve ayarlar | GET `user/me?settings=true`, PUT `user/settings/editsettings` | Ayarların alan adları ve türleri eşleşiyor. Hesap planına göre kabul edilen değerler ayrıca denenmeli. |
| Etkinlik | GET `notifications/mynotifications`, `integration/jobs`, `rss/getfeeds` | Bildirimleri, işleri ve akışları listeliyor. |
| Ekleme | POST `torrents/createtorrent`, `usenet/createusenetdownload`, `webdl/createwebdownload` | Magnet, NZB bağlantısı ve web adresi. |
| Dosyalar | GET `myitem` ve GET `requestdl`, her biri `torrents/`, `usenet/`, `webdl/` altında | Altı işlem. Tek dosyaya geçici bağlantı alınıyor. Oynatma Android oynatıcısına bağlı. |
| Denetim | POST `torrents/controltorrent`, `usenet/controlusenetdownload` | Torrent için sürdürme ve eşleri yeniden arama. Usenet için duraklatma ve sürdürme kodu var. |

## İlk sıradaki beş eksik işlem

Yolların başına `https://api.torbox.app/v1/api/` gelir. Bu tablo bir geliştirme önerisidir. Yeni çağrılar bu değişiklikte uygulamaya eklenmedi.

| Sıra | Yöntem ve yol | Kullanıcıya etkisi ve uygulama koşulu |
|---|---|---|
| 1 | [GET user/auth/device/start](https://api.torbox.app/docs#/User/start_device_code_authorization_process) | TV'de altı basamaklı kod ve doğrulama adresi göster. API anahtarını QR içine koyma. TorBox ilk adım için anahtar istemiyor. |
| 2 | [POST user/auth/device/token](https://api.torbox.app/docs#/User/get_token_from_device_code_process) | Kullanıcı onayını `device_code` ile, sunucunun döndürdüğü `interval` ve süre sınırı içinde sorgula. İptalde ve zaman aşımında dur. Onaydan sonra anahtarı yalnızca kullanıcı isterse Android Keystore ile koru. İki adım birlikte teslim edilmeli. |
| 3 | [GET downloads/search](https://api.torbox.app/docs#/Downloads/search_downloads) | Tüm hesaptaki aktarım ve dosya adlarında ara. Kullanıcı aramayı gönderdiğinde `query` (1–200 karakter), `offset` ve `limit` ile ayrı bir sonuç listesi üret. Yerel sonuçları ve sayfalama konumunu koru. İnternette içerik aramaz. |
| 4 | [GET queued/getqueued](https://api.torbox.app/docs#/Queued/get_queued_downloads) | Etkinlikte gerçek kuyruğu göster. Tüm türler için `type=torrent`, `usenet` ve `webdl` ile üç ayrı istek gerekir. Tekil `id` ile cevap nesne, listelemede dizidir. |
| 5 | [POST queued/controlqueued](https://api.torbox.app/docs#/Queued/control_queued_downloads) | Seçili işi `queued_id` ve `operation=start` ile başlat. Toplu başlatma desteklenmiyor. Silme ayrı onay gerektirmeli. Önce salt okunur kuyruk görünümünü doğrula. |

## İkinci aşama

| Kullanım | Gerekli çağrı veya mevcut çağrıdaki değişiklik |
|---|---|
| RSS içeriğini açma | [GET rss/getfeeditems](https://api.torbox.app/docs#/RSS%20Feeds/get_rss_feed_items) için akış kimliğini koru. Yanıt 10.000 öğeye kadar çıkabiliyor. Büyük yanıtları sınırlı bellekle işle. |
| Bulut işinde ayrıntı | [GET integration/job/{job_id}](https://api.torbox.app/docs#/Integrations/get_specific_job) ile seçilen işi izle. Liste yanıtı zaten durum ve ilerleme içeriyor. Önce bunları göster. DELETE işin durumuna göre iptal veya kalıcı silme yapıyor. |
| Web adresi ve bildirimler | [GET webdl/hosters](https://api.torbox.app/docs#/Web%20Downloads%20%28Debrid%29/get_hoster_list) servis bilgisini gösterir. [POST notifications/clear/{id}](https://api.torbox.app/docs#/Notifications/clear_single_notification) bildirimi kalıcı olarak kaldırır. Okundu işareti gibi otomatik tetikleme. |
| Dosyadan ekleme | [Torrent](https://api.torbox.app/docs#/Torrents/create_torrent) ve [Usenet](https://api.torbox.app/docs#/Usenet/create_usenet_download) oluşturma yollarında `file` alanı var. Android belge seçiciden .torrent veya .nzb oku, boyut sınırını ve multipart isteğini Rust yönetir. Web dahil üç ekleme yolunda `as_queued`, `add_only_if_cached` ve `name` destekleniyor. |
| Sepetten toplu kaydetme | Her sağlayıcı için `POST {torrents,usenet,webdl}/requestdl/batch`. Dosyaları önce sağlayıcı ve aktarım kimliğine göre grupla. Tek istekte farklı aktarımları birleştirme. Android hedef klasörü, sıra, iptal ve kısmi hata yönetimi de gerekir. GET ve POST seçeneklerinden biri yeterli. |
| Büyük arşivler | `GET tags/mytags`, mevcut `downloads/mylist` çağrısında etiket ve durum filtreleri. Önbellek sorgusu için her sağlayıcının `checkcached` yolundan bir yöntem seç. |
| Gelişmiş oynatma | [GET stream/createstream](https://api.torbox.app/docs#/Stream/create_stream) ve [GET stream/getstreamdata](https://api.torbox.app/docs#/Stream/get_stream_data) ile ses, altyazı ve çözünürlük seçimi. TorBox bu akışı **Pro** planıyla sınırlıyor. Mevcut doğrudan bağlantıyla oynatma korunmalı. |

## Kapsamı sınırlama nedenleri ve gözlenen tutarsızlıklar

- [Birleşik liste](https://api.torbox.app/docs#/Downloads/get_download_list) üç sağlayıcının kayıtlarını döndürüyor. Ayrıca üç ayrı `mylist` çağrısı yapmak aynı kayıtları yeniden getirir. GET ve POST çeşitleri, senkron ve asenkron ekleme yolları da alternatif sunuyor.
- [Torrent denetiminde](https://api.torbox.app/docs#/Torrents/control_torrent) belgelenen seçenekler `reannounce`, `resume`, `delete`. Torrent için `pause` varsayılmamalı. [Web denetimi](https://api.torbox.app/docs#/Web%20Downloads%20%28Debrid%29/control_web_download) yalnızca kalıcı silme sağlıyor. Gövde anahtarı `webdl_id`, web indirme bağlantısındaki alan `web_id`.
- [Usenet denetiminde](https://api.torbox.app/docs#/Usenet/control_usenet_download) açıklama yalnızca silmeyi, gövdenin `operation` tanımı ayrıca `pause` ve `resume` seçeneklerini belirtiyor. Bu iki işlem kontrollü bir test hesabında doğrulanmalı. Silme ile geri dönüş yapılmamalı.
- `requestdl` çağrıları anahtarı sorgu parametresinde bekliyor. URL'ler, geçici medya bağlantıları, cihaz kodları ve hata gövdeleri günlüklere veya raporlara girmemeli. Dosya modelindeki `infected` işareti için görüntüleme ve kaydetme öncesinde ayrıca koruma önerilir.
- Satıcı hesapları, faturalama, yönlendirmeler, sohbet asistanı ve başka servislerin OAuth kayıtları ayrı iş akışlarıdır. Hesap silme, API anahtarı yenileme ve sağlayıcı parolası sıfırlama gibi işlemler giriş için gerekmiyor. Özellikle `user/refreshtoken` mevcut API anahtarını değiştirir.
- Eski `GET torrents/getqueued`, `POST torrents/controlqueued` ve `POST integration/dropbox` kullanımdan kaldırıldı. Kuyruk için yukarıdaki güncel yollar kullanılmalı.

## Yeniden doğrulama

Depo kökünde aşağıdaki komutları çalıştırabilirsin. Atlas karşılaştırması için ikinci komuta `--atlas /dosya/yolu/Boxvi_TorBox_API_Atlas_Tam.md` eklenebilir.

```sh
curl -fsSL https://api.torbox.app/openapi.json -o openapi.json
python3 scripts/audit-api.py openapi.json --report docs/TORBOX-API.md
```

Betik elle tutulan istek listesini şemayla karşılaştırır. Yöntemleri, zorunlu sorgu parametrelerini, gövde alanlarını, içerik türlerini, ayar adlarını ve türlerini, 11 GET yanıtının kullanılan alanlarını denetler. Yeni Rust çağrıları eklendiğinde betikteki liste de güncellenmeli. API anahtarı gerekmez.
