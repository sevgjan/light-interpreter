package io.github.sevgjan.interpreter

/** A language either side can speak: its name, ISO-639-1 code (a hint for transcription), and its own name for the label. */
data class Language(val code: String, val name: String, val native: String)

object Languages {
    val all = listOf(
        Language("en", "English", "English"),
        Language("sq", "Albanian", "Shqip"),
        Language("sr", "Serbian", "Srpski"),
        Language("hr", "Croatian", "Hrvatski"),
        Language("bs", "Bosnian", "Bosanski"),
        Language("mk", "Macedonian", "Македонски"),
        Language("tr", "Turkish", "Türkçe"),
        Language("de", "German", "Deutsch"),
        Language("fr", "French", "Français"),
        Language("it", "Italian", "Italiano"),
        Language("es", "Spanish", "Español"),
        Language("pt", "Portuguese", "Português"),
        Language("nl", "Dutch", "Nederlands"),
        Language("el", "Greek", "Ελληνικά"),
        Language("pl", "Polish", "Polski"),
        Language("ru", "Russian", "Русский"),
        Language("uk", "Ukrainian", "Українська"),
        Language("ar", "Arabic", "العربية"),
        Language("zh", "Chinese", "中文"),
        Language("ja", "Japanese", "日本語"),
        Language("ko", "Korean", "한국어"),
        Language("hi", "Hindi", "हिन्दी"),
    )

    fun of(code: String?): Language? = all.firstOrNull { it.code == code }
}
