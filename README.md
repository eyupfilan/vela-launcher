# Vela Launcher v1.0

Ultra hafif, gizlilik odaklı ve 120Hz akıcılık için sıfırdan yeniden yazılmış Android başlatıcı.

**Tasarım Felsefesi:**
- **Android One:** Ekranın ~%70'i nefes alan duvar kağıdı, `WallpaperColors` ile otomatik renk uyumu (Material You) ve gereksiz kalabalıktan arınmış sade düzen.
- **Windows Phone 8.1:** Sol hizalı ince tipografik saat, net tarih, canlı alarm/durum satırı ve başparmak odaklı erişim.
- **Fuchsia OS:** Yuvarlatılmış yarı saydam cam paneller, GPU destekli bulanıklık (`RenderEffect`, Android 12+), gerçek widget alanı ve yay fiziğine dayalı 1:1 parmak takipli geçişler.

> **Klasik dock yok. Uygulama çekmecesi yok. Ekranı dolduran dev yazı listesi yok.**

## Yenilikler (v1.0.0)
- **Kinetik Kenar Yayı (`EdgeArcView`):** Sağ veya sol kenardaki neredeyse görünmez ince çizgide parmağınızı kaydırdığınızda, Türkçe A–Z harf rayı ve o harfteki uygulamalar haptik titreşimle dairesel yay olarak açılır. Tek hareketle parmağınızı uygulama üzerinde bırakarak başlatabilirsiniz.
- **Odak Yayı (`FocalArcLayout`):** Yalnızca seçtiğiniz 4–6 odak uygulaması dock kutusu olmadan ekranın altındaki başparmak yayında süzülür. **Vela Studio**'dan anlık olarak **İkon**, **İkon+İsim** veya **Tipografi** moduna geçebilirsiniz.
- **Modüller & Gerçek Widget'lar (Sağa Kaydır):**
  - Canlı vektör halkalarla **RAM**, **Depolama** ve **Pil** durumu (Vela'nın kendi bellek ayak izi dahil).
  - Hızlı sistem kısayolları (**Wi-Fi**, **Bluetooth**, **Ses**, **Ekran**).
  - Gerçek Android **AppWidget** desteği (`+ Widget`, boyut değiştirme ve kaldırma).
- **Spotlight Komut Paleti (Yukarı Kaydır):**
  - Başparmak erişimli alt arama çubuğu.
  - Türkçe karakter duyarsız bulanık arama (`sarki` → `Şarkı`, `is` → `İş Bankası`).
  - **Dahili hesap makinesi** (`24*15` → `= 360`, dokununca kopyalar).
  - **Tümü / Odak / Gizli** filtreleri.
- **Vela Studio (Boş Alana Uzun Bas):** Duvar kağıdı, widget, vurgu rengi, kenar yayı tarafı (sağ/sol), odak görünümü, akıllı şerit ve GPU bulanıklık ayarları.

## Optimizasyon ve Güvenlik
- **`INTERNET` izni yoktur:** %100 çevrimdışı, sıfır takip, sıfır arka plan ağı.
- **Saf Kotlin + Custom Canvas/Views:** Jetpack Compose, Material Components veya ConstraintLayout yükü yoktur.
- **6 MB sert sınırlı squircle Bitmap `IconCache`:** İkonlar arka planda tek sefer render edilip bellekte sabit sınırla önbelleklenir (`onTrimMemory` destekli).
- **R8 Minification & Resource Shrinking:** Minimal APK boyutu ve hızlı soğuk açılış.

## APK İndirme ve Kurulum
1. GitHub'da **Actions** sekmesini açın.
2. En son **Build Vela Launcher APK** çalışmasına tıklayın.
3. **Artifacts** bölümünden `VelaLauncher-release-apk` dosyasını indirip ZIP içindeki `app-release.apk` dosyasını telefonunuza kurun.
4. Kurulumdan sonra **Ayarlar > Uygulamalar > Varsayılan uygulamalar > Ana ekran uygulaması** kısmından **Vela**'yı seçin.
