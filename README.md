# Onion Finder

Приложение за Android, което проверява .onion адреси и търси скрити адреси, линкове и текст в картинки.

**Състояние:** в разработка. Проверката на адрес и търсенето във файла на картинката работят. Търсенето в пикселите още не е направено.

## Какво прави

- **Адрес:** казва дали един .onion адрес (V3) е цял и без грешка. Показва колко знака липсват и кой знак не е позволен. Не проверява дали сайтът работи.
- **Картинка:** търси адреси, линкове, текст и файлове, скрити във файла на картинката (до 50 MB):
  - в метаданните (EXIF, XMP, коментари), след края на картинката и между данните
  - разкодира до 3 нива: base64, base32, hex, двоично, интервали и табове, Цезар, текст отзад напред
  - за всяка находка казва къде е, как е разкодирана и колко е сигурна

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

**Status:** in development. The address check and the search in the image file work. The search in the pixels is not made yet.

## What it does

- **Address:** tells whether a .onion address (V3) is complete and free of mistakes. Shows how many characters are missing and which character is not allowed. It does not check whether the site works.
- **Image:** searches for addresses, links, text and files hidden in the image file (up to 50 MB):
  - in the metadata (EXIF, XMP, comments), after the end of the image and among the data
  - decodes up to 3 levels: base64, base32, hex, binary, spaces and tabs, Caesar, reversed text
  - for every finding it says where it is, how it was decoded and how sure it is

If the app finds nothing, this does not mean that the image is clean.

The app does not open .onion sites, break passwords or correct wrong addresses. It has no internet permission.

## Build

You need JDK 17 and the Android SDK.

```powershell
.\gradlew.bat assembleDebug
```

## License

GPL-3.0, see [LICENSE](LICENSE).
