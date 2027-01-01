package com.example.ui.screens

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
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
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.FormatListBulleted
import androidx.compose.material.icons.rounded.AutoStories
import androidx.compose.material.icons.rounded.Bedtime
import androidx.compose.material.icons.rounded.BookmarkAdd
import androidx.compose.material.icons.rounded.Clear
import androidx.compose.material.icons.rounded.FastForward
import androidx.compose.material.icons.rounded.FastRewind
import androidx.compose.material.icons.rounded.Pause
import androidx.compose.material.icons.rounded.PlayArrow
import androidx.compose.material.icons.rounded.Search
import androidx.compose.material.icons.rounded.SkipNext
import androidx.compose.material.icons.rounded.SkipPrevious
import androidx.compose.material.icons.rounded.Speed
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.R
import com.example.data.prefs.AppSettings
import com.example.data.prefs.SleepTimerOption
import com.example.data.repo.SearchMatchResult
import com.example.service.PlaybackUiState
import com.example.service.TtsStatus
import com.example.ui.components.MissingChineseTtsCard
import com.example.ui.components.NightDivider
import com.example.ui.components.SleepTimerDialog
import com.example.ui.components.SpeedSelectorDialog
import com.example.ui.components.formatSpeed
import com.example.ui.theme.MoonYellow
import com.example.ui.theme.MoonYellowContainer
import com.example.ui.theme.NightBackground
import com.example.ui.theme.NightBorder
import com.example.ui.theme.NightOnAccent
import com.example.ui.theme.NightSurface
import com.example.ui.theme.NightSurfaceElevated
import com.example.ui.theme.NightSurfaceHighlight
import com.example.ui.theme.SoftDanger
import com.example.ui.theme.WarmTextMuted
import com.example.ui.theme.WarmTextPrimary
import com.example.ui.theme.WarmTextSecondary

/**
 * 阅读/听书页：
 * - 护眼深蓝黑底 + 暖灰大字，字号 18~34sp，行距可调
 * - 当前朗读句柔和背景高亮并自动滚动到屏幕中部（高亮可关闭）
 * - 点击任意一句立即从该句开始听
 * - 播放控制栏固定在屏幕底部，主要按钮 >= 56dp，单手好按
 */
@Composable
fun ReaderScreen(
    playbackState: PlaybackUiState,
    settings: AppSettings,
    searchQuery: String,
    searchResults: List<SearchMatchResult>,
    isSearching: Boolean,
    onTogglePlay: () -> Unit,
    onPrevSentence: () -> Unit,
    onNextSentence: () -> Unit,
    onPrevChapter: () -> Unit,
    onNextChapter: () -> Unit,
    onJumpToSentence: (Int, Int) -> Unit,
    onSetRate: (Float) -> Unit,
    onSetSleepTimer: (SleepTimerOption) -> Unit,
    onCancelSleepTimer: () -> Unit,
    onAddBookmark: () -> Unit,
    onAdjustFontSize: (Float) -> Unit,
    onRefreshTts: () -> Unit,
    onSearchQueryChange: (String) -> Unit,
    onPerformSearch: (String) -> Unit,
    onClearSearch: () -> Unit,
    onGoToBookshelf: () -> Unit,
    onGoToToc: () -> Unit,
    modifier: Modifier = Modifier
) {
    var showSpeedDialog by remember { mutableStateOf(false) }
    var showSleepDialog by remember { mutableStateOf(false) }
    var showSearchDialog by remember { mutableStateOf(false) }

    if (playbackState.activeBookId == null) {
        Box(
            modifier = modifier
                .fillMaxSize()
                .background(NightBackground)
                .padding(24.dp),
            contentAlignment = Alignment.Center
        ) {
            Column(horizontalAlignment = Alignment.CenterHorizontally) {
                Icon(
                    imageVector = Icons.Rounded.AutoStories,
                    contentDescription = null,
                    tint = MoonYellow.copy(alpha = 0.7f),
                    modifier = Modifier.size(64.dp)
                )
                Spacer(modifier = Modifier.height(16.dp))
                Text(
                    text = "还没有正在听的书",
                    style = MaterialTheme.typography.headlineMedium,
                    color = WarmTextPrimary
                )
                Spacer(modifier = Modifier.height(10.dp))
                Text(
                    text = "请先到书架导入或选择一本 TXT / EPUB 书籍",
                    style = MaterialTheme.typography.bodyLarge,
                    color = WarmTextSecondary
                )
                Spacer(modifier = Modifier.height(22.dp))
                Button(
                    onClick = onGoToBookshelf,
                    modifier = Modifier
                        .heightIn(min = 56.dp)
                        .widthIn(min = 200.dp),
                    shape = RoundedCornerShape(14.dp),
                    colors = ButtonDefaults.buttonColors(
                        containerColor = MoonYellow,
                        contentColor = NightOnAccent
                    )
                ) {
                    Text("去书架选书", fontSize = 18.sp, fontWeight = FontWeight.SemiBold)
                }
            }
        }
        return
    }

    val listState = rememberLazyListState()

    // 当前句改变或切章时，自动滚动到屏幕中间位置（无花哨动画）
    LaunchedEffect(playbackState.chapterIndex, playbackState.currentSentenceIndex, playbackState.scrollRequestNonce) {
        if (playbackState.sentences.isEmpty()) return@LaunchedEffect
        val targetIndex = playbackState.currentSentenceIndex.coerceIn(0, playbackState.sentences.lastIndex)
        val viewportHeight = listState.layoutInfo.viewportSize.height
        val centerOffset = if (viewportHeight > 0) -(viewportHeight / 3) else 0
        runCatching {
            listState.scrollToItem(index = targetIndex, scrollOffset = centerOffset)
        }
    }

    Column(
        modifier = modifier
            .fillMaxSize()
            .background(NightBackground)
    ) {
        // 顶部精简信息栏：书名、章节、搜索、书签
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .background(NightSurface)
                .padding(start = 16.dp, end = 6.dp, top = 8.dp, bottom = 8.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text = playbackState.bookTitle,
                    style = MaterialTheme.typography.titleMedium,
                    color = WarmTextPrimary,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
                Text(
                    text = "${playbackState.chapterTitle}  (${playbackState.chapterIndex + 1}/${playbackState.totalChapters})",
                    style = MaterialTheme.typography.labelMedium,
                    color = WarmTextSecondary,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
            }
            IconButton(
                onClick = { showSearchDialog = true },
                modifier = Modifier.testTag("reader_search_button")
            ) {
                Icon(
                    imageVector = Icons.Rounded.Search,
                    contentDescription = stringResource(R.string.cd_search),
                    tint = MoonYellow,
                    modifier = Modifier.size(26.dp)
                )
            }
            IconButton(
                onClick = onAddBookmark,
                modifier = Modifier.testTag("reader_add_bookmark_button")
            ) {
                Icon(
                    imageVector = Icons.Rounded.BookmarkAdd,
                    contentDescription = stringResource(R.string.cd_add_bookmark),
                    tint = MoonYellow,
                    modifier = Modifier.size(26.dp)
                )
            }
        }
        NightDivider()

        // 睡眠定时状态条（点一下直接取消）
        if (playbackState.sleepTimerOption != SleepTimerOption.OFF) {
            Surface(
                modifier = Modifier
                    .fillMaxWidth()
                    .heightIn(min = 48.dp)
                    .clickable { onCancelSleepTimer() }
                    .testTag("sleep_timer_active_banner"),
                color = MoonYellowContainer
            ) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 16.dp, vertical = 10.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.Center
                ) {
                    Icon(
                        imageVector = Icons.Rounded.Bedtime,
                        contentDescription = null,
                        tint = MoonYellow,
                        modifier = Modifier.size(20.dp)
                    )
                    Spacer(modifier = Modifier.width(8.dp))
                    Text(
                        text = "${playbackState.sleepTimerDisplayText} · 点一下取消",
                        style = MaterialTheme.typography.labelLarge,
                        color = MoonYellow
                    )
                }
            }
            NightDivider()
        }

        // 错误或缺失中文语音提示
        if (playbackState.ttsStatus == TtsStatus.NO_CHINESE_VOICE) {
            Box(modifier = Modifier.padding(horizontal = 14.dp, vertical = 10.dp)) {
                MissingChineseTtsCard(
                    message = playbackState.ttsErrorMessage,
                    onRefresh = onRefreshTts
                )
            }
        } else if (playbackState.ttsErrorMessage.isNotBlank()) {
            Surface(
                color = NightSurfaceElevated,
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 14.dp, vertical = 6.dp),
                shape = RoundedCornerShape(10.dp),
                border = BorderStroke(1.dp, SoftDanger.copy(alpha = 0.5f))
            ) {
                Text(
                    text = playbackState.ttsErrorMessage,
                    color = SoftDanger,
                    style = MaterialTheme.typography.bodyMedium,
                    modifier = Modifier.padding(12.dp)
                )
            }
        }

        // 逐句阅读正文区
        Box(
            modifier = Modifier
                .weight(1f)
                .fillMaxWidth()
        ) {
            if (playbackState.isLoadingChapter) {
                CircularProgressIndicator(
                    modifier = Modifier.align(Alignment.Center),
                    color = MoonYellow
                )
            } else {
                LazyColumn(
                    state = listState,
                    modifier = Modifier
                        .fillMaxSize()
                        .widthIn(max = 760.dp)
                        .align(Alignment.TopCenter),
                    contentPadding = PaddingValues(horizontal = 14.dp, vertical = 20.dp),
                    verticalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    items(
                        items = playbackState.sentences,
                        key = { "${playbackState.chapterIndex}_${it.index}" }
                    ) { sentence ->
                        val isCurrent = sentence.index == playbackState.currentSentenceIndex
                        val showHighlight = isCurrent && settings.highlightCurrentSentence

                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .clip(RoundedCornerShape(10.dp))
                                .background(
                                    if (showHighlight) NightSurfaceHighlight else NightBackground
                                )
                                .clickable {
                                    onJumpToSentence(playbackState.chapterIndex, sentence.index)
                                }
                                .padding(
                                    start = if (showHighlight) 10.dp else 14.dp,
                                    end = 14.dp,
                                    top = 10.dp,
                                    bottom = if (sentence.isParagraphEnd) 18.dp else 10.dp
                                )
                                .testTag("sentence_item_${sentence.index}"),
                            verticalAlignment = Alignment.Top
                        ) {
                            if (showHighlight) {
                                Box(
                                    modifier = Modifier
                                        .width(4.dp)
                                        .height((settings.fontSizeSp * settings.lineSpacingMultiplier * 0.9f).dp)
                                        .background(MoonYellow, RoundedCornerShape(2.dp))
                                )
                                Spacer(modifier = Modifier.width(10.dp))
                            }
                            Text(
                                text = sentence.text,
                                fontSize = settings.fontSizeSp.sp,
                                lineHeight = (settings.fontSizeSp * settings.lineSpacingMultiplier).sp,
                                color = if (showHighlight) MoonYellow else WarmTextPrimary,
                                fontWeight = if (showHighlight) FontWeight.Medium else FontWeight.Normal,
                                modifier = Modifier.fillMaxWidth()
                            )
                        }
                    }

                    // 章末换章大按钮
                    item(key = "chapter_footer") {
                        Spacer(modifier = Modifier.height(16.dp))
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.spacedBy(12.dp)
                        ) {
                            Button(
                                onClick = onPrevChapter,
                                enabled = playbackState.chapterIndex > 0,
                                modifier = Modifier
                                    .weight(1f)
                                    .heightIn(min = 56.dp),
                                shape = RoundedCornerShape(14.dp),
                                colors = ButtonDefaults.buttonColors(
                                    containerColor = NightSurfaceElevated,
                                    contentColor = WarmTextPrimary,
                                    disabledContainerColor = NightSurface,
                                    disabledContentColor = WarmTextMuted
                                )
                            ) {
                                Text("上一章", fontSize = 18.sp)
                            }
                            Button(
                                onClick = onNextChapter,
                                enabled = playbackState.chapterIndex + 1 < playbackState.totalChapters,
                                modifier = Modifier
                                    .weight(1f)
                                    .heightIn(min = 56.dp),
                                shape = RoundedCornerShape(14.dp),
                                colors = ButtonDefaults.buttonColors(
                                    containerColor = NightSurfaceElevated,
                                    contentColor = MoonYellow,
                                    disabledContainerColor = NightSurface,
                                    disabledContentColor = WarmTextMuted
                                )
                            ) {
                                Text("下一章", fontSize = 18.sp)
                            }
                        }
                        Spacer(modifier = Modifier.height(24.dp))
                    }
                }
            }
        }

        // 固定在底部的单手大按钮播放控制区
        NightDivider()
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .background(NightSurfaceElevated)
                .padding(horizontal = 12.dp, vertical = 10.dp)
        ) {
            // 第一行：快捷参数（语速、睡眠定时、目录、字号）
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                QuickControlChip(
                    label = formatSpeed(playbackState.speechRate),
                    icon = Icons.Rounded.Speed,
                    highlighted = playbackState.speechRate != 1.0f,
                    onClick = { showSpeedDialog = true },
                    modifier = Modifier
                        .weight(1f)
                        .testTag("reader_speed_chip")
                )
                QuickControlChip(
                    label = if (playbackState.sleepTimerOption == SleepTimerOption.OFF) {
                        "定时"
                    } else if (playbackState.sleepTimerOption == SleepTimerOption.END_OF_CHAPTER) {
                        "本章停"
                    } else {
                        "${(playbackState.sleepTimerRemainingSec / 60).coerceAtLeast(1)}分"
                    },
                    icon = Icons.Rounded.Bedtime,
                    highlighted = playbackState.sleepTimerOption != SleepTimerOption.OFF,
                    onClick = { showSleepDialog = true },
                    modifier = Modifier
                        .weight(1f)
                        .testTag("reader_sleep_chip")
                )
                QuickControlChip(
                    label = "目录",
                    icon = Icons.AutoMirrored.Rounded.FormatListBulleted,
                    highlighted = false,
                    onClick = onGoToToc,
                    modifier = Modifier
                        .weight(0.9f)
                        .testTag("reader_toc_chip")
                )
                Surface(
                    shape = RoundedCornerShape(12.dp),
                    color = NightSurface,
                    border = BorderStroke(1.dp, NightBorder)
                ) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Box(
                            modifier = Modifier
                                .size(width = 48.dp, height = 48.dp)
                                .clickable { onAdjustFontSize((settings.fontSizeSp - 2f).coerceAtLeast(18f)) }
                                .testTag("font_minus_button"),
                            contentAlignment = Alignment.Center
                        ) {
                            Text("A-", color = WarmTextPrimary, fontSize = 16.sp, fontWeight = FontWeight.SemiBold)
                        }
                        Box(
                            modifier = Modifier
                                .width(1.dp)
                                .height(22.dp)
                                .background(NightBorder)
                        )
                        Box(
                            modifier = Modifier
                                .size(width = 48.dp, height = 48.dp)
                                .clickable { onAdjustFontSize((settings.fontSizeSp + 2f).coerceAtMost(34f)) }
                                .testTag("font_plus_button"),
                            contentAlignment = Alignment.Center
                        ) {
                            Text("A+", color = MoonYellow, fontSize = 16.sp, fontWeight = FontWeight.SemiBold)
                        }
                    }
                }
            }

            Spacer(modifier = Modifier.height(10.dp))

            // 第二行：核心播放控制（上一章、上一句、播放/暂停、下一句、下一章），全部 >= 56dp 触控高度
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                ControlButton(
                    icon = Icons.Rounded.SkipPrevious,
                    label = "上章",
                    contentDescription = stringResource(R.string.cd_prev_chapter),
                    onClick = onPrevChapter,
                    modifier = Modifier
                        .weight(1f)
                        .testTag("btn_prev_chapter")
                )
                ControlButton(
                    icon = Icons.Rounded.FastRewind,
                    label = "上句",
                    contentDescription = stringResource(R.string.cd_prev_sentence),
                    onClick = onPrevSentence,
                    modifier = Modifier
                        .weight(1f)
                        .testTag("btn_prev_sentence")
                )
                Spacer(modifier = Modifier.width(6.dp))
                Button(
                    onClick = onTogglePlay,
                    modifier = Modifier
                        .size(width = 96.dp, height = 62.dp)
                        .testTag("btn_play_pause"),
                    shape = CircleShape,
                    contentPadding = PaddingValues(0.dp),
                    colors = ButtonDefaults.buttonColors(
                        containerColor = MoonYellow,
                        contentColor = NightOnAccent
                    )
                ) {
                    Icon(
                        imageVector = if (playbackState.isPlaying) Icons.Rounded.Pause else Icons.Rounded.PlayArrow,
                        contentDescription = stringResource(R.string.cd_play_pause),
                        modifier = Modifier.size(38.dp)
                    )
                }
                Spacer(modifier = Modifier.width(6.dp))
                ControlButton(
                    icon = Icons.Rounded.FastForward,
                    label = "下句",
                    contentDescription = stringResource(R.string.cd_next_sentence),
                    onClick = onNextSentence,
                    modifier = Modifier
                        .weight(1f)
                        .testTag("btn_next_sentence")
                )
                ControlButton(
                    icon = Icons.Rounded.SkipNext,
                    label = "下章",
                    contentDescription = stringResource(R.string.cd_next_chapter),
                    onClick = onNextChapter,
                    modifier = Modifier
                        .weight(1f)
                        .testTag("btn_next_chapter")
                )
            }
        }
    }

    if (showSpeedDialog) {
        SpeedSelectorDialog(
            currentRate = playbackState.speechRate,
            onSelectRate = onSetRate,
            onDismiss = { showSpeedDialog = false }
        )
    }

    if (showSleepDialog) {
        SleepTimerDialog(
            currentOption = playbackState.sleepTimerOption,
            displayText = playbackState.sleepTimerDisplayText,
            onSelect = onSetSleepTimer,
            onDismiss = { showSleepDialog = false }
        )
    }

    if (showSearchDialog) {
        FullTextSearchDialog(
            query = searchQuery,
            results = searchResults,
            isSearching = isSearching,
            onQueryChange = onSearchQueryChange,
            onSearch = { onPerformSearch(searchQuery) },
            onSelectResult = { res ->
                showSearchDialog = false
                onJumpToSentence(res.chapterIndex, res.sentenceIndex)
            },
            onDismiss = {
                showSearchDialog = false
                onClearSearch()
            }
        )
    }
}

@Composable
private fun QuickControlChip(
    label: String,
    icon: androidx.compose.ui.graphics.vector.ImageVector,
    highlighted: Boolean,
    onClick: () -> Unit,
    modifier: Modifier = Modifier
) {
    Surface(
        modifier = modifier
            .heightIn(min = 48.dp)
            .clip(RoundedCornerShape(12.dp))
            .clickable(onClick = onClick),
        color = if (highlighted) MoonYellowContainer else NightSurface,
        border = BorderStroke(1.dp, if (highlighted) MoonYellow else NightBorder),
        shape = RoundedCornerShape(12.dp)
    ) {
        Row(
            modifier = Modifier.padding(horizontal = 8.dp, vertical = 10.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.Center
        ) {
            Icon(
                imageVector = icon,
                contentDescription = null,
                tint = if (highlighted) MoonYellow else WarmTextSecondary,
                modifier = Modifier.size(18.dp)
            )
            Spacer(modifier = Modifier.width(4.dp))
            Text(
                text = label,
                fontSize = 15.sp,
                fontWeight = if (highlighted) FontWeight.SemiBold else FontWeight.Normal,
                color = if (highlighted) MoonYellow else WarmTextPrimary,
                maxLines = 1
            )
        }
    }
}

@Composable
private fun ControlButton(
    icon: androidx.compose.ui.graphics.vector.ImageVector,
    label: String,
    contentDescription: String,
    onClick: () -> Unit,
    modifier: Modifier = Modifier
) {
    Column(
        modifier = modifier
            .heightIn(min = 58.dp)
            .clip(RoundedCornerShape(12.dp))
            .clickable(onClick = onClick)
            .padding(vertical = 6.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.Center
    ) {
        Icon(
            imageVector = icon,
            contentDescription = contentDescription,
            tint = WarmTextPrimary,
            modifier = Modifier.size(28.dp)
        )
        Text(
            text = label,
            fontSize = 13.sp,
            color = WarmTextSecondary,
            maxLines = 1
        )
    }
}

@Composable
private fun FullTextSearchDialog(
    query: String,
    results: List<SearchMatchResult>,
    isSearching: Boolean,
    onQueryChange: (String) -> Unit,
    onSearch: () -> Unit,
    onSelectResult: (SearchMatchResult) -> Unit,
    onDismiss: () -> Unit
) {
    AlertDialog(
        onDismissRequest = onDismiss,
        containerColor = NightSurfaceElevated,
        titleContentColor = WarmTextPrimary,
        title = { Text("全文搜索", style = MaterialTheme.typography.titleLarge) },
        text = {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .heightIn(max = 460.dp)
            ) {
                OutlinedTextField(
                    value = query,
                    onValueChange = onQueryChange,
                    singleLine = true,
                    placeholder = { Text("输入关键词查找正文", color = WarmTextMuted) },
                    keyboardOptions = KeyboardOptions(imeAction = ImeAction.Search),
                    keyboardActions = KeyboardActions(onSearch = { onSearch() }),
                    trailingIcon = {
                        if (query.isNotEmpty()) {
                            IconButton(onClick = { onQueryChange("") }) {
                                Icon(Icons.Rounded.Clear, contentDescription = "清除", tint = WarmTextSecondary)
                            }
                        }
                    },
                    modifier = Modifier
                        .fillMaxWidth()
                        .testTag("fulltext_search_input"),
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
                Spacer(modifier = Modifier.height(10.dp))
                Button(
                    onClick = onSearch,
                    modifier = Modifier
                        .fillMaxWidth()
                        .heightIn(min = 52.dp)
                        .testTag("fulltext_search_submit"),
                    shape = RoundedCornerShape(12.dp),
                    colors = ButtonDefaults.buttonColors(containerColor = MoonYellow, contentColor = NightOnAccent)
                ) {
                    Icon(Icons.Rounded.Search, contentDescription = null)
                    Spacer(modifier = Modifier.width(6.dp))
                    Text("开始搜索", fontSize = 17.sp, fontWeight = FontWeight.SemiBold)
                }

                Spacer(modifier = Modifier.height(12.dp))

                when {
                    isSearching -> {
                        Box(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(24.dp),
                            contentAlignment = Alignment.Center
                        ) {
                            CircularProgressIndicator(color = MoonYellow)
                        }
                    }
                    results.isEmpty() && query.isNotBlank() -> {
                        Text(
                            text = "没有找到包含“$query”的句子（请点“开始搜索”执行）",
                            style = MaterialTheme.typography.bodyMedium,
                            color = WarmTextSecondary,
                            modifier = Modifier.padding(vertical = 12.dp)
                        )
                    }
                    else -> {
                        LazyColumn(
                            modifier = Modifier.fillMaxWidth(),
                            verticalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            items(results) { item ->
                                Surface(
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .clip(RoundedCornerShape(10.dp))
                                        .clickable { onSelectResult(item) },
                                    color = NightSurface,
                                    border = BorderStroke(1.dp, NightBorder),
                                    shape = RoundedCornerShape(10.dp)
                                ) {
                                    Column(modifier = Modifier.padding(12.dp)) {
                                        Text(
                                            text = "${item.chapterTitle} · 第 ${item.sentenceIndex + 1} 句",
                                            style = MaterialTheme.typography.labelMedium,
                                            color = MoonYellow
                                        )
                                        Spacer(modifier = Modifier.height(4.dp))
                                        Text(
                                            text = item.snippet,
                                            style = MaterialTheme.typography.bodyMedium,
                                            color = WarmTextPrimary,
                                            maxLines = 3,
                                            overflow = TextOverflow.Ellipsis
                                        )
                                    }
                                }
                            }
                        }
                    }
                }
            }
        },
        confirmButton = {
            TextButton(
                onClick = onDismiss,
                modifier = Modifier.heightIn(min = 48.dp)
            ) {
                Text("关闭", fontSize = 17.sp, color = WarmTextSecondary)
            }
        }
    )
}
