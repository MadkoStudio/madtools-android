package id.madko.madtools.model

enum class ThemeMode {
    SYSTEM,
    LIGHT,
    DARK
}

enum class SurfaceTheme(val label: String) {
    DEFAULT("Default"),
    AMOLED("AMOLED"),
    NORDIC("Nordic"),
    WARM("Warm")
}

enum class AccentPalette(val label: String) {
    BLUE("Ocean"),
    EMERALD("Emerald"),
    CORAL("Sunset"),
    VIOLET("Violet"),
    ROSE("Rose"),
    MONO("Mono")
}

enum class AppLanguage(val tag: String, val displayName: String) {
    INDONESIAN("id", "Indonesia"),
    ENGLISH("en", "English")
}

data class AppSettings(
    val themeMode: ThemeMode = ThemeMode.SYSTEM,
    val surfaceTheme: SurfaceTheme = SurfaceTheme.DEFAULT,
    val accentPalette: AccentPalette = AccentPalette.BLUE,
    val language: AppLanguage = AppLanguage.INDONESIAN,
    val ramGuardEnabled: Boolean = true,
    val ramGuardThresholdMb: Int = 50
)
