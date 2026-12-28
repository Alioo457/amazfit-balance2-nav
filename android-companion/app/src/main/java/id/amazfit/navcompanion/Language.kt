package id.amazfit.navcompanion

import java.util.Locale

internal val simplifiedChinese: Boolean
    get() {
        val locale = Locale.getDefault()
        return locale.language == "zh" && (locale.script == "Hans" ||
            (locale.script.isEmpty() && locale.country !in setOf("TW", "HK", "MO")))
    }

internal fun localized(original: String, chinese: String): String =
    if (simplifiedChinese) chinese else original
