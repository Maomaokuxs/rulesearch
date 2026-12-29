package com.rulesearch.app.ui

import androidx.compose.runtime.Composable
import androidx.compose.runtime.compositionLocalOf
import androidx.compose.ui.graphics.Color
import com.rulesearch.app.PAN_BRAND_DEFS
import com.rulesearch.app.UiStyle

/** 是否设了全局背景图：有图时卡片压层加实保文字对比度。 */
val LocalHasBackground = compositionLocalOf { false }

/** 网盘品牌色：结果行里那个 8dp 小圆点的颜色，一眼认品牌。 */
val BRAND_COLORS: Map<String, Color> = mapOf(
    "quark" to Color(0xFFFF6A00), // 夸克
    "baidu" to Color(0xFF2F6DF6), // 百度
    "ali" to Color(0xFF704DF0), // 阿里
    "p123" to Color(0xFF12A594), // 123
    "uc" to Color(0xFFE5484D), // UC
    "xunlei" to Color(0xFF0EA5E9), // 迅雷
    "ct189" to Color(0xFFF59E0B), // 天翼
    "cmcc139" to Color(0xFF00A0E9), // 移动
    "weiyun" to Color(0xFF07C160), // 微云
    "lanzou" to Color(0xFF3BAFDA), // 蓝奏
    "yun115" to Color(0xFF12A594), // 115
    "cow" to Color(0xFFFFB020), // 奶牛快传
    "ctfile" to Color(0xFF00B578), // 城通
    "wo" to Color(0xFFFF5C39), // 沃云盘
)

/** 链接有效标记的绿色（Miuix 色板里没有语义绿，单独定一个深浅模式都可读的）。 */
val COLOR_REACHABLE = Color(0xFF34C759)

fun brandColor(key: String): Color = BRAND_COLORS[key] ?: Color(0xFF8A8A8E)

/** 品牌 key → 中文名（夸克网盘 / 百度网盘 …），找不到回退 key 本身。 */
fun brandLabel(key: String): String =
    PAN_BRAND_DEFS.firstOrNull { it.first == key }?.second ?: key

val COLOR_SWITCH_OFF = Color(0xFFE3E3E8)

/** 深浅自适应灰：历史胶囊、分段容器、未选中 chip、多选圈、骨架屏。经典深色 #3f3f3f（用户 mock 调定）；澎湃浅 #F5F5F7 / 深 #2A2A2D。 */
@Composable
fun cardGray(): Color = when {
    LocalUiStyle.current == UiStyle.HYPER ->
        if (LocalIsDark.current) Color(0xFF2A2A2D) else Color(0xFFF5F5F7)
    LocalIsDark.current -> Color(0xFF3F3F3F)
    // 经典浅色不能与页面背景 #F2F3F5 同色，否则色块像缺色（2026-12-27 用户反馈）
    else -> Color(0xFFD8DDE6)
}

/** Title switch capsule: must contrast page background in light mode. HYPER light cardGray equals page bg, so use deeper gray here. */
@Composable
fun switchCapsuleGray(): Color = when {
    LocalUiStyle.current == UiStyle.HYPER ->
        if (LocalIsDark.current) Color(0xFF2A2A2D) else Color(0xFFE4E4EA)
    LocalIsDark.current -> Color(0xFF3F3F3F)
    else -> Color(0xFFD8DDE6)
}

/** 页面背景：经典深色纯黑 / 浅色浅灰；澎湃浅 #F5F5F7 / 深 #101010。 */
@Composable
fun pageBackground(): Color = when {
    LocalUiStyle.current == UiStyle.HYPER ->
        if (LocalIsDark.current) Color(0xFF101010) else Color(0xFFF5F5F7)
    LocalIsDark.current -> Color.Black
    else -> Color(0xFFF2F3F5)
}

/** Miuix 结果卡 chips / 状态胶囊的灰底：浅 #F0F0F3 / 深 #2A2A2D（压在卡片上看得出轮廓）。 */
@Composable
fun chipGray(): Color {
    val base = if (LocalIsDark.current) Color(0xFF2A2A2D) else Color(0xFFF0F0F3)
    val glass = LocalGlass.current
    if (!glass.active) return base
    // 液态透（约 50%），高斯保守；背景图下液态不加实，靠遮罩+字重保可读
    val a = if (glass.liquid) 0.50f else 0.88f
    return base.copy(alpha = a)
}

/** 卡片背景：经典深色 #3f3f3f / 浅色白；澎湃浅白 / 深 #1F1F21。
 * 全局玻璃适配时压层分档：液态开放约 62% 透、高斯保守约 88% 实；
 * 卡片在内容层内一律模拟压层不真采样（防递归闪退、保滚动性能）。 */
@Composable
fun cardBackground(): Color {
    val base = when {
        LocalUiStyle.current == UiStyle.HYPER ->
            if (LocalIsDark.current) Color(0xFF1F1F21) else Color.White
        LocalIsDark.current -> Color(0xFF3F3F3F)
        else -> Color.White
    }
    val glass = LocalGlass.current
    if (!glass.active) return base
    // 液态卡片约 50% 透（深色同样透不全黑），高斯 88% 保守
    val a = if (glass.liquid) 0.50f else 0.88f
    return base.copy(alpha = a)
}
