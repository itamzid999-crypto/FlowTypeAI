package com.flowtype.ai.data.model

data class AppSettings(
    val selectedLanguage: LanguageMode = LanguageMode.MIXED,
    val aiCleanupEnabled: Boolean = true,
    val cleanupMode: CleanupMode = CleanupMode.IMPROVED,
    val themeMode: ThemeMode = ThemeMode.DARK,
    val bubbleEnabled: Boolean = false,
    val bubbleX: Int = -1,
    val bubbleY: Int = 420,
    val saveHistory: Boolean = true,
    val allowCloudProcessing: Boolean = false,
    val proxyBaseUrl: String = ""
)
