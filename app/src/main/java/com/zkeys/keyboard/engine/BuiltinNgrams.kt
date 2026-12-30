package com.zkeys.keyboard.engine

/**
 * Небольшая встроенная контекстная модель (биграммы/триграммы) для самых частых
 * разговорных связок. Она нужна, чтобы панель подсказок работала «из коробки»:
 * даже если пользователь не сгенерировал dict_<lang>.json с N-граммами,
 * после пробела уже будут осмысленные подсказки следующего слова.
 *
 * Частоты условные: они нужны только для ранжирования кандидатов.
 */
object BuiltinNgrams {

    private val RU_BIGRAMS = """
        привет как 5000
        как дела 6000
        доброе утро 4500
        добрый день 4200
        добрый вечер 4200
        спокойной ночи 3800
        что делаешь 5000
        как ты 4500
        у меня 5200
        я тебя 5000
        тебя люблю 4800
        я хочу 4700
        не знаю 5500
        не могу 5200
        не надо 4200
        давай сделаем 3000
        что это 4500
        это не 4800
        это как 4000
        так что 4300
        потому что 5200
        если бы 3800
        а что 3500
        ну что 3400
        вот что 3000
        всё хорошо 4200
        все хорошо 4200
        как бы 3600
        надо сделать 3300
        можно сделать 3400
        мне нужно 4200
        нужно сделать 3600
        я думаю 4500
        думаю что 4000
        я знаю 4500
        знаю что 3800
        ты знаешь 3600
        он сказал 3200
        она сказала 3200
        они будут 3000
        мы будем 3400
        я буду 4200
        ты будешь 3400
        давай завтра 2600
        сегодня вечером 2800
        завтра утром 2600
        вчера был 2400
        сейчас нет 3000
        потом скажу 2400
        уже готово 2600
        еще раз 3400
        ещё раз 3400
        давай еще 2600
        спасибо большое 3800
        пожалуйста скажи 2200
        извини пожалуйста 2400
        без проблем 3200
        всё нормально 3400
        все нормально 3400
        как погода 2600
        погода хорошая 2600
        что нового 3000
        как работа 2600
        как дома 2400
        где ты 3200
        ты где 3200
        я дома 3000
        я на работе 2800
        хочешь есть 2200
        буду спать 2800
        пора спать 2400
        до встречи 3000
        до завтра 3200
        увидимся завтра 2400
        с днем рождения 2600
        с новым годом 2400
        как зовут 2600
        меня зовут 3000
        очень приятно 2800
        приятно познакомиться 2600
        что случилось 3200
        ничего страшного 3000
        не переживай 2800
        всё будет 3000
        все будет 3000
        я согласен 2800
        я не согласен 2200
        можно вопрос 2400
        задать вопрос 2200
        отправить сообщение 2200
        написать текст 2200
        сделать фото 2200
        открыть файл 2000
        скачать программу 1800
        установить приложение 1800
    """.trimIndent()

    private val RU_TRIGRAMS = """
        привет как дела 5000
        доброе утро как 3000
        как твои дела 4200
        что ты делаешь 4200
        я тебя люблю 4500
        я не знаю 4500
        что это такое 3600
        у меня есть 4000
        я хочу сказать 3200
        давай сделаем это 2800
        спасибо большое тебе 2600
        пожалуйста скажи мне 2000
        до встречи завтра 2200
        с днем рождения тебя 2400
        как дела у 3000
        что нового у 2200
        я буду дома 3000
        ты будешь дома 2400
        можно сделать это 2600
        надо сделать это 2800
        я думаю что 3600
        ты знаешь что 3000
        он сказал что 2800
        она сказала что 2800
        мы будем делать 2400
        я не могу 4200
        я не хочу 3800
        не знаю что 3400
        что это значит 2800
        как это сделать 3000
        где ты находишься 2600
        я сейчас приду 3000
        уже почти готово 2400
        всё будет хорошо 3200
        все будет хорошо 3200
        не переживай всё 2200
        давай поговорим завтра 2200
    """.trimIndent()

    private val EN_BIGRAMS = """
        hello how 3000
        how are 5000
        thank you 5200
        thanks for 3800
        good morning 4200
        good night 3600
        good evening 3200
        i am 5200
        i want 4800
        i need 4600
        i think 4700
        i know 4500
        you are 4800
        we are 4200
        they are 3800
        it is 5200
        this is 5000
        that is 4600
        let me 4200
        let us 3000
        can you 4800
        could you 3800
        do you 4600
        did you 3800
        will you 3600
        what is 4200
        where is 3800
        when is 3400
        why is 3400
        how much 3600
        how many 3400
        see you 3600
        talk to 3400
        looking for 3200
        want to 4400
        need to 4200
        going to 4600
        have to 3800
        would like 3400
        i love 4000
        love you 3800
        miss you 3400
        good luck 3200
        no problem 3600
        of course 3800
        by the way 3200
        as soon as 3000
        thank you very much 3000
    """.trimIndent()

    private val EN_TRIGRAMS = """
        how are you 5000
        thank you very 3200
        i want to 4200
        i need to 3800
        i think that 3400
        do you know 3600
        can you help 3000
        see you tomorrow 3000
        talk to you 3200
        i love you 4200
        good morning how 2200
        nice to meet 3000
        what is your 3400
        where are you 3200
        i am going 3000
        we are going 2800
        let me know 3200
        by the way i 2200
        i do not know 3000
        i will be 3200
    """.trimIndent()

    fun seed(lang: String, ngram: NgramModel) {
        when (lang) {
            "ru" -> {
                addRu(ngram)
            }
            "en" -> {
                addEn(ngram)
            }
            else -> {
                // Для остальных языков хотя бы английские универсальные связки.
                addEn(ngram)
            }
        }
    }

    private fun addRu(ngram: NgramModel) {
        for (line in RU_BIGRAMS.lines()) {
            val p = line.trim().split(Regex("\\s+"))
            if (p.size >= 3) {
                val f = p.last().toIntOrNull() ?: 1
                ngram.loadBigram(p[0].lowercase(), p[1].lowercase(), f)
            }
        }
        for (line in RU_TRIGRAMS.lines()) {
            val p = line.trim().split(Regex("\\s+"))
            if (p.size >= 4) {
                val f = p.last().toIntOrNull() ?: 1
                ngram.loadTrigram(p[0].lowercase(), p[1].lowercase(), p[2].lowercase(), f)
            }
        }
    }

    private fun addEn(ngram: NgramModel) {
        for (line in EN_BIGRAMS.lines()) {
            val p = line.trim().split(Regex("\\s+"))
            if (p.size >= 3) {
                val f = p.last().toIntOrNull() ?: 1
                ngram.loadBigram(p[0].lowercase(), p[1].lowercase(), f)
            }
        }
        for (line in EN_TRIGRAMS.lines()) {
            val p = line.trim().split(Regex("\\s+"))
            if (p.size >= 4) {
                val f = p.last().toIntOrNull() ?: 1
                ngram.loadTrigram(p[0].lowercase(), p[1].lowercase(), p[2].lowercase(), f)
            }
        }
    }
}
