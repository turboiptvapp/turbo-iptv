# TURBO IPTV — Android 0.1
Android Studio ile bu klasörü açın, JDK 17 ve Android SDK 35 kurun, Gradle senkronizasyonu yapın. Run ile cihazda deneyin. Build APK ile APK oluşturabilirsiniz. Bu kaynak kodu burada derlenmedi veya cihazda test edilmedi.

Mevcut prototip: HTTPS M3U listesi, kanal seçimi, doğrudan HTTPS yayın ve Media3/HLS oynatma. Android TV başlatıcı kaydı vardır; kumanda ve TV görünümü test edilmemiştir. Yalnızca yetkili yayınları kullanın. HTTP bağlantıları güvenlik için kapalıdır.

Henüz yok: Xtream Codes, EPG, favoriler, film/dizi kategorileri, güvenli kimlik bilgisi saklama, lisans sunucusu, ödeme, diğer platformlar. Üretim öncesi hata yönetimi, TV tasarımı ve güvenlik testleri gerekir.

Lisans planı: sunucuda hesap/cihaz kaydı ve UTC başlangıç zamanı; 7 günlük deneme; mağaza ödeme doğrulaması; sunucu imzalı süreli erişim; yönetici paneli. İstemci saatine güvenilmemeli. Google Play ve Apple mağaza ödeme kuralları yayın öncesi doğrulanmalı.

## v1.5
Sunucu kodu (boş başlangıç) veya Xtream URL ile giriş; 030 yerel eşleştirmesi. Dört renkli ana ekran, abonelik tarihi ve 7/3/2/1 gün uyarıları (günde bir). Merkezi yönetim paneli bu pakette yoktur. HTTP sunucularında kimlik bilgileri şifrelenmez. GitHub Actions ile derleyip cihazda test edin.

Açılış: Thunder Intro, ayarlardan ses kapatma, kayıtlı hesapla doğrudan yükleme ekranı ve aşama yüzdeleri.
