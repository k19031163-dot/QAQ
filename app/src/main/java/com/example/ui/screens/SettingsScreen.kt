package com.example.ui.screens

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Add
import androidx.compose.material.icons.rounded.Bedtime
import androidx.compose.material.icons.rounded.Check
import androidx.compose.material.icons.rounded.Delete
import androidx.compose.material.icons.rounded.Edit
import androidx.compose.material.icons.rounded.FileDownload
import androidx.compose.material.icons.rounded.FileUpload
import androidx.compose.material.icons.rounded.PlayArrow
import androidx.compose.material.icons.rounded.RecordVoiceOver
import androidx.compose.material.icons.rounded.Settings
import androidx.compose.material.icons.rounded.TextFields
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.material3.Slider
import androidx.compose.material3.SliderDefaults
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.SwitchDefaults
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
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
import com.example.data.db.PronunciationRuleEntity
import com.example.data.prefs.AppSettings
import com.example.data.prefs.SleepTimerOption
import com.example.service.PlaybackUiState
import com.example.service.TtsStatus
import com.example.ui.components.MissingChineseTtsCard
import com.example.ui.components.NightDivider
import com.example.ui.components.SPEECH_RATE_PRESETS
import com.example.ui.components.formatSpeed
import com.example.ui.components.openSystemTtsSettings
import com.example.ui.theme.MoonYellow
import com.example.ui.theme.MoonYellowContainer
import com.example.ui.theme.NightBackground
import com.example.ui.theme.NightBorder
import com.example.ui.theme.NightOnAccent
import com.example.ui.theme.NightSurface
import com.example.ui.theme.NightSurfaceElevated
import com.example.ui.theme.SoftDanger
import com.example.ui.theme.WarmTextMuted
import com.example.ui.theme.WarmTextPrimary
import com.example.ui.theme.WarmTextSecondary
import kotlin.math.roundToInt

/**
 * 设置页：
 * 1. 字号、行距、当前句高亮开关（含实时预览）
 * 2. 默认倍速、音调、朗读声音选择（含系统 TTS 设置入口与试听）
 * 3. 默认睡眠定时时长
 * 4. 读音词典管理（原文词 -> 朗读替换词，仅影响朗读）
 * 5. 本地文件备份与恢复（绝不上传云端）
 */
@OptIn(ExperimentalLayoutApi::class)
@Composable
fun SettingsScreen(
    settings: AppSettings,
    playbackState: PlaybackUiState,
    pronunciationRules: List<PronunciationRuleEntity>,
    onFontSizeChange: (Float) -> Unit,
    onLineSpacingChange: (Float) -> Unit,
    onHighlightChange: (Boolean) -> Unit,
    onDefaultRateChange: (Float) -> Unit,
    onPitchChange: (Float) -> Unit,
    onVoiceChange: (String?) -> Unit,
    onDefaultSleepTimerChange: (SleepTimerOption) -> Unit,
    onPreviewSpeak: (String) -> Unit,
    onRefreshTts: () -> Unit,
    onSaveRule: (Long, String, String, Boolean) -> Unit,
    onDeleteRule: (Long) -> Unit,
    onExportBackup: () -> Unit,
    onRestoreBackup: () -> Unit,
    modifier: Modifier = Modifier
) {
    val context = LocalContext.current
    var editingRule by remember { mutableStateOf<PronunciationRuleEntity?>(null) }
    var showAddRuleDialog by remember { mutableStateOf(false) }

    LazyColumn(
        modifier = modifier
            .fillMaxSize()
            .background(NightBackground)
            .widthIn(max = 760.dp),
        contentPadding = PaddingValues(horizontal = 16.dp, vertical = 14.dp),
        verticalArrangement = Arrangement.spacedBy(16.dp)
    ) {
        item {
            Text(
                text = "设置",
                style = MaterialTheme.typography.headlineLarge,
                color = WarmTextPrimary
            )
            Text(
                text = "全部数据仅保存在手机本地，无账号、无联网、无广告",
                style = MaterialTheme.typography.labelMedium,
                color = WarmTextMuted
            )
        }

        // 1. 阅读与显示
        item {
            SettingsCard(title = "阅读显示", icon = Icons.Rounded.TextFields) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text(
                        text = "正文字号",
                        style = MaterialTheme.typography.titleMedium,
                        color = WarmTextPrimary
                    )
                    Text(
                        text = "${settings.fontSizeSp.roundToInt()} sp",
                        style = MaterialTheme.typography.titleMedium,
                        color = MoonYellow
                    )
                }
                Slider(
                    value = settings.fontSizeSp,
                    onValueChange = { onFontSizeChange(it.roundToInt().toFloat().coerceIn(18f, 34f)) },
                    valueRange = 18f..34f,
                    steps = 15,
                    colors = SliderDefaults.colors(
                        thumbColor = MoonYellow,
                        activeTrackColor = MoonYellow,
                        inactiveTrackColor = NightBorder
                    ),
                    modifier = Modifier.testTag("settings_font_size_slider")
                )

                Spacer(modifier = Modifier.height(8.dp))
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text(
                        text = "行距倍数",
                        style = MaterialTheme.typography.titleMedium,
                        color = WarmTextPrimary
                    )
                    Text(
                        text = "%.2f 倍".format(settings.lineSpacingMultiplier),
                        style = MaterialTheme.typography.titleMedium,
                        color = MoonYellow
                    )
                }
                Slider(
                    value = settings.lineSpacingMultiplier,
                    onValueChange = {
                        val stepped = (it * 20f).roundToInt() / 20f
                        onLineSpacingChange(stepped.coerceIn(1.4f, 2.2f))
                    },
                    valueRange = 1.4f..2.2f,
                    colors = SliderDefaults.colors(
                        thumbColor = MoonYellow,
                        activeTrackColor = MoonYellow,
                        inactiveTrackColor = NightBorder
                    ),
                    modifier = Modifier.testTag("settings_line_spacing_slider")
                )

                Spacer(modifier = Modifier.height(8.dp))
                // 实时效果预览
                Surface(
                    color = NightBackground,
                    shape = RoundedCornerShape(10.dp),
                    border = BorderStroke(1.dp, NightBorder),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Text(
                        text = "夜深人静时，柔和的月亮黄与暖灰色文字陪你安心听完这一章。",
                        fontSize = settings.fontSizeSp.sp,
                        lineHeight = (settings.fontSizeSp * settings.lineSpacingMultiplier).sp,
                        color = WarmTextPrimary,
                        modifier = Modifier.padding(14.dp)
                    )
                }

                Spacer(modifier = Modifier.height(14.dp))
                NightDivider()
                Spacer(modifier = Modifier.height(10.dp))

                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .heightIn(min = 52.dp)
                        .clickable { onHighlightChange(!settings.highlightCurrentSentence) },
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween
                ) {
                    Column(modifier = Modifier.weight(1f)) {
                        Text(
                            text = "高亮当前朗读句",
                            style = MaterialTheme.typography.titleMedium,
                            color = WarmTextPrimary
                        )
                        Text(
                            text = "关闭后正文保持安静统一的暖灰色",
                            style = MaterialTheme.typography.bodyMedium,
                            color = WarmTextSecondary
                        )
                    }
                    Switch(
                        checked = settings.highlightCurrentSentence,
                        onCheckedChange = onHighlightChange,
                        colors = SwitchDefaults.colors(
                            checkedThumbColor = NightOnAccent,
                            checkedTrackColor = MoonYellow,
                            uncheckedThumbColor = WarmTextSecondary,
                            uncheckedTrackColor = NightBorder
                        ),
                        modifier = Modifier.testTag("settings_highlight_switch")
                    )
                }
            }
        }

        // 2. 朗读语音
        item {
            SettingsCard(title = "朗读语音", icon = Icons.Rounded.RecordVoiceOver) {
                if (playbackState.ttsStatus == TtsStatus.NO_CHINESE_VOICE) {
                    MissingChineseTtsCard(
                        message = playbackState.ttsErrorMessage,
                        onRefresh = onRefreshTts
                    )
                    Spacer(modifier = Modifier.height(14.dp))
                }

                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween
                ) {
                    Text("默认语速", style = MaterialTheme.typography.titleMedium, color = WarmTextPrimary)
                    Text(formatSpeed(settings.defaultSpeechRate), style = MaterialTheme.typography.titleMedium, color = MoonYellow)
                }
                Spacer(modifier = Modifier.height(8.dp))
                FlowRow(
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    verticalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    SPEECH_RATE_PRESETS.forEach { preset ->
                        val selected = kotlin.math.abs(settings.defaultSpeechRate - preset) < 0.03f
                        Surface(
                            modifier = Modifier
                                .heightIn(min = 48.dp)
                                .clip(RoundedCornerShape(10.dp))
                                .clickable { onDefaultRateChange(preset) },
                            color = if (selected) MoonYellow else NightBackground,
                            border = BorderStroke(1.dp, if (selected) MoonYellow else NightBorder),
                            shape = RoundedCornerShape(10.dp)
                        ) {
                            Text(
                                text = formatSpeed(preset),
                                modifier = Modifier.padding(horizontal = 14.dp, vertical = 12.dp),
                                fontSize = 16.sp,
                                fontWeight = FontWeight.SemiBold,
                                color = if (selected) NightOnAccent else WarmTextPrimary
                            )
                        }
                    }
                }
                Slider(
                    value = settings.defaultSpeechRate,
                    onValueChange = {
                        val stepped = (it * 20f).roundToInt() / 20f
                        onDefaultRateChange(stepped.coerceIn(0.5f, 2.5f))
                    },
                    valueRange = 0.5f..2.5f,
                    colors = SliderDefaults.colors(
                        thumbColor = MoonYellow,
                        activeTrackColor = MoonYellow,
                        inactiveTrackColor = NightBorder
                    ),
                    modifier = Modifier.testTag("settings_default_rate_slider")
                )

                Spacer(modifier = Modifier.height(8.dp))
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween
                ) {
                    Text("朗读音调", style = MaterialTheme.typography.titleMedium, color = WarmTextPrimary)
                    Text("%.2f".format(settings.pitch), style = MaterialTheme.typography.titleMedium, color = MoonYellow)
                }
                Slider(
                    value = settings.pitch,
                    onValueChange = {
                        val stepped = (it * 20f).roundToInt() / 20f
                        onPitchChange(stepped.coerceIn(0.6f, 1.6f))
                    },
                    valueRange = 0.6f..1.6f,
                    colors = SliderDefaults.colors(
                        thumbColor = MoonYellow,
                        activeTrackColor = MoonYellow,
                        inactiveTrackColor = NightBorder
                    ),
                    modifier = Modifier.testTag("settings_pitch_slider")
                )

                Spacer(modifier = Modifier.height(10.dp))
                Text(
                    text = "选择中文语音（共 ${playbackState.availableVoices.size} 个）",
                    style = MaterialTheme.typography.titleMedium,
                    color = WarmTextPrimary
                )
                Spacer(modifier = Modifier.height(8.dp))

                if (playbackState.availableVoices.isEmpty()) {
                    Text(
                        text = "当前未列举到额外中文语音包，将使用系统默认中文引擎。",
                        style = MaterialTheme.typography.bodyMedium,
                        color = WarmTextSecondary
                    )
                } else {
                    playbackState.availableVoices.forEach { voice ->
                        val selected = (settings.defaultVoiceName ?: playbackState.voiceName) == voice.name
                        Surface(
                            modifier = Modifier
                                .fillMaxWidth()
                                .heightIn(min = 52.dp)
                                .clip(RoundedCornerShape(10.dp))
                                .clickable { onVoiceChange(voice.name) },
                            color = if (selected) MoonYellowContainer else NightBackground,
                            border = BorderStroke(1.dp, if (selected) MoonYellow else NightBorder),
                            shape = RoundedCornerShape(10.dp)
                        ) {
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .padding(horizontal = 14.dp, vertical = 12.dp),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.SpaceBetween
                            ) {
                                Text(
                                    text = voice.displayLabel,
                                    style = MaterialTheme.typography.bodyLarge,
                                    color = if (selected) MoonYellow else WarmTextPrimary,
                                    modifier = Modifier.weight(1f)
                                )
                                if (selected) {
                                    Icon(Icons.Rounded.Check, contentDescription = null, tint = MoonYellow)
                                }
                            }
                        }
                        Spacer(modifier = Modifier.height(6.dp))
                    }
                }

                Spacer(modifier = Modifier.height(10.dp))
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    Button(
                        onClick = { onPreviewSpeak("夜里听书，祝您晚安好梦。") },
                        modifier = Modifier
                            .weight(1f)
                            .heightIn(min = 56.dp)
                            .testTag("settings_preview_voice_button"),
                        shape = RoundedCornerShape(12.dp),
                        colors = ButtonDefaults.buttonColors(containerColor = MoonYellow, contentColor = NightOnAccent)
                    ) {
                        Icon(Icons.Rounded.PlayArrow, contentDescription = null)
                        Spacer(modifier = Modifier.width(4.dp))
                        Text("试听", fontSize = 17.sp, fontWeight = FontWeight.SemiBold)
                    }
                    OutlinedButton(
                        onClick = { openSystemTtsSettings(context) },
                        modifier = Modifier
                            .weight(1.3f)
                            .heightIn(min = 56.dp),
                        shape = RoundedCornerShape(12.dp),
                        border = BorderStroke(1.dp, NightBorder),
                        colors = ButtonDefaults.outlinedButtonColors(contentColor = WarmTextPrimary)
                    ) {
                        Icon(Icons.Rounded.Settings, contentDescription = null, tint = MoonYellow)
                        Spacer(modifier = Modifier.width(6.dp))
                        Text("系统语音设置", fontSize = 16.sp)
                    }
                }
            }
        }

        // 3. 睡眠定时默认时长
        item {
            SettingsCard(title = "睡眠定时默认时长", icon = Icons.Rounded.Bedtime) {
                Text(
                    text = "每次开始播放且未手动定时时自动生效，结束前 30 秒通过 TTS 朗读参数渐弱停止。",
                    style = MaterialTheme.typography.bodyMedium,
                    color = WarmTextSecondary,
                    lineHeight = 22.sp
                )
                Spacer(modifier = Modifier.height(12.dp))
                FlowRow(
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    verticalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    SleepTimerOption.entries.forEach { option ->
                        val selected = option == settings.defaultSleepTimer
                        Surface(
                            modifier = Modifier
                                .heightIn(min = 48.dp)
                                .clip(RoundedCornerShape(10.dp))
                                .clickable { onDefaultSleepTimerChange(option) },
                            color = if (selected) MoonYellow else NightBackground,
                            border = BorderStroke(1.dp, if (selected) MoonYellow else NightBorder),
                            shape = RoundedCornerShape(10.dp)
                        ) {
                            Text(
                                text = option.label,
                                modifier = Modifier.padding(horizontal = 14.dp, vertical = 12.dp),
                                fontSize = 16.sp,
                                fontWeight = if (selected) FontWeight.SemiBold else FontWeight.Normal,
                                color = if (selected) NightOnAccent else WarmTextPrimary
                            )
                        }
                    }
                }
            }
        }

        // 4. 读音词典
        item {
            SettingsCard(title = "读音词典", icon = Icons.Rounded.RecordVoiceOver) {
                Text(
                    text = "遇到多音字、人名或地名读错时，添加“原文词 → 朗读成”。替换只影响朗读，不会修改屏幕上显示的原文。",
                    style = MaterialTheme.typography.bodyMedium,
                    color = WarmTextSecondary,
                    lineHeight = 22.sp
                )
                Spacer(modifier = Modifier.height(12.dp))
                Button(
                    onClick = { showAddRuleDialog = true },
                    modifier = Modifier
                        .fillMaxWidth()
                        .heightIn(min = 56.dp)
                        .testTag("add_pronunciation_rule_button"),
                    shape = RoundedCornerShape(12.dp),
                    colors = ButtonDefaults.buttonColors(containerColor = MoonYellow, contentColor = NightOnAccent)
                ) {
                    Icon(Icons.Rounded.Add, contentDescription = null)
                    Spacer(modifier = Modifier.width(6.dp))
                    Text("添加替换规则", fontSize = 18.sp, fontWeight = FontWeight.SemiBold)
                }

                if (pronunciationRules.isNotEmpty()) {
                    Spacer(modifier = Modifier.height(12.dp))
                    pronunciationRules.forEach { rule ->
                        Surface(
                            modifier = Modifier.fillMaxWidth(),
                            color = NightBackground,
                            border = BorderStroke(1.dp, NightBorder),
                            shape = RoundedCornerShape(10.dp)
                        ) {
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .padding(start = 14.dp, end = 4.dp, top = 8.dp, bottom = 8.dp),
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Column(modifier = Modifier.weight(1f)) {
                                    Text(
                                        text = "${rule.originalWord}  →  ${rule.spokenText}",
                                        style = MaterialTheme.typography.titleMedium,
                                        color = if (rule.enabled) WarmTextPrimary else WarmTextMuted
                                    )
                                }
                                IconButton(
                                    onClick = { onPreviewSpeak(rule.originalWord) },
                                    modifier = Modifier.testTag("test_rule_${rule.id}")
                                ) {
                                    Icon(Icons.Rounded.PlayArrow, contentDescription = "试听", tint = MoonYellow)
                                }
                                IconButton(
                                    onClick = { editingRule = rule },
                                    modifier = Modifier.testTag("edit_rule_${rule.id}")
                                ) {
                                    Icon(Icons.Rounded.Edit, contentDescription = stringResource(R.string.cd_edit), tint = WarmTextSecondary)
                                }
                                IconButton(
                                    onClick = { onDeleteRule(rule.id) },
                                    modifier = Modifier.testTag("delete_rule_${rule.id}")
                                ) {
                                    Icon(Icons.Rounded.Delete, contentDescription = stringResource(R.string.cd_delete), tint = SoftDanger)
                                }
                            }
                        }
                        Spacer(modifier = Modifier.height(8.dp))
                    }
                }
            }
        }

        // 5. 本地备份与恢复
        item {
            SettingsCard(title = "本地备份与恢复", icon = Icons.Rounded.FileDownload) {
                Text(
                    text = "将听书进度、书签、读音词典和偏好设置导出为手机本地 JSON 文件。全程离线操作，不上传云端。",
                    style = MaterialTheme.typography.bodyMedium,
                    color = WarmTextSecondary,
                    lineHeight = 22.sp
                )
                Spacer(modifier = Modifier.height(14.dp))
                Button(
                    onClick = onExportBackup,
                    modifier = Modifier
                        .fillMaxWidth()
                        .heightIn(min = 56.dp)
                        .testTag("export_backup_button"),
                    shape = RoundedCornerShape(12.dp),
                    colors = ButtonDefaults.buttonColors(containerColor = MoonYellow, contentColor = NightOnAccent)
                ) {
                    Icon(Icons.Rounded.FileUpload, contentDescription = null)
                    Spacer(modifier = Modifier.width(8.dp))
                    Text("导出本地备份文件", fontSize = 18.sp, fontWeight = FontWeight.SemiBold)
                }
                Spacer(modifier = Modifier.height(10.dp))
                OutlinedButton(
                    onClick = onRestoreBackup,
                    modifier = Modifier
                        .fillMaxWidth()
                        .heightIn(min = 56.dp)
                        .testTag("restore_backup_button"),
                    shape = RoundedCornerShape(12.dp),
                    border = BorderStroke(1.dp, NightBorder),
                    colors = ButtonDefaults.outlinedButtonColors(contentColor = WarmTextPrimary)
                ) {
                    Icon(Icons.Rounded.FileDownload, contentDescription = null, tint = MoonYellow)
                    Spacer(modifier = Modifier.width(8.dp))
                    Text("从备份文件恢复", fontSize = 18.sp)
                }
            }
        }

        item { Spacer(modifier = Modifier.height(24.dp)) }
    }

    if (showAddRuleDialog || editingRule != null) {
        val current = editingRule
        PronunciationRuleDialog(
            initialOriginal = current?.originalWord.orEmpty(),
            initialSpoken = current?.spokenText.orEmpty(),
            onSave = { orig, spoken ->
                onSaveRule(current?.id ?: 0L, orig, spoken, true)
                showAddRuleDialog = false
                editingRule = null
            },
            onDismiss = {
                showAddRuleDialog = false
                editingRule = null
            }
        )
    }
}

@Composable
private fun SettingsCard(
    title: String,
    icon: androidx.compose.ui.graphics.vector.ImageVector,
    content: @Composable () -> Unit
) {
    Card(
        modifier = Modifier.fillMaxWidth(),
        shape = RoundedCornerShape(16.dp),
        colors = CardDefaults.cardColors(containerColor = NightSurface),
        border = BorderStroke(1.dp, NightBorder)
    ) {
        Column(modifier = Modifier.padding(16.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Icon(icon, contentDescription = null, tint = MoonYellow, modifier = Modifier.size(24.dp))
                Spacer(modifier = Modifier.width(10.dp))
                Text(
                    text = title,
                    style = MaterialTheme.typography.titleLarge,
                    color = WarmTextPrimary
                )
            }
            Spacer(modifier = Modifier.height(14.dp))
            content()
        }
    }
}

@Composable
private fun PronunciationRuleDialog(
    initialOriginal: String,
    initialSpoken: String,
    onSave: (String, String) -> Unit,
    onDismiss: () -> Unit
) {
    var orig by remember { mutableStateOf(initialOriginal) }
    var spoken by remember { mutableStateOf(initialSpoken) }

    AlertDialog(
        onDismissRequest = onDismiss,
        containerColor = NightSurfaceElevated,
        titleContentColor = WarmTextPrimary,
        title = {
            Text(
                text = if (initialOriginal.isEmpty()) "添加读音规则" else "编辑读音规则",
                style = MaterialTheme.typography.titleLarge
            )
        },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                OutlinedTextField(
                    value = orig,
                    onValueChange = { orig = it },
                    singleLine = true,
                    label = { Text("原文词（如：重楼）", color = WarmTextSecondary) },
                    modifier = Modifier
                        .fillMaxWidth()
                        .testTag("rule_original_input"),
                    textStyle = MaterialTheme.typography.bodyLarge.copy(color = WarmTextPrimary),
                    colors = OutlinedTextFieldDefaults.colors(
                        focusedBorderColor = MoonYellow,
                        unfocusedBorderColor = NightBorder,
                        focusedTextColor = WarmTextPrimary,
                        unfocusedTextColor = WarmTextPrimary,
                        cursorColor = MoonYellow,
                        focusedContainerColor = NightSurface,
                        unfocusedContainerColor = NightSurface
                    )
                )
                OutlinedTextField(
                    value = spoken,
                    onValueChange = { spoken = it },
                    singleLine = true,
                    label = { Text("朗读成（如：虫楼）", color = WarmTextSecondary) },
                    modifier = Modifier
                        .fillMaxWidth()
                        .testTag("rule_spoken_input"),
                    textStyle = MaterialTheme.typography.bodyLarge.copy(color = WarmTextPrimary),
                    colors = OutlinedTextFieldDefaults.colors(
                        focusedBorderColor = MoonYellow,
                        unfocusedBorderColor = NightBorder,
                        focusedTextColor = WarmTextPrimary,
                        unfocusedTextColor = WarmTextPrimary,
                        cursorColor = MoonYellow,
                        focusedContainerColor = NightSurface,
                        unfocusedContainerColor = NightSurface
                    )
                )
            }
        },
        confirmButton = {
            Button(
                onClick = { onSave(orig, spoken) },
                enabled = orig.isNotBlank() && spoken.isNotBlank(),
                modifier = Modifier.heightIn(min = 52.dp),
                colors = ButtonDefaults.buttonColors(containerColor = MoonYellow, contentColor = NightOnAccent)
            ) {
                Text("保存", fontSize = 17.sp, fontWeight = FontWeight.SemiBold)
            }
        },
        dismissButton = {
            TextButton(
                onClick = onDismiss,
                modifier = Modifier.heightIn(min = 48.dp)
            ) {
                Text("取消", fontSize = 17.sp, color = WarmTextSecondary)
            }
        }
    )
}
