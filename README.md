# Vela Launcher

Ultra hafif, gizlilik odaklı ve 120Hz akıcılık için tasarlanmış Android başlatıcı.

**Tasarım Sentezi:**
- **Android One / Pixel:** Geniş, sakin duvar kağıdı alanı ve tam kenardan kenara (edge-to-edge) görünüm.
- **Windows Phone 8.1:** Sol hizalı ince tipografik saat, net başlık ve başparmak erişimli alt odak.
- **Fuchsia OS:** Yarı saydam **Akıllı Şerit** (canlı pil ve durum bilgisi) ve `SpringAnimation` tabanlı fiziksel geçişler.

## Özellikler (v0.1.0 Alpha)
- Sıfır internet izni (`INTERNET` izni yoktur, tamamen çevrimdışı ve güvenli)
- `LruCache` ikon önbelleği ile minimum RAM tüketimi ve akıcı kaydırma
- Yukarı kaydırarak uygulama çekmecesi, aşağı kaydırarak bildirim paneli açma
- Türkçe duyarlı anlık uygulama arama
- Uzun basma menüsü: **Dock'a ekle / çıkar**, **Uygulama bilgisi**, **Kaldır**

## APK İndirme ve Kurulum
1. GitHub'da **Actions** sekmesine gidin.
2. En son **Build Vela Launcher APK** çalışmasını açın.
3. **Artifacts** bölümünden `VelaLauncher-release-apk` dosyasını indirip ZIP içindeki `app-release.apk` dosyasını telefonunuza kurun.
4. Kurulumdan sonra **Ayarlar > Uygulamalar > Varsayılan uygulamalar > Ana ekran uygulaması** kısmından **Vela**'yı seçin.
