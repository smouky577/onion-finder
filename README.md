# Onion Finder

Приложение за Android, което проверява .onion адреси и ще търси скрити адреси, линкове и текст в картинки.

**Състояние:** в разработка. Проверката на адрес работи. Търсенето в картинка още не е направено.

## Какво прави

- **Адрес:** казва дали един .onion адрес (V3) е цял и без грешка. Показва колко знака липсват и кой знак не е позволен. Не проверява дали сайтът работи.
- **Картинка** (предстои): ще търси скрито съдържание във файла и в пикселите.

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

An Android app that checks .onion addresses and will search images for hidden addresses, links and text.

**Status:** in development. The address check works. The image search is not made yet.

## What it does

- **Address:** tells whether a .onion address (V3) is complete and free of mistakes. Shows how many characters are missing and which character is not allowed. It does not check whether the site works.
- **Image** (coming): will search for hidden content in the file and in the pixels.

The app does not open .onion sites, break passwords or correct wrong addresses. It has no internet permission.

## Build

You need JDK 17 and the Android SDK.

```powershell
.\gradlew.bat assembleDebug
```

## License

GPL-3.0, see [LICENSE](LICENSE).
