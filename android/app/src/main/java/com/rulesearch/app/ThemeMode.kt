package com.rulesearch.app

/** 外观模式：跟随系统 / 浅色 / 深色（SharedPreferences "rulesearch" 的 theme_mode 键）。 */
enum class ThemeMode(val key: String, val label: String) {
    SYSTEM("system", "跟随系统"),
    LIGHT("light", "浅色"),
    DARK("dark", "深色");

    companion object {
        fun fromKey(key: String?): ThemeMode =
            entries.firstOrNull { it.key == key } ?: SYSTEM
    }
}

/** 界面样式：经典（现有样子）/ Miuix（仿 HyperCopy）。SharedPreferences "rulesearch" 的 ui_style 键，默认 Miuix。 */
enum class UiStyle(val key: String, val label: String) {
    CLASSIC("classic", "经典"),
    HYPER("hyper", "Miuix");

    companion object {
        fun fromKey(key: String?): UiStyle =
            entries.firstOrNull { it.key == key } ?: HYPER
    }
}

/**
 * 高亮色（强调色）：默认跟随样式（经典蓝 / Miuix 黑且深色反白），显式选色两套样式都适用。
 * SharedPreferences "rulesearch" 的 accent_color 键，默认 DEFAULT。colorArgb 为 null 表示跟随样式。
 */
enum class AccentColor(
    val key: String,
    val label: String,
    val colorArgb: Long?,
    val darkColorArgb: Long? = null,
) {
    DEFAULT("default", "默认", null),
    MONET("monet", "莫奈", null),
    BLACK("black", "墨黑", 0xFF141414),
    BLUE("blue", "雾蓝", 0xFF5B8DEF, 0xFF8FB4F5),
    GREEN("green", "松绿", 0xFF3D9970, 0xFF63C292),
    ORANGE("orange", "陶橙", 0xFFE07A4A, 0xFFEDA075),
    RED("red", "莓红", 0xFFD64F5F, 0xFFE87D8A),
    PURPLE("purple", "鸢紫", 0xFF7D6FD1, 0xFFA394E6);

    companion object {
        fun fromKey(key: String?): AccentColor =
            entries.firstOrNull { it.key == key } ?: DEFAULT
    }
}

/**
 * 玻璃效果（仅 Miuix 样式）：关闭=贴底实心底栏，高斯模糊=悬浮胶囊毛玻璃，
 * 液态玻璃=悬浮胶囊边缘折射（着色器下一步做，本批先按高斯模糊显示）。
 * SharedPreferences "rulesearch" 的 glass_effect 键，默认 BLUR。
 */
enum class GlassEffect(val key: String, val label: String, val summary: String) {
    OFF("off", "关闭", "贴底实心底栏"),
    BLUR("blur", "高斯模糊", "悬浮胶囊，背景模糊"),
    LIQUID("liquid", "液态玻璃", "悬浮胶囊，边缘折射");

    companion object {
        fun fromKey(key: String?): GlassEffect =
            entries.firstOrNull { it.key == key } ?: BLUR
    }
}

/**
 * 应用字体：内置 MiSans（默认）/ 系统字体。两种样式都生效。
 * SharedPreferences "rulesearch" 的 app_font 键，默认 MISANS。
 */
enum class AppFont(val key: String, val label: String, val summary: String) {
    MISANS("misans", "MiSans", "内置字体，默认"),
    SYSTEM("system", "系统字体", "跟随系统字体");

    companion object {
        fun fromKey(key: String?): AppFont =
            entries.firstOrNull { it.key == key } ?: MISANS
    }
}
