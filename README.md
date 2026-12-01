# The World Transition (Android)

Kilit ekranını kaydırıp ana ekrana geçtiğinizde **Zaman Durdurma (Time-Stop)** şok dalgası, negatif renk ters çevirme, Roma rakamlı saat halkası, merkez mercek kabarcıkları ve ses efektini telefonunuza ekleyen native Android uygulamasıdır.

> **Önemli Not:** Bu uygulama **canlı duvar kağıdı değildir**. Mevcut ana ekran ve kilit ekranı duvar kağıdınız korunur. (iOS üçüncü parti uygulamaların sistem kilit açma geçişine veya ekran üstü efekt katmanına erişmesine izin vermediği için bu uygulama Android 8.0+ içindir.)

## Çalışma Modları

1. **Sistem Kilidi Açılışında Üst Katman (Varsayılan):**
   - Telefonunuzun kendi kilit ekranını kaydırıp açtığınız anda (`ACTION_USER_PRESENT`) ana ekranın üzerinde dokunmaları engellemeyen tam ekran şok dalgası + saat halkası + ses efekti oynar.
2. **İnteraktif Kaydırmalı Kilit Ekranı:**
   - Ekran açıldığında parmağınızı yukarı kaydırırken **parmak hareketinizle birebir senkronize** piksel negatifleşmesi (Android 13+ AGSL GPU Shader / Android 8-12 ColorMatrix), şok dalgası ve ses efektiyle ana ekrana geçiş yapar.

## Özellikler

- **Canlı Kaydırma Simülatörü:** Uygulama içinden parmağınızla yukarı kaydırarak efekti ve sesi anında test edebilirsiniz.
- **Gerçek Ekranda Test Et:** İzinleri verdikten sonra tek tıkla gerçek telefon ekranında önizleme.
- **Ses Efekti:** Dahili `time_stop_sfx.wav` (Time-Stop bass drop + saat tikleri) veya telefonunuzdan seçeceğiniz özel `.mp3`/`.wav` dosyası.
- **Özelleştirme:** Süre (650–2000 ms), yoğunluk, 3 farklı renk paleti, saat halkası ve mercek kabarcığı katmanları.

## Telefona APK Olarak Kurma

1. **Android Studio ile (Önerilen):**
   - Android Studio'yu açın ve bu klasörü (`TheWorldTransition`) seçin.
   - Telefonunuzda USB Hata Ayıklama'yı açıp bilgisayara bağlayın ve **Run** butonuna basın (veya `Build > Build Bundle(s) / APK(s) > Build APK(s)` ile `.apk` alıp telefona atın).
2. **GitHub Actions ile (Bilgisayara Android Studio kurmadan):**
   - Klasörü bir GitHub reposuna yükleyin; `Build Debug APK` iş akışını çalıştırın ve üretilen `TheWorldTransition-debug-apk` dosyasını telefonunuza indirip kurun.
