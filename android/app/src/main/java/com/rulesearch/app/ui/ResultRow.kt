package com.rulesearch.app.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Check
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.rulesearch.app.LinkStatus
import com.rulesearch.app.SearchResultUi
import com.rulesearch.app.UiStyle
import com.rulesearch.app.panBrandLabel
import com.rulesearch.app.panBrandOf
import top.yukonga.miuix.kmp.theme.MiuixTheme

/** 标题里的关键词高亮：命中部分浅蓝底 + 深蓝字，其余不动。 */
fun highlightTitle(title: String, keyword: String, highlight: Color, dark: Boolean): AnnotatedString {
    val kw = keyword.trim()
    if (kw.isEmpty()) return AnnotatedString(title)
    val highlightBg = if (dark) highlight.copy(alpha = 0.25f) else Color(0xFFDBEAFE)
    val highlightFg = if (dark) Color(0xFF93C5FD) else Color(0xFF1D4ED8)
    return buildAnnotatedString {
        append(title)
        var i = title.indexOf(kw, ignoreCase = true)
        while (i >= 0) {
            addStyle(
                SpanStyle(color = highlightFg, background = highlightBg, fontWeight = FontWeight.Medium),
                i,
                i + kw.length,
            )
            i = title.indexOf(kw, i + kw.length, ignoreCase = true)
        }
    }
}

/**
 * Miuix 标题高亮：跟强调色走——强调色浅底 + 强调色字。
 * 默认黑强调时浅底即灰阶、深色反白时浅底为白的低透明度，都不残留蓝色；
 * 显式选高亮色时底色与字色随该色。
 */
fun highlightTitleAccent(title: String, keyword: String, accent: Color): AnnotatedString {
    val kw = keyword.trim()
    if (kw.isEmpty()) return AnnotatedString(title)
    return buildAnnotatedString {
        append(title)
        var i = title.indexOf(kw, ignoreCase = true)
        while (i >= 0) {
            addStyle(
                SpanStyle(
                    color = accent,
                    background = accent.copy(alpha = 0.14f),
                    fontWeight = FontWeight.SemiBold,
                ),
                i,
                i + kw.length,
            )
            i = title.indexOf(kw, i + kw.length, ignoreCase = true)
        }
    }
}

/** 结果行第二行：磁力显示来源站点 · 大小/时间；网盘显示 [网盘徽章] [源名称] · 大小/时间。 */
@Composable
fun ResultMetaLine(r: SearchResultUi) {
    val brand = remember(r.url) { panBrandOf(r.url) }
    Row(verticalAlignment = Alignment.CenterVertically) {
        val meta = r.size.ifEmpty { r.time }
        if (brand == null) {
            // 磁力：保留来源站点名；磁力不参与链接检测，标注仅格式校验
            Box(
                modifier = Modifier.size(8.dp).clip(CircleShape)
                    .background(MiuixTheme.colorScheme.secondary.copy(alpha = 0.45f)),
            )
            Spacer(Modifier.width(4.dp))
            TextLine(r.source)
            if (meta.isNotEmpty()) {
                TextLine(" · $meta")
            }
            if (r.url.startsWith("magnet:", ignoreCase = true)) {
                TextLine(" · 仅格式校验")
            }
        } else {
            // 网盘：[网盘徽章] [源名称] · 大小/时间
            val primary = MiuixTheme.colorScheme.primary
            Box(
                modifier = Modifier.clip(androidx.compose.foundation.shape.RoundedCornerShape(6.dp))
                    .background(primary.copy(alpha = 0.12f))
                    .padding(horizontal = 6.dp, vertical = 2.dp),
                contentAlignment = Alignment.Center,
            ) {
                top.yukonga.miuix.kmp.basic.Text(
                    text = panBrandLabel(brand),
                    fontSize = 12.sp,
                    color = primary,
                    maxLines = 1,
                )
            }
            Spacer(Modifier.width(4.dp))
            TextLine(r.source)
            if (meta.isNotEmpty()) {
                TextLine(" · $meta")
            }
        }
    }
}

@Composable
private fun TextLine(s: String) {
    top.yukonga.miuix.kmp.basic.Text(
        text = s,
        fontSize = 12.sp,
        color = MiuixTheme.colorScheme.secondary,
        maxLines = 1,
        overflow = TextOverflow.Ellipsis,
    )
}

/** 极简结果行：标题（关键词高亮）+ 元信息行；右侧按检测状态显示 转圈/有效/失效/未测出 或多选勾选圈。 */
@Composable
fun ResultRow(
    r: SearchResultUi,
    keyword: String,
    modifier: Modifier = Modifier,
    selectionMode: Boolean = false,
    selected: Boolean = false,
    /** 链接检测状态：null=未检测/磁力不参与 */
    linkState: LinkStatus? = null,
    onClick: () -> Unit,
    onLongClick: () -> Unit = {},
) {
    // Miuix 走 M2 大卡片，经典保持原卡片
    if (LocalUiStyle.current == UiStyle.HYPER) {
        MiuixResultCard(r, keyword, modifier, selectionMode, selected, linkState, onClick, onLongClick)
        return
    }
    val primary = MiuixTheme.colorScheme.primary
    val secondary = MiuixTheme.colorScheme.secondary
    val dark = LocalIsDark.current
    // 已失效的卡整条变灰、标题变灰
    val dimmed = linkState == LinkStatus.Unreachable
    Row(
        modifier = modifier.fillMaxWidth()
            .clip(RoundedCornerShape(16.dp))
            .background(cardBackground())
            .combinedClickable(onClick = onClick, onLongClick = onLongClick)
            .graphicsLayer { alpha = if (dimmed) 0.6f else 1f }
            .padding(horizontal = 16.dp, vertical = 16.dp),
        // 顶部对齐：标题 1 行/2 行时右侧指示器位置不动
        verticalAlignment = Alignment.Top,
    ) {
            Column(
                modifier = Modifier.weight(1f),
            ) {
                top.yukonga.miuix.kmp.basic.Text(
                    text = remember(r.title, keyword, primary, dark) { highlightTitle(r.title, keyword, primary, dark) },
                    fontSize = 17.sp,
                    fontWeight = FontWeight.Medium,
                    lineHeight = 23.8.sp,
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis,
                    color = if (dimmed) secondary else MiuixTheme.colorScheme.onSurface,
                )
                Box(modifier = Modifier.padding(top = 6.dp)) {
                    ResultMetaLine(r)
                }
            }
            // 右侧指示区定宽 80dp：状态文字（有效/已失效/未测出）+ › 箭头，标题列宽度一致
            Box(
                modifier = Modifier.width(80.dp).padding(top = 2.dp),
                contentAlignment = Alignment.TopEnd,
            ) {
                when {
                    selectionMode -> SelectCircle(selected = selected)
                    else -> Row(verticalAlignment = Alignment.CenterVertically) {
                        when (linkState) {
                            LinkStatus.Checking -> {
                                CircularProgressIndicator(
                                    modifier = Modifier.size(14.dp),
                                    strokeWidth = 2.dp,
                                    color = primary,
                                )
                                Spacer(Modifier.width(4.dp))
                            }
                            LinkStatus.Reachable -> {
                                top.yukonga.miuix.kmp.basic.Text(
                                    text = "✓ 有效",
                                    fontSize = 12.sp,
                                    color = COLOR_REACHABLE,
                                    maxLines = 1,
                                )
                                Spacer(Modifier.width(4.dp))
                            }
                            LinkStatus.Unreachable -> {
                                top.yukonga.miuix.kmp.basic.Text(
                                    text = "✗ 已失效",
                                    fontSize = 12.sp,
                                    color = secondary,
                                    maxLines = 1,
                                )
                                Spacer(Modifier.width(4.dp))
                            }
                            LinkStatus.Unknown -> {
                                top.yukonga.miuix.kmp.basic.Text(
                                    text = "未测出",
                                    fontSize = 12.sp,
                                    color = secondary,
                                    maxLines = 1,
                                )
                                Spacer(Modifier.width(4.dp))
                            }
                            LinkStatus.Skipped, null -> {}
                        }
                        // 非多选模式的浅灰 › 箭头，与标题列顶部对齐
                        top.yukonga.miuix.kmp.basic.Text(
                            text = "›",
                            fontSize = 20.sp,
                            lineHeight = 20.sp,
                            color = MiuixTheme.colorScheme.secondary,
                            maxLines = 1,
                        )
                    }
                }
            }
    }
}

/**
 * Miuix 结果卡（M2 大卡片）：圆角 20、标题 17 SemiBold 关键词高亮跟强调色、
 * 右上有效状态胶囊、下方 chips 行（品牌黑底 / 来源灰底 / 大小灰底）。
 * 磁力无品牌 chip，chips 为来源 + 大小/时间 + 仅格式校验。
 */
@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun MiuixResultCard(
    r: SearchResultUi,
    keyword: String,
    modifier: Modifier = Modifier,
    selectionMode: Boolean = false,
    selected: Boolean = false,
    linkState: LinkStatus? = null,
    onClick: () -> Unit,
    onLongClick: () -> Unit = {},
) {
    val primary = MiuixTheme.colorScheme.primary
    val secondary = MiuixTheme.colorScheme.secondary
    val dimmed = linkState == LinkStatus.Unreachable
    val brand = remember(r.url) { panBrandOf(r.url) }
    val meta = r.size.ifEmpty { r.time }
    Column(
        modifier = modifier.fillMaxWidth()
            .clip(glassCardShape(20.dp))
            .background(cardBackground())
            .glassEdge(glassCardShape(20.dp))
            .combinedClickable(onClick = onClick, onLongClick = onLongClick)
            .graphicsLayer { alpha = if (dimmed) 0.55f else 1f }
            .padding(horizontal = 18.dp, vertical = 17.dp),
    ) {
        Row(verticalAlignment = Alignment.Top) {
            top.yukonga.miuix.kmp.basic.Text(
                text = remember(r.title, keyword, primary) { highlightTitleAccent(r.title, keyword, primary) },
                fontSize = 17.sp,
                fontWeight = FontWeight.SemiBold,
                lineHeight = 24.sp,
                maxLines = 2,
                overflow = TextOverflow.Ellipsis,
                color = if (dimmed) secondary else MiuixTheme.colorScheme.onSurface,
                modifier = Modifier.weight(1f),
            )
            if (selectionMode) {
                Spacer(Modifier.width(10.dp))
                SelectCircle(selected = selected)
            } else if (linkState != null && linkState != LinkStatus.Skipped) {
                Spacer(Modifier.width(10.dp))
                StatusPill(linkState)
            }
        }
        FlowRow(
            modifier = Modifier.padding(top = 11.dp),
            horizontalArrangement = Arrangement.spacedBy(6.dp),
            verticalArrangement = Arrangement.spacedBy(6.dp),
        ) {
            if (brand != null) {
                ResultChip(panBrandLabel(brand), filled = true)
            }
            if (r.source.isNotBlank()) ResultChip(r.source, filled = false)
            if (meta.isNotEmpty()) {
                ResultChip(meta, filled = false)
            }
            if (brand == null && r.url.startsWith("magnet:", ignoreCase = true)) {
                // 磁力不参与链接检测，标注仅格式校验
                ResultChip("仅格式校验", filled = false)
            }
        }
    }
}

/** Miuix 有效状态胶囊：有效浅绿底绿字，未测出/已失效灰底次级字，检测中灰底转圈。 */
@Composable
private fun StatusPill(linkState: LinkStatus) {
    val dark = LocalIsDark.current
    val (bg, fg, label) = when (linkState) {
        LinkStatus.Reachable -> Triple(
            COLOR_REACHABLE.copy(alpha = 0.14f),
            if (dark) COLOR_REACHABLE else Color(0xFF1F9D4D),
            "有效",
        )
        LinkStatus.Unreachable -> Triple(chipGray(), MiuixTheme.colorScheme.secondary, "已失效")
        LinkStatus.Unknown -> Triple(chipGray(), MiuixTheme.colorScheme.secondary, "未测出")
        LinkStatus.Checking -> Triple(chipGray(), MiuixTheme.colorScheme.secondary, "检测中")
        LinkStatus.Skipped -> Triple(chipGray(), MiuixTheme.colorScheme.secondary, "")
    }
    Row(
        modifier = Modifier.clip(RoundedCornerShape(50))
            .background(bg)
            .padding(horizontal = 10.dp, vertical = 4.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        if (linkState == LinkStatus.Checking) {
            CircularProgressIndicator(
                modifier = Modifier.size(11.dp),
                strokeWidth = 1.5.dp,
                color = fg,
            )
            Spacer(Modifier.width(4.dp))
        }
        top.yukonga.miuix.kmp.basic.Text(
            text = label,
            fontSize = 12.sp,
            fontWeight = FontWeight.Bold,
            color = fg,
            maxLines = 1,
        )
    }
}

/** Miuix 结果卡 chip：品牌黑底白字（深色反白，跟随 primary/onPrimary），其余灰底次级字。 */
@Composable
private fun ResultChip(text: String, filled: Boolean) {
    Box(
        modifier = Modifier.clip(RoundedCornerShape(50))
            .background(if (filled) MiuixTheme.colorScheme.primary else chipGray())
            .padding(horizontal = 11.dp, vertical = 4.dp),
        contentAlignment = Alignment.Center,
    ) {
        top.yukonga.miuix.kmp.basic.Text(
            text = text,
            fontSize = 12.sp,
            fontWeight = FontWeight.SemiBold,
            color = if (filled) MiuixTheme.colorScheme.onPrimary
            else MiuixTheme.colorScheme.secondary,
            maxLines = 1,
        )
    }
}

/** 行与行之间的细分割线。 */
@Composable
fun ResultDivider() {
    Box(
        modifier = Modifier.fillMaxWidth()
            .padding(horizontal = 16.dp)
            .height(0.5.dp)
            .background(MiuixTheme.colorScheme.secondary.copy(alpha = 0.15f)),
    )
}

/** 多选模式右端的勾选圈。 */
@Composable
fun SelectCircle(selected: Boolean) {
    Box(
        modifier = Modifier.size(22.dp).clip(CircleShape)
            .background(
                if (selected) MiuixTheme.colorScheme.primary
                else cardGray(),
            ),
        contentAlignment = Alignment.Center,
    ) {
        if (selected) {
            Icon(
                imageVector = Icons.Filled.Check,
                contentDescription = null,
                tint = MiuixTheme.colorScheme.onPrimary,
                modifier = Modifier.size(14.dp),
            )
        }
    }
}
