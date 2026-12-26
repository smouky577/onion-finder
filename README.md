# Secret Finder

Приложение за Android, което проверява .onion адреси и търси скрити адреси, линкове и текст в картинки, страници и текстови файлове. Може и да скрие адрес или текст в страница.

## Свали приложението

Готовият файл е в [Releases](https://github.com/smouky577/secret-finder/releases). Свали `SecretFinder-v<версия>.apk` и го отвори на телефона. Android ще поиска разрешение за инсталиране извън магазина. Трябва Android 8.0 или по-нов.

## Какво прави

- **Провери:** казва дали един .onion адрес (V3) е цял и без грешка. Показва колко знака липсват и кой знак не е позволен. Не проверява дали сайтът работи.
- **Картинка:** търси адреси, линкове, текст и файлове, скрити в картинката (до 50 MB):
  - в метаданните (EXIF, XMP, коментари), след края на картинката и между данните
  - в най-младшия бит на пикселите (LSB), в 24 комбинации, при PNG, BMP и WebP без загуба
  - QR и баркодове, и с обърнати цветове
  - разкодира до 3 нива: base64, base32, hex, двоично, интервали и табове, Цезар, текст отзад напред
  - за всяка находка казва къде е, как е разкодирана и колко е сигурна
  - изгледи за окото: всеки цветен канал, всеки бит и силно осветени тъмни места
  - приема и запазена HTML страница или текстов файл; показва и картинките, вградени в кода на страницата
- **Линк:** сваля страница, текстов файл или картинка (до 20 MB) и търси вътре:
  - във видимия и скрития текст, коментарите, всички атрибути, скриптовете, стиловете, `.js` и `.css` файловете от същия сайт и `data:` адресите
  - в интервалите и табовете като битове, в целия файл и в края на редовете
  - в картинките от страницата, които избереш (най-много 20 наведнъж), и във вградените в самия код
  - изгледи за окото и тук, защото приложението не чете текст, нарисуван в картинка
  - в намерен линк търси само ако натиснеш „Търси и в него“
- **Скрий:** скрива адрес или текст в HTML страница или текстов файл от телефона, или в копие на страница от https линк:
  - в `data-*` или `onclick` на избран елемент (base64), в невидима зона върху картинка, в HTML коментар (чист или base64), с интервали и табове в края на редовете
  - в текстов файл само с интервали и табове; `onclick` и зоната са само за адреси
  - грешен .onion адрес не се скрива
  - преди запис показва какво точно се добавя и на кой ред; оригиналът не се променя, записва се нов файл
  - после търси в новия файл и казва дали скритото се намира и е същото
  - това е скриване, не защита: всеки, който погледне кода, може да го намери

Ако приложението не намери нищо, това не значи, че няма нищо скрито.

Приложението не показва сайтове, не изпълнява JavaScript, не разбива пароли и не поправя грешни адреси.

## Интернет и Tor

- Интернетът се ползва само в „Линк“, за „Търси и в него“ и в „Скрий“, когато сваляш копие от https линк или картинка от него. Избраните от телефона файлове не се качват никъде.
- Обикновеният сайт вижда IP адреса на телефона.
- .onion се сваля само през [Orbot](https://orbot.app), ако работи на телефона (SOCKS прокси 127.0.0.1:9050). Всичко от .onion страница също минава през Tor. Без Orbot запази файла от Tor Browser и го избери в „Картинка“.
- Адреси от телефона и домашната мрежа не се отварят. За `http://` първо пита.

## Билд

Трябват JDK 17 и Android SDK.

```powershell
.\gradlew.bat assembleDebug
```

## Лиценз

GPL-3.0, виж [LICENSE](LICENSE).

---

# Secret Finder

An Android app that checks .onion addresses and searches images, pages and text files for hidden addresses, links and text. It can also hide an address or a text in a page.

## Download the app

The ready file is in [Releases](https://github.com/smouky577/secret-finder/releases). Download `SecretFinder-v<version>.apk` and open it on the phone. Android will ask for permission to install from outside the store. Android 8.0 or newer is needed.

## What it does

- **Check:** tells whether a .onion address (V3) is complete and free of mistakes. Shows how many characters are missing and which character is not allowed. It does not check whether the site works.
- **Image:** searches for addresses, links, text and files hidden in the image (up to 50 MB):
  - in the metadata (EXIF, XMP, comments), after the end of the image and among the data
  - in the lowest bit of the pixels (LSB), in 24 combinations, for PNG, BMP and lossless WebP
  - QR codes and barcodes, also with inverted colours
  - decodes up to 3 levels: base64, base32, hex, binary, spaces and tabs, Caesar, reversed text
  - for every finding it says where it is, how it was decoded and how sure it is
  - views for the eye: every colour channel, every bit and much brighter dark places
  - also accepts a saved HTML page or a text file, and lists the images written inside the code of the page
- **Link:** downloads a page, a text file or an image (up to 20 MB) and searches in it:
  - in the visible and hidden text, comments, all attributes, scripts, styles, the `.js` and `.css` files from the same site and `data:` addresses
  - in spaces and tabs as bits, in the whole file and at the ends of the lines
  - in the images from the page that you choose (at most 20 at a time), and in the ones written inside the code itself
  - views for the eye here too, because the app does not read text drawn in an image
  - searches in a found link only if you tap "Search in it too"
- **Hide:** hides an address or a text in an HTML page or a text file from the phone, or in a copy of a page from an https link:
  - in `data-*` or `onclick` of an element that you choose (base64), in an invisible zone on an image, in an HTML comment (plain or base64), with spaces and tabs at the ends of the lines
  - in a text file only with spaces and tabs; `onclick` and the zone are only for addresses
  - a wrong .onion address is not hidden
  - before saving it shows exactly what is added and on which line; the original does not change, a new file is saved
  - then it searches the new file and says whether the hidden part is found and is the same
  - this is hiding, not protection: anyone who looks at the code can find it

If the app finds nothing, this does not mean that nothing is hidden.

The app does not show sites, run JavaScript, break passwords or correct wrong addresses.

## Internet and Tor

- The internet is used only in "Link", for "Search in it too", and in "Hide" when you download a copy from an https link or an image from it. Files chosen from the phone are not uploaded anywhere.
- An ordinary site sees the IP address of the phone.
- .onion is downloaded only through [Orbot](https://orbot.app), if it is running on the phone (SOCKS proxy 127.0.0.1:9050). Everything from a .onion page also goes through Tor. Without Orbot, save the file from Tor Browser and choose it in "Image".
- Addresses of the phone and the home network are not opened. For `http://` it asks first.

## Build

You need JDK 17 and the Android SDK.

```powershell
.\gradlew.bat assembleDebug
```

## License

GPL-3.0, see [LICENSE](LICENSE).
