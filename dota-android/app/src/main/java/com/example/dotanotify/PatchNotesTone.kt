package com.example.dotanotify

import java.util.Locale

internal object PatchNotesTone {
    private val compound = Regex("""[,;:]|\b(?:and|but|or|while|unless|with|without|не|але|або|или|но|без)\b""")
    private val patterns = listOf(
        Regex("""^(?:base )?(?:damage|attack damage|health|armor|attack speed|movement speed|magic resistance) (increased|decreased) from [+-]?\d+(?:\.\d+)?%? to [+-]?\d+(?:\.\d+)?%?\.?$""") to 1,
        Regex("""^(?:cooldown|mana cost|cast point) (increased|decreased) from [+-]?\d+(?:\.\d+)?s? to [+-]?\d+(?:\.\d+)?s?\.?$""") to -1,
        Regex("""^(?:базов[а-я]+ )?(?:урон|здоровье|броня|скорость атаки|скорость передвижения|сопротивление магии) (увелич[а-я]+|уменьш[а-я]+) с [+-]?\d+(?:\.\d+)?%? до [+-]?\d+(?:\.\d+)?%?\.?$""") to 1,
        Regex("""^(?:перезарядка|расход маны|время перезарядки) (увелич[а-я]+|уменьш[а-я]+) с [+-]?\d+(?:\.\d+)?(?: сек\.)? до [+-]?\d+(?:\.\d+)?(?: сек\.)?\.?$""") to -1,
        Regex("""^(?:базова )?(?:шкода|здоров’я|броня|швидкість атаки|швидкість руху|опір магії) (збільшено|зменшено):? [+-]?\d+(?:\.\d+)?%? → [+-]?\d+(?:\.\d+)?%?\.?$""") to 1,
        Regex("""^(?:перезарядку|витрату мани|час перезарядки) (збільшено|зменшено):? [+-]?\d+(?:\.\d+)?%? → [+-]?\d+(?:\.\d+)?%?\.?$""") to -1,
    )

    fun direction(text: String): Int {
        val lower = text.lowercase(Locale.ROOT).replace(Regex("""(?<=\d),(?=\d)"""), ".").trim()
        if (compound.containsMatchIn(lower.replace(":", ""))) return 0
        for ((regex, weight) in patterns) {
            val change = regex.matchEntire(lower)?.groupValues?.get(1) ?: continue
            return if (change.startsWith("increas") || change.startsWith("увелич") || change.startsWith("збільш")) weight else -weight
        }
        return 0
    }
}
