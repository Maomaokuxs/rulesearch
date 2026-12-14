package com.rulesearch.app.ui

import androidx.compose.material3.Typography
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.Font
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import com.rulesearch.app.R
import top.yukonga.miuix.kmp.theme.TextStyles
import top.yukonga.miuix.kmp.theme.defaultTextStyles

/**
 * 内置 MiSans 字体（小米官方渠道 hyperos.mi.com/font 下载，免费商用授权，
 * 软件中注明使用，见关于页）。只打包 Regular/Medium/Bold 三个字重：
 * SemiBold/Bold/ExtraBold 统一映射 Bold，标题 ExtraBold 由 Bold 顶替。
 * 链接等宽字体（FontFamily.Monospace）不受影响，保持系统等宽。
 */
val MiSansFamily = FontFamily(
    Font(R.font.misans_regular, FontWeight.Normal),
    Font(R.font.misans_medium, FontWeight.Medium),
    Font(R.font.misans_bold, FontWeight.SemiBold),
    Font(R.font.misans_bold, FontWeight.Bold),
    Font(R.font.misans_bold, FontWeight.ExtraBold),
)

/** Miuix 组件文字样式全量换字体（字号字重不变）。 */
fun textStylesWithFont(family: FontFamily): TextStyles {
    val base = defaultTextStyles()
    fun TextStyle.f() = copy(fontFamily = family)
    return base.copy(
        main = base.main.f(),
        paragraph = base.paragraph.f(),
        body1 = base.body1.f(),
        body2 = base.body2.f(),
        button = base.button.f(),
        footnote1 = base.footnote1.f(),
        footnote2 = base.footnote2.f(),
        headline1 = base.headline1.f(),
        headline2 = base.headline2.f(),
        subtitle = base.subtitle.f(),
        title1 = base.title1.f(),
        title2 = base.title2.f(),
        title3 = base.title3.f(),
        title4 = base.title4.f(),
    )
}

/** Material3 组件（如经典贴底栏标签）文字样式全量换字体。 */
fun typographyWithFont(family: FontFamily): Typography {
    val base = Typography()
    fun TextStyle.f() = copy(fontFamily = family)
    return Typography(
        displayLarge = base.displayLarge.f(),
        displayMedium = base.displayMedium.f(),
        displaySmall = base.displaySmall.f(),
        headlineLarge = base.headlineLarge.f(),
        headlineMedium = base.headlineMedium.f(),
        headlineSmall = base.headlineSmall.f(),
        titleLarge = base.titleLarge.f(),
        titleMedium = base.titleMedium.f(),
        titleSmall = base.titleSmall.f(),
        bodyLarge = base.bodyLarge.f(),
        bodyMedium = base.bodyMedium.f(),
        bodySmall = base.bodySmall.f(),
        labelLarge = base.labelLarge.f(),
        labelMedium = base.labelMedium.f(),
        labelSmall = base.labelSmall.f(),
    )
}
