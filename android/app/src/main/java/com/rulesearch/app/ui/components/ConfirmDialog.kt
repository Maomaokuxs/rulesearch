package com.rulesearch.app.ui

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.widthIn
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import top.yukonga.miuix.kmp.basic.Button
import top.yukonga.miuix.kmp.basic.ButtonDefaults
import top.yukonga.miuix.kmp.basic.Card
import top.yukonga.miuix.kmp.basic.Text
import top.yukonga.miuix.kmp.theme.MiuixTheme

/**
 * 删除/清空确认弹窗：宽度、内边距、字号、按钮高度都按屏幕宽度比例适配，
 * 不定死尺寸——小屏占屏宽 88%，大屏/平板封顶 560dp 居中。
 * 确认按钮用 error 色高亮（危险操作），取消保持中性。
 */
@Composable
fun ConfirmDialog(
    title: String,
    message: String,
    confirmText: String,
    onDismiss: () -> Unit,
    onConfirm: () -> Unit,
) {
    val screenWidth = LocalConfiguration.current.screenWidthDp.dp
    // 比例系数：以 360dp 宽为基准 1.0，窄屏略缩、宽屏略放，封顶防过大
    val scale = (screenWidth.value / 360f).coerceIn(0.92f, 1.25f)
    val dialogWidth = minOf(screenWidth * 0.88f, 560.dp)
    Dialog(
        onDismissRequest = onDismiss,
        properties = DialogProperties(usePlatformDefaultWidth = false),
    ) {
        Card(
            modifier = Modifier.widthIn(max = dialogWidth).fillMaxWidth()
                .padding(horizontal = (16 * scale).dp),
            insideMargin = PaddingValues((22 * scale).dp),
            colors = glassCardColors(),
        ) {
            Text(
                text = title,
                fontWeight = FontWeight.Bold,
                fontSize = (18 * scale).sp,
                color = MiuixTheme.colorScheme.onSurface,
            )
            Text(
                text = message,
                fontSize = (14 * scale).sp,
                color = MiuixTheme.colorScheme.secondary,
                modifier = Modifier.padding(top = (10 * scale).dp),
            )
            Row(
                modifier = Modifier.fillMaxWidth().padding(top = (20 * scale).dp),
                horizontalArrangement = Arrangement.spacedBy((10 * scale).dp),
            ) {
                Button(
                    onClick = onDismiss,
                    modifier = Modifier.weight(1f)
                        .heightIn(min = (48 * scale).dp),
                ) {
                    Text("取消", fontSize = (15 * scale).sp)
                }
                Button(
                    onClick = onConfirm,
                    modifier = Modifier.weight(1f)
                        .heightIn(min = (48 * scale).dp),
                    colors = ButtonDefaults.buttonColors(
                        color = MiuixTheme.colorScheme.error,
                        contentColor = Color.White,
                    ),
                ) {
                    Text(
                        confirmText,
                        fontSize = (15 * scale).sp,
                        fontWeight = FontWeight.Bold,
                        color = Color.White,
                    )
                }
            }
        }
    }
}
