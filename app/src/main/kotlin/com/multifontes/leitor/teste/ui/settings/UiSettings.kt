package com.multifontes.leitor.teste.ui.settings

import com.multifontes.leitor.teste.data.settings.Settings

/**
 * Enums da UI para as preferências. O SettingsStore real guarda tudo
 * como String (DataStore) — estes enums são só a leitura tipada que as
 * telas e o tema usam; a escrita volta a ser String via update*.
 */
enum class ThemeMode {
    SYSTEM, DARK, LIGHT;

    companion object {
        fun fromName(name: String): ThemeMode =
            runCatching { valueOf(name.uppercase()) }.getOrDefault(SYSTEM)
    }
}

enum class Accent {
    TEAL, VIOLET, PINK, AMBER;

    companion object {
        fun fromName(name: String): Accent =
            runCatching { valueOf(name.uppercase()) }.getOrDefault(TEAL)
    }
}

enum class AppLanguage(val code: String) {
    PT("pt"), EN("en");

    companion object {
        fun fromCode(code: String): AppLanguage =
            entries.firstOrNull { it.code == code.lowercase() } ?: PT
    }
}

enum class ReadingLayout {
    VERTICAL, PAGED;

    companion object {
        fun fromName(name: String): ReadingLayout =
            runCatching { valueOf(name.uppercase()) }.getOrDefault(VERTICAL)
    }
}

enum class ReadingDirection {
    LTR, RTL;

    companion object {
        fun fromName(name: String): ReadingDirection =
            runCatching { valueOf(name.uppercase()) }.getOrDefault(LTR)
    }
}

/** Leituras tipadas do Settings (Strings) para a UI. */
val Settings.themeModeEnum: ThemeMode get() = ThemeMode.fromName(themeMode)
val Settings.accentEnum: Accent get() = Accent.fromName(accent)
val Settings.languageEnum: AppLanguage get() = AppLanguage.fromCode(language)
val Settings.readingLayoutEnum: ReadingLayout get() = ReadingLayout.fromName(readerLayout)
val Settings.readingDirectionEnum: ReadingDirection get() = ReadingDirection.fromName(readingDirection)
