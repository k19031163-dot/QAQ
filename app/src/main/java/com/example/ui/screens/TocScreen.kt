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
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Bookmark
import androidx.compose.material.icons.rounded.Clear
import androidx.compose.material.icons.rounded.Delete
import androidx.compose.material.icons.rounded.Search
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.R
import com.example.data.db.BookmarkEntity
import com.example.data.db.ChapterEntity
import com.example.service.PlaybackUiState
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

/**
 * 目录页：包含“章节目录”（支持搜索并跳转播放）和“书签”（查看、跳转、删除）。
 */
@Composable
fun TocScreen(
    playbackState: PlaybackUiState,
    chapters: List<ChapterEntity>,
    bookmarks: List<BookmarkEntity>,
    onSelectChapter: (ChapterEntity) -> Unit,
    onSelectBookmark: (BookmarkEntity) -> Unit,
    onDeleteBookmark: (Long) -> Unit,
    onGoToBookshelf: () -> Unit,
    modifier: Modifier = Modifier
) {
    var selectedTab by remember { mutableIntStateOf(0) } // 0: 章节, 1: 书签
    var chapterQuery by remember { mutableStateOf("") }

    if (playbackState.activeBookId == null) {
        Box(
            modifier = modifier
                .fillMaxSize()
                .background(NightBackground)
                .padding(24.dp),
            contentAlignment = Alignment.Center
        ) {
            Column(horizontalAlignment = Alignment.CenterHorizontally) {
                Text(
                    text = "请先在书架选择一本书",
                    style = MaterialTheme.typography.titleLarge,
                    color = WarmTextPrimary
                )
                Spacer(modifier = Modifier.height(18.dp))
                Button(
                    onClick = onGoToBookshelf,
                    modifier = Modifier.heightIn(min = 56.dp),
                    shape = RoundedCornerShape(14.dp),
                    colors = ButtonDefaults.buttonColors(containerColor = MoonYellow, contentColor = NightOnAccent)
                ) {
                    Text("前往书架", fontSize = 18.sp, fontWeight = FontWeight.SemiBold)
                }
            }
        }
        return
    }

    val filteredChapters = remember(chapters, chapterQuery) {
        val q = chapterQuery.trim()
        if (q.isEmpty()) chapters
        else chapters.filter { it.title.contains(q, ignoreCase = true) }
    }

    val chapterListState = rememberLazyListState()
    LaunchedEffect(selectedTab, playbackState.chapterIndex, filteredChapters.size) {
        if (selectedTab == 0 && chapterQuery.isBlank() && filteredChapters.isNotEmpty()) {
            val idx = filteredChapters.indexOfFirst { it.chapterIndex == playbackState.chapterIndex }
            if (idx >= 0) {
                runCatching { chapterListState.scrollToItem((idx - 2).coerceAtLeast(0)) }
            }
        }
    }

    Column(
        modifier = modifier
            .fillMaxSize()
            .background(NightBackground)
            .widthIn(max = 760.dp)
            .padding(horizontal = 16.dp)
    ) {
        Spacer(modifier = Modifier.height(12.dp))
        Text(
            text = playbackState.bookTitle,
            style = MaterialTheme.typography.headlineMedium,
            color = WarmTextPrimary,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis
        )
        Text(
            text = "共 ${chapters.size} 章 · 当前第 ${playbackState.chapterIndex + 1} 章",
            style = MaterialTheme.typography.bodyMedium,
            color = WarmTextSecondary
        )

        Spacer(modifier = Modifier.height(14.dp))

        // 清晰大按钮双切换栏（章节 / 书签）
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            TabSwitchButton(
                label = "章节目录（${chapters.size}）",
                selected = selectedTab == 0,
                onClick = { selectedTab = 0 },
                modifier = Modifier
                    .weight(1f)
                    .testTag("toc_tab_chapters")
            )
            TabSwitchButton(
                label = "书签（${bookmarks.size}）",
                selected = selectedTab == 1,
                onClick = { selectedTab = 1 },
                modifier = Modifier
                    .weight(1f)
                    .testTag("toc_tab_bookmarks")
            )
        }

        Spacer(modifier = Modifier.height(12.dp))

        if (selectedTab == 0) {
            OutlinedTextField(
                value = chapterQuery,
                onValueChange = { chapterQuery = it },
                singleLine = true,
                placeholder = { Text("搜索章节名…", color = WarmTextMuted) },
                leadingIcon = {
                    Icon(Icons.Rounded.Search, contentDescription = null, tint = MoonYellow)
                },
                trailingIcon = {
                    if (chapterQuery.isNotEmpty()) {
                        IconButton(onClick = { chapterQuery = "" }) {
                            Icon(
                                Icons.Rounded.Clear,
                                contentDescription = stringResource(R.string.cd_clear),
                                tint = WarmTextSecondary
                            )
                        }
                    }
                },
                modifier = Modifier
                    .fillMaxWidth()
                    .testTag("toc_search_input"),
                textStyle = MaterialTheme.typography.bodyLarge.copy(color = WarmTextPrimary),
                colors = OutlinedTextFieldDefaults.colors(
                    focusedBorderColor = MoonYellow,
                    unfocusedBorderColor = NightBorder,
                    focusedTextColor = WarmTextPrimary,
                    unfocusedTextColor = WarmTextPrimary,
                    cursorColor = MoonYellow,
                    focusedContainerColor = NightSurface,
                    unfocusedContainerColor = NightSurface
                ),
                shape = RoundedCornerShape(12.dp)
            )
            Spacer(modifier = Modifier.height(12.dp))

            if (filteredChapters.isEmpty()) {
                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .weight(1f),
                    contentAlignment = Alignment.Center
                ) {
                    Text(
                        text = "未找到匹配的章节",
                        style = MaterialTheme.typography.bodyLarge,
                        color = WarmTextSecondary
                    )
                }
            } else {
                LazyColumn(
                    state = chapterListState,
                    modifier = Modifier.weight(1f),
                    contentPadding = PaddingValues(bottom = 24.dp),
                    verticalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    items(filteredChapters, key = { it.id }) { chapter ->
                        val isCurrent = chapter.chapterIndex == playbackState.chapterIndex
                        Surface(
                            modifier = Modifier
                                .fillMaxWidth()
                                .heightIn(min = 58.dp)
                                .clip(RoundedCornerShape(12.dp))
                                .clickable { onSelectChapter(chapter) }
                                .testTag("toc_chapter_${chapter.chapterIndex}"),
                            color = if (isCurrent) MoonYellowContainer else NightSurface,
                            border = BorderStroke(1.dp, if (isCurrent) MoonYellow else NightBorder),
                            shape = RoundedCornerShape(12.dp)
                        ) {
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .padding(horizontal = 16.dp, vertical = 14.dp),
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Text(
                                    text = "${chapter.chapterIndex + 1}.",
                                    fontSize = 17.sp,
                                    color = if (isCurrent) MoonYellow else WarmTextMuted,
                                    fontWeight = FontWeight.SemiBold,
                                    modifier = Modifier.widthIn(min = 38.dp)
                                )
                                Text(
                                    text = chapter.title,
                                    fontSize = 18.sp,
                                    color = if (isCurrent) MoonYellow else WarmTextPrimary,
                                    fontWeight = if (isCurrent) FontWeight.SemiBold else FontWeight.Normal,
                                    maxLines = 2,
                                    overflow = TextOverflow.Ellipsis,
                                    modifier = Modifier.weight(1f)
                                )
                                Spacer(modifier = Modifier.width(8.dp))
                                Text(
                                    text = "${chapter.charCount}字",
                                    style = MaterialTheme.typography.labelSmall,
                                    color = WarmTextMuted
                                )
                            }
                        }
                    }
                }
            }
        } else {
            if (bookmarks.isEmpty()) {
                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .weight(1f),
                    contentAlignment = Alignment.Center
                ) {
                    Column(horizontalAlignment = Alignment.CenterHorizontally) {
                        Icon(
                            imageVector = Icons.Rounded.Bookmark,
                            contentDescription = null,
                            tint = MoonYellow.copy(alpha = 0.6f),
                            modifier = Modifier.size(52.dp)
                        )
                        Spacer(modifier = Modifier.height(12.dp))
                        Text(
                            text = "本书还没有书签",
                            style = MaterialTheme.typography.titleMedium,
                            color = WarmTextPrimary
                        )
                        Spacer(modifier = Modifier.height(6.dp))
                        Text(
                            text = "在听书页右上角点击“添加书签”即可记录当前句子",
                            style = MaterialTheme.typography.bodyMedium,
                            color = WarmTextSecondary
                        )
                    }
                }
            } else {
                LazyColumn(
                    modifier = Modifier.weight(1f),
                    contentPadding = PaddingValues(bottom = 24.dp),
                    verticalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    items(bookmarks, key = { it.id }) { bm ->
                        Surface(
                            modifier = Modifier
                                .fillMaxWidth()
                                .clip(RoundedCornerShape(12.dp))
                                .clickable { onSelectBookmark(bm) }
                                .testTag("bookmark_item_${bm.id}"),
                            color = NightSurface,
                            border = BorderStroke(1.dp, NightBorder),
                            shape = RoundedCornerShape(12.dp)
                        ) {
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .padding(start = 16.dp, end = 6.dp, top = 12.dp, bottom = 12.dp),
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Column(modifier = Modifier.weight(1f)) {
                                    Text(
                                        text = "${bm.chapterTitle} · 第 ${bm.sentenceIndex + 1} 句",
                                        style = MaterialTheme.typography.labelLarge,
                                        color = MoonYellow,
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis
                                    )
                                    Spacer(modifier = Modifier.height(6.dp))
                                    Text(
                                        text = bm.excerpt,
                                        style = MaterialTheme.typography.bodyLarge,
                                        color = WarmTextPrimary,
                                        maxLines = 3,
                                        overflow = TextOverflow.Ellipsis
                                    )
                                }
                                IconButton(
                                    onClick = { onDeleteBookmark(bm.id) },
                                    modifier = Modifier.testTag("delete_bookmark_${bm.id}")
                                ) {
                                    Icon(
                                        imageVector = Icons.Rounded.Delete,
                                        contentDescription = stringResource(R.string.cd_delete),
                                        tint = SoftDanger
                                    )
                                }
                            }
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun TabSwitchButton(
    label: String,
    selected: Boolean,
    onClick: () -> Unit,
    modifier: Modifier = Modifier
) {
    Surface(
        modifier = modifier
            .heightIn(min = 52.dp)
            .clip(RoundedCornerShape(12.dp))
            .clickable(onClick = onClick),
        color = if (selected) MoonYellow else NightSurfaceElevated,
        shape = RoundedCornerShape(12.dp),
        border = BorderStroke(1.dp, if (selected) MoonYellow else NightBorder)
    ) {
        Box(
            contentAlignment = Alignment.Center,
            modifier = Modifier.padding(horizontal = 10.dp, vertical = 12.dp)
        ) {
            Text(
                text = label,
                fontSize = 17.sp,
                fontWeight = FontWeight.SemiBold,
                color = if (selected) NightOnAccent else WarmTextPrimary,
                maxLines = 1
            )
        }
    }
}
