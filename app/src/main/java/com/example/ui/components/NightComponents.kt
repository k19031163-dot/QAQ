package com.example.ui.components

import android.content.Context
import android.content.Intent
import android.provider.Settings
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Bedtime
import androidx.compose.material.icons.rounded.Check
import androidx.compose.material.icons.rounded.RecordVoiceOver
import androidx.compose.material.icons.rounded.Settings
import androidx.compose.material.icons.rounded.Warning
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Slider
import androidx.compose.material3.SliderDefaults
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.R
import com.example.data.prefs.SleepTimerOption
import com.example.importer.ImportProgress
import com.example.ui.theme.MoonYellow
import com.example.ui.theme.MoonYellowContainer
import com.example.ui.theme.NightBorder
import com.example.ui.theme.NightOnAccent
import com.example.ui.theme.NightSurface
import com.example.ui.theme.NightSurfaceElevated
import com.example.ui.theme.SoftDanger
import com.example.ui.theme.SoftDangerContainer
import com.example.ui.theme.WarmTextPrimary
import com.example.ui.theme.WarmTextSecondary
import kotlin.math.roundToInt

val SPEECH_RATE_PRESETS = listOf(0.8f, 1.0f, 1.2f, 1.5f, 1.8f, 2.0f)

fun openSystemTtsSettings(context: Context) {
    val ttsIntent = Intent("com.android.settings.TTS_SETTINGS").apply {
        addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
    }
    val started = runCatching { context.startActivity(ttsIntent); true }.getOrDefault(false)
    if (!started) {
        runCatching {
            context.startActivity(Intent(Settings.ACTION_SETTINGS).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
        }
    }
}

/**
 * 未检测到中文 TTS 语音时的醒目大字提示卡与一键跳转按钮。
 */
@Composable
fun MissingChineseTtsCard(
    message: String,
    onRefresh: () -> Unit,
    modifier: Modifier = Modifier
) {
    val context = LocalContext.current
    Card(
        modifier = modifier
            .fillMaxWidth()
            .testTag("missing_tts_warning_card"),
        shape = RoundedCornerShape(16.dp),
        colors = CardDefaults.cardColors(containerColor = SoftDangerContainer),
        border = BorderStroke(1.dp, SoftDanger.copy(alpha = 0.5f))
    ) {
        Column(modifier = Modifier.padding(18.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Icon(
                    imageVector = Icons.Rounded.Warning,
                    contentDescription = null,
                    tint = SoftDanger,
                    modifier = Modifier.size(28.dp)
                )
                Spacer(modifier = Modifier.width(10.dp))
                Text(
                    text = stringResource(R.string.tts_missing_title),
                    style = MaterialTheme.typography.titleLarge,
                    color = SoftDanger
                )
            }
            Spacer(modifier = Modifier.height(10.dp))
            Text(
                text = message.ifBlank { stringResource(R.string.tts_missing_desc) },
                style = MaterialTheme.typography.bodyLarge,
                color = WarmTextPrimary,
                lineHeight = 28.sp
            )
            Spacer(modifier = Modifier.height(16.dp))
            Button(
                onClick = { openSystemTtsSettings(context) },
                modifier = Modifier
                    .fillMaxWidth()
                    .heightIn(min = 56.dp)
                    .testTag("open_tts_settings_button"),
                shape = RoundedCornerShape(14.dp),
                colors = ButtonDefaults.buttonColors(
                    containerColor = MoonYellow,
                    contentColor = NightOnAccent
                )
            ) {
                Icon(Icons.Rounded.Settings, contentDescription = null)
                Spacer(modifier = Modifier.width(8.dp))
                Text(
                    text = stringResource(R.string.open_tts_settings),
                    fontSize = 18.sp,
                    fontWeight = FontWeight.SemiBold
                )
            }
            Spacer(modifier = Modifier.height(8.dp))
            OutlinedButton(
                onClick = onRefresh,
                modifier = Modifier
                    .fillMaxWidth()
                    .heightIn(min = 52.dp)
                    .testTag("refresh_tts_button"),
                shape = RoundedCornerShape(14.dp),
                border = BorderStroke(1.dp, NightBorder),
                colors = ButtonDefaults.outlinedButtonColors(contentColor = WarmTextPrimary)
            ) {
                Icon(Icons.Rounded.RecordVoiceOver, contentDescription = null)
                Spacer(modifier = Modifier.width(8.dp))
                Text(text = "重新检测语音", fontSize = 17.sp)
            }
        }
    }
}

/**
 * 书籍后台导入进度弹窗（深色护眼）。
 */
@Composable
fun ImportProgressDialog(progress: ImportProgress) {
    AlertDialog(
        onDismissRequest = { /* 导入中不允许误触关闭 */ },
        containerColor = NightSurfaceElevated,
        titleContentColor = WarmTextPrimary,
        textContentColor = WarmTextPrimary,
        title = {
            Text(
                text = "正在导入书籍（${progress.currentIndex}/${progress.totalCount}）",
                style = MaterialTheme.typography.titleLarge
            )
        },
        text = {
            Column(modifier = Modifier.fillMaxWidth()) {
                Text(
                    text = progress.fileName,
                    style = MaterialTheme.typography.titleMedium,
                    color = MoonYellow,
                    maxLines = 2
                )
                Spacer(modifier = Modifier.height(12.dp))
                Text(
                    text = progress.stage,
                    style = MaterialTheme.typography.bodyLarge,
                    color = WarmTextSecondary
                )
                Spacer(modifier = Modifier.height(14.dp))
                LinearProgressIndicator(
                    progress = { (progress.percent / 100f).coerceIn(0f, 1f) },
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(10.dp)
                        .clip(RoundedCornerShape(6.dp)),
                    color = MoonYellow,
                    trackColor = NightBorder
                )
                Spacer(modifier = Modifier.height(8.dp))
                Text(
                    text = "${progress.percent}%",
                    style = MaterialTheme.typography.labelLarge,
                    color = WarmTextSecondary
                )
            }
        },
        confirmButton = {}
    )
}

/**
 * 语速调节弹窗：支持常用倍速一键选择 + 细调滑块。
 */
@OptIn(ExperimentalLayoutApi::class)
@Composable
fun SpeedSelectorDialog(
    currentRate: Float,
    onSelectRate: (Float) -> Unit,
    onDismiss: () -> Unit
) {
    AlertDialog(
        onDismissRequest = onDismiss,
        containerColor = NightSurfaceElevated,
        titleContentColor = WarmTextPrimary,
        title = {
            Text(text = "调节朗读语速", style = MaterialTheme.typography.titleLarge)
        },
        text = {
            Column(modifier = Modifier.fillMaxWidth()) {
                Text(
                    text = "当前：${formatSpeed(currentRate)}",
                    style = MaterialTheme.typography.headlineMedium,
                    color = MoonYellow
                )
                Spacer(modifier = Modifier.height(14.dp))
                FlowRow(
                    horizontalArrangement = Arrangement.spacedBy(10.dp),
                    verticalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    SPEECH_RATE_PRESETS.forEach { preset ->
                        val selected = kotlin.math.abs(currentRate - preset) < 0.03f
                        Surface(
                            modifier = Modifier
                                .heightIn(min = 52.dp)
                                .clip(RoundedCornerShape(12.dp))
                                .clickable { onSelectRate(preset) }
                                .testTag("speed_preset_${preset}"),
                            color = if (selected) MoonYellow else NightSurface,
                            border = BorderStroke(1.dp, if (selected) MoonYellow else NightBorder),
                            shape = RoundedCornerShape(12.dp)
                        ) {
                            Text(
                                text = formatSpeed(preset),
                                modifier = Modifier.padding(horizontal = 18.dp, vertical = 14.dp),
                                fontSize = 18.sp,
                                fontWeight = FontWeight.SemiBold,
                                color = if (selected) NightOnAccent else WarmTextPrimary
                            )
                        }
                    }
                }
                Spacer(modifier = Modifier.height(20.dp))
                Text(
                    text = "细调语速（0.5x ~ 2.5x）",
                    style = MaterialTheme.typography.bodyMedium,
                    color = WarmTextSecondary
                )
                Spacer(modifier = Modifier.height(6.dp))
                Slider(
                    value = currentRate,
                    onValueChange = {
                        val stepped = (it * 20f).roundToInt() / 20f
                        onSelectRate(stepped.coerceIn(0.5f, 2.5f))
                    },
                    valueRange = 0.5f..2.5f,
                    colors = SliderDefaults.colors(
                        thumbColor = MoonYellow,
                        activeTrackColor = MoonYellow,
                        inactiveTrackColor = NightBorder
                    ),
                    modifier = Modifier.testTag("speed_fine_slider")
                )
            }
        },
        confirmButton = {
            Button(
                onClick = onDismiss,
                modifier = Modifier.heightIn(min = 52.dp),
                colors = ButtonDefaults.buttonColors(containerColor = MoonYellow, contentColor = NightOnAccent),
                shape = RoundedCornerShape(12.dp)
            ) {
                Text("完成", fontSize = 17.sp, fontWeight = FontWeight.SemiBold)
            }
        }
    )
}

/**
 * 睡眠定时弹窗：15/30/45/60/90 分钟 + 听完本章停止。
 */
@Composable
fun SleepTimerDialog(
    currentOption: SleepTimerOption,
    displayText: String,
    onSelect: (SleepTimerOption) -> Unit,
    onDismiss: () -> Unit
) {
    AlertDialog(
        onDismissRequest = onDismiss,
        containerColor = NightSurfaceElevated,
        titleContentColor = WarmTextPrimary,
        title = {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Icon(Icons.Rounded.Bedtime, contentDescription = null, tint = MoonYellow)
                Spacer(modifier = Modifier.width(10.dp))
                Text(text = stringResource(R.string.sleep_timer), style = MaterialTheme.typography.titleLarge)
            }
        },
        text = {
            Column(modifier = Modifier.fillMaxWidth()) {
                if (displayText.isNotBlank()) {
                    Text(
                        text = "当前状态：$displayText",
                        style = MaterialTheme.typography.titleMedium,
                        color = MoonYellow
                    )
                    Spacer(modifier = Modifier.height(4.dp))
                }
                Text(
                    text = "倒计时结束前 30 秒会逐渐降低朗读音量，然后自动暂停（不会修改系统媒体总音量）。",
                    style = MaterialTheme.typography.bodyMedium,
                    color = WarmTextSecondary,
                    lineHeight = 22.sp
                )
                Spacer(modifier = Modifier.height(12.dp))
                SleepTimerOption.entries.forEach { option ->
                    val selected = option == currentOption
                    Surface(
                        modifier = Modifier
                            .fillMaxWidth()
                            .heightIn(min = 52.dp)
                            .clip(RoundedCornerShape(12.dp))
                            .clickable {
                                onSelect(option)
                                onDismiss()
                            }
                            .testTag("sleep_timer_option_${option.name}"),
                        color = if (selected) MoonYellowContainer else NightSurface,
                        shape = RoundedCornerShape(12.dp)
                    ) {
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(horizontal = 16.dp, vertical = 14.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.SpaceBetween
                        ) {
                            Text(
                                text = option.label,
                                fontSize = 18.sp,
                                fontWeight = if (selected) FontWeight.SemiBold else FontWeight.Normal,
                                color = if (selected) MoonYellow else WarmTextPrimary
                            )
                            if (selected) {
                                Icon(Icons.Rounded.Check, contentDescription = null, tint = MoonYellow)
                            }
                        }
                    }
                    Spacer(modifier = Modifier.height(6.dp))
                }
            }
        },
        confirmButton = {
            TextButton(
                onClick = onDismiss,
                modifier = Modifier.heightIn(min = 48.dp)
            ) {
                Text("关闭", fontSize = 17.sp, color = MoonYellow)
            }
        }
    )
}

@Composable
fun NightDivider(modifier: Modifier = Modifier) {
    HorizontalDivider(modifier = modifier, thickness = 1.dp, color = NightBorder)
}

@Composable
fun NightMessageBanner(
    message: String,
    onDismiss: () -> Unit,
    modifier: Modifier = Modifier
) {
    Row(
        modifier = modifier
            .fillMaxWidth()
            .background(MoonYellowContainer, RoundedCornerShape(12.dp))
            .clickable { onDismiss() }
            .padding(horizontal = 16.dp, vertical = 12.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.SpaceBetween
    ) {
        Text(
            text = message,
            style = MaterialTheme.typography.bodyLarge,
            color = MoonYellow,
            modifier = Modifier.weight(1f)
        )
        Spacer(modifier = Modifier.width(8.dp))
        Text(
            text = "知道了",
            style = MaterialTheme.typography.labelLarge,
            color = WarmTextPrimary
        )
    }
}

fun formatSpeed(rate: Float): String {
    val clean = (rate * 100f).roundToInt() / 100f
    return if (clean % 1f == 0f) {
        "${clean.toInt()}.0x"
    } else {
        "${clean}x"
    }
}
