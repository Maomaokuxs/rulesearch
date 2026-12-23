package com.rulesearch.app.ui

import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.compositionLocalOf
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import com.rulesearch.app.SearchViewModel
import com.rulesearch.app.ThemeMode
import com.rulesearch.app.UiStyle

/**
 * 当前是否深色：由 MainActivity 在根部按外观模式算好后提供，整 App 共用。
 * 切换外观模式后 themeMode（State）变化，读它的组合全部重组，立即变色。
 */
val LocalIsDark = compositionLocalOf { false }

/**
 * 当前界面样式（经典 / 澎湃）：由 MainActivity 在根部提供。
 * 切换样式后 uiStyle（State）变化，读它的组合全部重组，立即换装。
 */
val LocalUiStyle = compositionLocalOf { UiStyle.CLASSIC }

/**
 * 悬浮胶囊底栏占用的底部高度（含导航栏内边距）：Miuix 模式由 AppRoot 提供，
 * 各滚动列表底部留白加上它，最后一项能滚到栏上方；经典模式为 0，布局不变。
 */
val LocalFloatingBarInset = compositionLocalOf { 0.dp }

/** 横屏（宽>高）：AppRoot 提供，侧边导航与双列布局据此切换。 */
val LocalLandscape = compositionLocalOf { false }

/** 按外观模式算当前是否深色：跟随系统时读系统，浅色/深色强制。 */
@Composable
fun isDarkTheme(vm: SearchViewModel): Boolean = when (vm.themeMode) {
    ThemeMode.SYSTEM -> isSystemInDarkTheme()
    ThemeMode.LIGHT -> false
    ThemeMode.DARK -> true
}
