package com.rulesearch.app

import android.content.ClipboardManager
import android.content.Intent
import android.content.Context
import android.os.Build
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.SystemBarStyle
import androidx.activity.enableEdgeToEdge
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.darkColorScheme as materialDarkColorScheme
import androidx.compose.material3.dynamicDarkColorScheme
import androidx.compose.material3.dynamicLightColorScheme
import androidx.compose.material3.lightColorScheme as materialLightColorScheme
import androidx.compose.ui.platform.LocalContext
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.material3.LocalTextStyle
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontFamily
import androidx.core.view.WindowCompat
import androidx.lifecycle.viewmodel.compose.viewModel
import com.chaquo.python.Python
import com.chaquo.python.android.AndroidPlatform
import com.rulesearch.app.ui.AppRoot
import com.rulesearch.app.ui.LocalIsDark
import com.rulesearch.app.ui.LocalUiStyle
import com.rulesearch.app.ui.MiSansFamily
import com.rulesearch.app.ui.textStylesWithFont
import com.rulesearch.app.ui.typographyWithFont
import com.rulesearch.app.ui.isDarkTheme
import top.yukonga.miuix.kmp.theme.MiuixTheme
import top.yukonga.miuix.kmp.theme.darkColorScheme
import top.yukonga.miuix.kmp.theme.lightColorScheme

class MainActivity : ComponentActivity() {
    /** 剪贴板嗅探到的链接（回到前台时检查一次） */
    private var clipboardLink by mutableStateOf<String?>(null)
    private var deepLinkKeyword by mutableStateOf<String?>(null)
    private var deepLinkOpenDialog by mutableStateOf(false)
    private var lastPromptedLink: String?
        get() = getSharedPreferences("rulesearch", Context.MODE_PRIVATE)
            .getString("clipboard_prompted_link", null)
        set(v) {
            getSharedPreferences("rulesearch", Context.MODE_PRIVATE)
                .edit().putString("clipboard_prompted_link", v).apply()
        }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        setIntent(intent)
        deepLinkKeyword = intent.data?.getQueryParameter("keyword")
        deepLinkOpenDialog = intent.data?.getQueryParameter("opendialog") == "1"
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        deepLinkKeyword = intent?.data?.getQueryParameter("keyword")
        deepLinkOpenDialog = intent?.data?.getQueryParameter("opendialog") == "1"
        if (!Python.isStarted()) {
            Python.start(AndroidPlatform(this))
        }
        // 状态栏/导航栏全透明：默认导航栏带半透明 scrim 条带压在应用之上，
        // 底部会出现一条横条、胶囊点按时像钻到它底下（2026-12-15 用户反馈）
        enableEdgeToEdge(
            statusBarStyle = SystemBarStyle.auto(
                android.graphics.Color.TRANSPARENT,
                android.graphics.Color.TRANSPARENT,
            ),
            navigationBarStyle = SystemBarStyle.auto(
                android.graphics.Color.TRANSPARENT,
                android.graphics.Color.TRANSPARENT,
            ),
        )
        // 顶部白边根治（2026-12-15 用户实测）：HyperOS 仍按浅色主题强制画
        // 状态栏底色（FORCE_DRAW_STATUS_BAR_BACKGROUND），背景图盖不到最顶。
        // 显式透明 + 关对比度 scrim，配合 Theme.RuleSearch 透明窗口底色。
        window.statusBarColor = android.graphics.Color.TRANSPARENT
        window.navigationBarColor = android.graphics.Color.TRANSPARENT
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
            window.isStatusBarContrastEnforced = false
            window.isNavigationBarContrastEnforced = false
        }
        WindowCompat.setDecorFitsSystemWindows(window, false)
        setContent {
            // 外观模式存在 ViewModel 里（State）：切换后读它的组合全部重组，立即变色；
            // 同一个 ViewModel 实例传给 AppRoot，避免建两份。
            val vm: SearchViewModel = viewModel()
            val dark = isDarkTheme(vm)
            // 状态栏/导航栏图标明暗跟随应用深浅模式：enableEdgeToEdge 默认跟系统，
            // 手动切深色（系统仍浅色）时图标不变色会压在深底上看不清，这里按 dark 覆盖
            val view = LocalView.current
            SideEffect {
                // 图标明暗跟随应用深浅：enableEdgeToEdge 默认按系统 night
                // 配置判，系统深色 + 应用浅色时白图标压浅底看不清，且它
                // 的 insets 监听会覆盖单独设的 controller；detectDarkMode
                // 直接给应用 dark 值，深浅切换时重跑本 SideEffect 生效。
                enableEdgeToEdge(
                    statusBarStyle = SystemBarStyle.auto(
                        android.graphics.Color.TRANSPARENT,
                        android.graphics.Color.TRANSPARENT,
                    ) { dark },
                    navigationBarStyle = SystemBarStyle.auto(
                        android.graphics.Color.TRANSPARENT,
                        android.graphics.Color.TRANSPARENT,
                    ) { dark },
                )
                window.statusBarColor = android.graphics.Color.TRANSPARENT
                window.navigationBarColor = android.graphics.Color.TRANSPARENT
                val controller = WindowCompat.getInsetsController(window, view)
                controller.isAppearanceLightStatusBars = !dark
                controller.isAppearanceLightNavigationBars = !dark
            }
            val hyper = vm.uiStyle == UiStyle.HYPER
            // 高亮色：默认跟随样式（经典蓝 / Miuix 黑且深色反白）；显式选色两套都听，
            // 深色下用原色，只有选黑时深色反白（否则看不见）
            val accent = vm.accentColor
            // 莫奈取色：Android 12+ 系统动态色（壁纸取色），低版本回退默认
            // 莫奈源自动切换：有背景图从背景图取色，无图用系统壁纸动态色
            val bgMonet = if (accent == AccentColor.MONET) {
                com.rulesearch.app.ui.rememberBackgroundMonet(
                    vm.backgroundImage, vm.backgroundVersion, dark,
                )
            } else {
                null
            }
            val monetScheme = if (accent == AccentColor.MONET && bgMonet == null &&
                Build.VERSION.SDK_INT >= Build.VERSION_CODES.S
            ) {
                val ctx = LocalContext.current
                if (dark) dynamicDarkColorScheme(ctx) else dynamicLightColorScheme(ctx)
            } else {
                null
            }
            val primary = when {
                bgMonet != null -> bgMonet.primary
                monetScheme != null -> monetScheme.primary
                accent == AccentColor.DEFAULT || accent == AccentColor.MONET ->
                    androidx.compose.ui.graphics.Color(
                        if (hyper) (if (dark) 0xFFF2F2F4 else 0xFF141414) else 0xFF5B8DEF
                    )
                accent == AccentColor.BLACK && dark ->
                    androidx.compose.ui.graphics.Color(0xFFF2F2F4)
                dark && accent.darkColorArgb != null ->
                    androidx.compose.ui.graphics.Color(accent.darkColorArgb)
                else -> androidx.compose.ui.graphics.Color(accent.colorArgb!!)
            }
            val onPrimary = if (bgMonet != null) {
                bgMonet.onPrimary
            } else if (monetScheme != null) {
                monetScheme.onPrimary
            } else if (dark && (accent == AccentColor.BLACK ||
                    (accent == AccentColor.DEFAULT && hyper))
            ) {
                androidx.compose.ui.graphics.Color(0xFF111111)
            } else {
                androidx.compose.ui.graphics.Color.White
            }
            // primaryVariant / primaryContainer 默认是蓝，换成跟随高亮色不残留蓝色
            val primaryVariant = if (accent == AccentColor.DEFAULT && !hyper) {
                androidx.compose.ui.graphics.Color(if (dark) 0xFF0073DD else 0xFF3482FF)
            } else {
                primary
            }
            val primaryContainer = when {
                bgMonet != null -> bgMonet.primaryContainer
                accent == AccentColor.DEFAULT && !hyper ->
                    androidx.compose.ui.graphics.Color(if (dark) 0xFF338FE4 else 0xFF5D9BFF)
                accent == AccentColor.BLACK || (accent == AccentColor.DEFAULT && hyper) ->
                    androidx.compose.ui.graphics.Color(if (dark) 0xFF2C2C2E else 0xFFE9E9EC)
                dark -> androidx.compose.ui.graphics.lerp(
                    primary, androidx.compose.ui.graphics.Color.Black, 0.65f
                )
                else -> androidx.compose.ui.graphics.lerp(
                    primary, androidx.compose.ui.graphics.Color.White, 0.85f
                )
            }
            val onPrimaryContainer = when {
                accent == AccentColor.DEFAULT && !hyper ->
                    androidx.compose.ui.graphics.Color.White
                accent == AccentColor.BLACK || (accent == AccentColor.DEFAULT && hyper) ->
                    androidx.compose.ui.graphics.Color(if (dark) 0xFFF2F2F4 else 0xFF141414)
                dark -> androidx.compose.ui.graphics.Color.White
                else -> primary
            }
            // 应用字体：MiSans（默认）/ 系统字体，根部统一提供，切换即时生效；
            // 链接等宽字体显式 Monospace 不受影响
            val appFontFamily =
                if (vm.appFont == AppFont.MISANS) MiSansFamily else FontFamily.Default
            CompositionLocalProvider(
                LocalIsDark provides dark,
                LocalUiStyle provides vm.uiStyle,
                LocalTextStyle provides TextStyle(fontFamily = appFontFamily),
            ) {
            MaterialTheme(
                // M3 组件（开关/进度条等）同步高亮色，全域点缀
                colorScheme = (monetScheme ?: if (dark) {
                    materialDarkColorScheme()
                } else {
                    materialLightColorScheme()
                }).copy(
                    primary = primary,
                    onPrimary = onPrimary,
                    primaryContainer = primaryContainer,
                    onPrimaryContainer = onPrimaryContainer,
                ),
                typography = typographyWithFont(appFontFamily),
            ) {
            MiuixTheme(
                textStyles = textStylesWithFont(appFontFamily),
                colors = if (dark) darkColorScheme(
                    primary = primary,
                    onPrimary = onPrimary,
                    primaryVariant = primaryVariant,
                    primaryContainer = primaryContainer,
                    onPrimaryContainer = onPrimaryContainer,
                    // secondary #505050 在黑底上对比度不足，提亮到 #9A9A9A 保可读
                    secondary = androidx.compose.ui.graphics.Color(0xFF9A9A9A),
                ) else lightColorScheme(
                    primary = primary,
                    onPrimary = onPrimary,
                    primaryVariant = primaryVariant,
                    primaryContainer = primaryContainer,
                    onPrimaryContainer = onPrimaryContainer,
                    // secondary #E6E6E6 在白底上近乎不可见，加深到 #8A8A8E 保可读
                    secondary = androidx.compose.ui.graphics.Color(0xFF8A8A8E),
                )
            ) {
                AppRoot(
                    vm = vm,
                    // Deep link 进来（如 rulesearch://search?keyword=三体）直接开搜
                    initialKeyword = deepLinkKeyword,
                    onInitialKeywordConsumed = { deepLinkKeyword = null },
                    // 调试用：搜出结果后自动弹出第一条的详情弹窗
                    autoOpenDialog = deepLinkOpenDialog,
                    clipboardLink = clipboardLink,
                    onClipboardConsumed = { clipboardLink = null },
                )
            }
            }
            }
        }
    }

    override fun onResume() {
        super.onResume()
        sniffClipboard()
    }

    /** 嗅探剪贴板里的磁力链/http 链接，换了新链接才弹窗一次。 */
    private fun sniffClipboard() {
        val text = try {
            val cm = getSystemService(Context.CLIPBOARD_SERVICE) as ClipboardManager
            cm.primaryClip?.getItemAt(0)?.coerceToText(this)?.toString()?.trim()
        } catch (e: Exception) {
            null
        } ?: return
        // 多条链接（多选复制）不弹窗；单条提取并去掉尾随标点，
        // 带前缀文案的分享口令也能认
        val magnets = Regex("""magnet:\?[^\s]+""", RegexOption.IGNORE_CASE)
            .findAll(text).map { it.value }.toList()
        val https = Regex("""https?://[^\s]+""").findAll(text)
            .map { it.value.trimEnd(')', '）', '】', '。', '；', ';', ',', '，', '"', '\'') }
            .toList()
        if (magnets.size + https.size != 1) return
        val link = (magnets + https).first()
        // 只认磁力与已知网盘链接，普通网址不弹窗打扰
        if (!link.startsWith("magnet:", ignoreCase = true) &&
            panBrandOf(link) == null
        ) return
        // 本 App 里收藏/足迹过的链接多半是自己刚复制的，不回头弹窗
        val prefs = getSharedPreferences("rulesearch", Context.MODE_PRIVATE)
        val own = listOf("favorites", "footprints").any { key ->
            prefs.getString(key, "")?.contains(link) == true
        }
        if (own) return
        val prompted = (prefs.getStringSet("clipboard_prompted_links", emptySet())
            ?: emptySet()).toMutableSet()
        if (link !in prompted && link != lastPromptedLink) {
            prompted += link
            prefs.edit()
                .putStringSet("clipboard_prompted_links", prompted.toList().takeLast(20).toSet())
                .apply()
            lastPromptedLink = link
            clipboardLink = link
        }
    }
}
