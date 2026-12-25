# Onion Finder

Приложение за Android, което проверява .onion адреси и търси скрити адреси, линкове и текст в картинки.

## Свали приложението

Готовият файл е в [Releases](https://github.com/smouky577/onion-finder/releases). Свали `OnionFinder-v<версия>.apk` и го отвори на телефона. Android ще поиска разрешение за инсталиране извън магазина. Трябва Android 8.0 или по-нов.

## Какво прави

- **Адрес:** казва дали един .onion адрес (V3) е цял и без грешка. Показва колко знака липсват и кой знак не е позволен. Не проверява дали сайтът работи.
- **Картинка:** търси адреси, линкове, текст и файлове, скрити в картинката (до 50 MB):
  - в метаданните (EXIF, XMP, коментари), след края на картинката и между данните
  - в най-младшия бит на пикселите (LSB), в 24 комбинации, при PNG, BMP и WebP без загуба
  - QR и баркодове, и с обърнати цветове
  - разкодира до 3 нива: base64, base32, hex, двоично, интервали и табове, Цезар, текст отзад напред
  - за всяка находка казва къде е, как е разкодирана и колко е сигурна
  - изгледи за окото: всеки цветен канал, всеки бит и силно осветени тъмни места

Ако приложението не намери нищо, това не значи, че картинката е чиста.

Приложението не отваря .onion сайтове, не разбива пароли и не поправя грешни адреси. Няма разрешение за интернет.

## Билд

Трябват JDK 17 и Android SDK.

```powershell
.\gradlew.bat assembleDebug
```

## Лиценз

GPL-3.0, виж [LICENSE](LICENSE).

---

# Onion Finder

An Android app that checks .onion addresses and searches images for hidden addresses, links and text.

## Download the app

The ready file is in [Releases](https://github.com/smouky577/onion-finder/releases). Download `OnionFinder-v<version>.apk` and open it on the phone. Android will ask for permission to install from outside the store. Android 8.0 or newer is needed.

## What it does

- **Address:** tells whether a .onion address (V3) is complete and free of mistakes. Shows how many characters are missing and which character is not allowed. It does not check whether the site works.
- **Image:** searches for addresses, links, text and files hidden in the image (up to 50 MB):
  - in the metadata (EXIF, XMP, comments), after the end of the image and among the data
  - in the lowest bit of the pixels (LSB), in 24 combinations, for PNG, BMP and lossless WebP
  - QR codes and barcodes, also with inverted colours
  - decodes up to 3 levels: base64, base32, hex, binary, spaces and tabs, Caesar, reversed text
  - for every finding it says where it is, how it was decoded and how sure it is
  - views for the eye: every colour channel, every bit and much brighter dark places

If the app finds nothing, this does not mean that the image is clean.

The app does not open .onion sites, break passwords or correct wrong addresses. It has no internet permission.

## Build

You need JDK 17 and the Android SDK.

```powershell
.\gradlew.bat assembleDebug
```

## License

GPL-3.0, see [LICENSE](LICENSE).
