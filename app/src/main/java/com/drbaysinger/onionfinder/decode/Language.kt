package com.drbaysinger.onionfinder.decode

/**
 * Decides whether a text means something in Bulgarian or English, by common words.
 * Every known word is evidence: the longer it is, the less likely it is to appear by chance.
 */
object Language {
    /** For text from its own field, or decoded in a way that could hardly give text by chance. */
    const val NORMAL = 10.0

    /** For text cut out of binary data, and for Caesar, where 25 attempts are made on every text. */
    const val STRICT = 22.0

    fun isMeaningful(text: String, threshold: Double) = score(text) >= threshold

    /** Bits of evidence, or 0 when too small a part of the text is known. */
    fun score(text: String): Double {
        var bits = 0.0
        var letters = 0
        var known = 0
        val seen = HashSet<String>()
        var start = -1
        for (i in 0..text.length) {
            val inside = i < text.length && text[i].isLetter()
            if (inside && start < 0) start = i
            if (!inside && start >= 0) {
                val length = i - start
                letters += length
                if (length <= 24) {
                    val word = text.substring(start, i).lowercase()
                    if (isKnown(word)) {
                        known += length
                        if (length >= 3 && seen.add(word)) bits += length * 4.7 - 7.6
                    }
                }
                start = -1
            }
        }
        val needed = if (letters < 60) 0.5 else 0.3
        return if (letters > 0 && known >= letters * needed) bits else 0.0
    }

    private fun isKnown(word: String): Boolean {
        if (word in words) return true
        if (word.length < 5) return false
        val endings = if (word[0] in 'a'..'z') englishEndings else bulgarianEndings
        return endings.any { word.endsWith(it) && word.length - it.length >= 3 && word.dropLast(it.length) in words }
    }

    private val englishEndings = listOf("s", "es", "ed", "d", "ing", "ly", "er")
    private val bulgarianEndings = listOf("та", "то", "те", "ът", "ят", "а", "я", "и", "е", "о", "ите", "ата")

    private val words: Set<String> = """
        a i of to in is it at on or as an by be we he if my up so no do me go us am
        the and for are but not you all any can had her was one our out day get has him his how man new now old see two way who
        its let put say she too use that with have this will your from they know want been good much some time very when come here
        just like long make many more only over such take than them well were what year also back call each even find first give
        hand high keep last left life live look made most move must name need next open part play right said same seem side small
        still tell turn under until while work world would write about after again before being below between both could every
        found great house large later little never other people place point should show since sound start stop story study their
        there these thing think those three through together water where which without word another answer around because begin
        better change close early earth enough example eyes family father follow food four five six seven eight nine ten group
        head hear heard home idea important it's kind land learn letter light line list might mile money mother mountain near
        night number often own page paper picture plant question quick quickly read really run school sea second sentence set
        soon spell state talk far few white black blue green red yellow city country book door key keys code secret hidden hide
        password address message meet meeting tomorrow today tonight morning evening noon midnight attack dawn bridge river road
        street station park north south east west gold silver truth welcome hello dear friend friends please thank thanks help
        send sent wait watch image photo file text site link web website download click visit search seek pass phrase cipher
        puzzle clue clues solve solved solution step path journey enter entrance exit inside outside behind above bottom top
        dark darkness fire wind sun moon star stars tree forest garden stone heart mind soul body blood death dead alive war
        peace king queen god gods man men woman women child children boy girl brother sister bring brought buy build burn
        became become believe beyond break carry center chosen circle computer contact copyright created date deep divine
        dream end enemy error escape ever everything fall fear feel final flag forever forget free full future game gate given
        gone ground guide happy hard hold hour hours human instructions intelligent individuals internet kill language law leave
        less lie lost love machine map mark master meaning memory minute minutes month music mystery nature nothing number
        numbers order past perfect person phone possible power present prime private public reach real reason remember return
        rights reserved rise room sacred safe save shadow share silence simple sleep something sometimes song speak spirit
        strong system table teach test thousand hundred touch tower town trust unknown value voice walk wall week window winter
        summer spring autumn wisdom wise wrong yes yesterday young zero hacker network server user email account bank box

        в и с у а е к о на да не се от за по че си са ме ми му го ги ни ти ще до из
        това как или той тя те ние вие аз ние като има няма беше бъде може трябва още само когато къде защо кой коя кое кои какво
        какъв при след преди през под над без между около срещу също така там тук сега днес утре вчера винаги никога вече пак
        пъти път час часа часът минута минути ден дни нощ сутрин вечер обед полунощ седмица месец година време среща срещата
        ключ ключът парола тайна тайно таен скрит скрита скрито скрити код кодът адрес адресът сайт сайтът линк връзка текст текстът
        съобщение писмо дума думи буква букви число числа знак знаци отговор въпрос загадка картинка картина снимка файл файлът
        мост моста река улица град градът село къща вход изход врата прозорец парк гара площад планина море гора дърво камък земя
        небе слънце луна звезда звезди огън вода вятър светлина мрак тъмнина север юг изток запад ляво дясно горе долу вътре вън
        човек човекът хора мъж жена дете деца майка баща брат сестра приятел приятели враг любов сърце душа живот смърт война мир
        бог цар истина лъжа сила воля разум памет страх сън мечта пари злато сребро кръв тяло ръка ръце очи глава
        чакай ела иди търси намери виж гледай чуй пиши прочети прочетете отвори затвори вземи дай донеси ползвай помни забрави
        искам искаш иска знам знаеш знае мога можеш правя прави казва каза казах дойде отиде остана намерих видях чакам чакаме
        ще бях били била било този тази тези онзи един една едно две три четири пет шест седем осем девет десет сто хиляда
        първи първа първо втори втора второ трети последен последна последно нов нова ново нови стар стара старо стария стари голям голяма
        голямо малък малка малко добър добра добро добре лошо много повече всеки всяка всичко всички нищо никой някой нещо друг
        друга друго други сам сама само свят светът език книга страница стъпка следващ следваща следващата здравей здравейте благодаря
        моля помощ внимание опасно тихо бързо бавно далеч близо обратно напред назад начало край пред зад до оставя оставих
        телефон интернет компютър мрежа програма потребител име имена номер работа училище магазин хляб храна игра победа
    """.split(Regex("\\s+")).filter { it.isNotEmpty() }.toHashSet()
}
