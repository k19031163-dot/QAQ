package com.example.ui.screens

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.background
import androidx.compose.foundation.combinedClickable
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
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Add
import androidx.compose.material.icons.rounded.AutoStories
import androidx.compose.material.icons.rounded.Delete
import androidx.compose.material.icons.rounded.Edit
import androidx.compose.material.icons.rounded.Headphones
import androidx.compose.material.icons.rounded.NightlightRound
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.material3.Surface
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
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.R
import com.example.data.db.BookEntity
import com.example.service.PlaybackUiState
import com.example.ui.theme.MoonYellow
import com.example.ui.theme.MoonYellowContainer
import com.example.ui.theme.NightBackground
import com.example.ui.theme.NightBorder
import com.example.ui.theme.NightOnAccent
import com.example.ui.theme.NightSurface
import com.example.ui.theme.NightSurfaceElevated
import com.example.ui.theme.SoftDanger
import com.example.ui.theme.SoftDangerContainer
import com.example.ui.theme.WarmTextMuted
import com.example.ui.theme.WarmTextPrimary
import com.example.ui.theme.WarmTextSecondary

/**
 * 书架页：显示已导入书籍的书名、格式、总章数、当前章节与进度；
 * 长按卡片可修改书名或删除（删除需二次确认）。
 */
@Composable
fun BookshelfScreen(
    books: List<BookEntity>,
    playbackState: PlaybackUiState,
    onImportClick: () -> Unit,
    onOpenBook: (BookEntity) -> Unit,
    onRenameBook: (Long, String) -> Unit,
    onDeleteBook: (BookEntity) -> Unit,
    modifier: Modifier = Modifier
) {
    var actionTargetBook by remember { mutableStateOf<BookEntity?>(null) }
    var renameTargetBook by remember { mutableStateOf<BookEntity?>(null) }
    var deleteConfirmBook by remember { mutableStateOf<BookEntity?>(null) }
    var renameInput by remember { mutableStateOf("") }

    Column(
        modifier = modifier
            .fillMaxSize()
            .background(NightBackground)
            .widthIn(max = 720.dp)
            .padding(horizontal = 16.dp)
    ) {
        Spacer(modifier = Modifier.height(14.dp))
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween
        ) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Icon(
                    imageVector = Icons.Rounded.NightlightRound,
                    contentDescription = null,
                    tint = MoonYellow,
                    modifier = Modifier.size(30.dp)
                )
                Spacer(modifier = Modifier.width(10.dp))
                Text(
                    text = stringResource(R.string.app_name),
                    style = MaterialTheme.typography.headlineLarge,
                    color = WarmTextPrimary
                )
            }
            Text(
                text = "共 ${books.size} 本",
                style = MaterialTheme.typography.bodyMedium,
                color = WarmTextSecondary
            )
        }

        Spacer(modifier = Modifier.height(14.dp))

        // 主导入按钮（>= 56dp 高度，方便单手大目标点击）
        Button(
            onClick = onImportClick,
            modifier = Modifier
                .fillMaxWidth()
                .heightIn(min = 58.dp)
                .testTag("import_books_button"),
            shape = RoundedCornerShape(14.dp),
            colors = ButtonDefaults.buttonColors(
                containerColor = MoonYellow,
                contentColor = NightOnAccent
            )
        ) {
            Icon(Icons.Rounded.Add, contentDescription = null, modifier = Modifier.size(26.dp))
            Spacer(modifier = Modifier.width(8.dp))
            Text(
                text = stringResource(R.string.import_books),
                fontSize = 19.sp,
                fontWeight = FontWeight.SemiBold
            )
        }

        Spacer(modifier = Modifier.height(6.dp))
        Text(
            text = stringResource(R.string.import_hint),
            style = MaterialTheme.typography.labelSmall,
            color = WarmTextMuted
        )

        Spacer(modifier = Modifier.height(14.dp))

        if (books.isEmpty()) {
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .weight(1f),
                contentAlignment = Alignment.Center
            ) {
                Column(
                    horizontalAlignment = Alignment.CenterHorizontally,
                    modifier = Modifier.padding(horizontal = 24.dp)
                ) {
                    Icon(
                        imageVector = Icons.Rounded.AutoStories,
                        contentDescription = null,
                        tint = MoonYellow.copy(alpha = 0.7f),
                        modifier = Modifier.size(64.dp)
                    )
                    Spacer(modifier = Modifier.height(18.dp))
                    Text(
                        text = stringResource(R.string.empty_bookshelf_title),
                        style = MaterialTheme.typography.titleLarge,
                        color = WarmTextPrimary
                    )
                    Spacer(modifier = Modifier.height(10.dp))
                    Text(
                        text = stringResource(R.string.empty_bookshelf_desc),
                        style = MaterialTheme.typography.bodyLarge,
                        color = WarmTextSecondary,
                        lineHeight = 28.sp
                    )
                }
            }
        } else {
            LazyColumn(
                modifier = Modifier.weight(1f),
                contentPadding = PaddingValues(bottom = 24.dp),
                verticalArrangement = Arrangement.spacedBy(12.dp)
            ) {
                items(books, key = { it.id }) { book ->
                    val isActive = playbackState.activeBookId == book.id
                    BookCard(
                        book = book,
                        isActive = isActive,
                        isPlaying = isActive && playbackState.isPlaying,
                        onClick = { onOpenBook(book) },
                        onLongClick = { actionTargetBook = book }
                    )
                }
                item {
                    Spacer(modifier = Modifier.height(6.dp))
                    Text(
                        text = "提示：长按书籍卡片可修改书名或删除书籍",
                        style = MaterialTheme.typography.labelSmall,
                        color = WarmTextMuted,
                        modifier = Modifier.padding(horizontal = 4.dp)
                    )
                }
            }
        }
    }

    // 长按操作菜单弹窗
    actionTargetBook?.let { book ->
        AlertDialog(
            onDismissRequest = { actionTargetBook = null },
            containerColor = NightSurfaceElevated,
            titleContentColor = WarmTextPrimary,
            title = {
                Text(
                    text = book.title,
                    style = MaterialTheme.typography.titleLarge,
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis
                )
            },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                    OutlinedButton(
                        onClick = {
                            actionTargetBook = null
                            renameInput = book.title
                            renameTargetBook = book
                        },
                        modifier = Modifier
                            .fillMaxWidth()
                            .heightIn(min = 56.dp)
                            .testTag("rename_book_action"),
                        shape = RoundedCornerShape(12.dp),
                        border = BorderStroke(1.dp, NightBorder),
                        colors = ButtonDefaults.outlinedButtonColors(contentColor = WarmTextPrimary)
                    ) {
                        Icon(Icons.Rounded.Edit, contentDescription = null, tint = MoonYellow)
                        Spacer(modifier = Modifier.width(10.dp))
                        Text("修改书名", fontSize = 18.sp)
                    }
                    Button(
                        onClick = {
                            actionTargetBook = null
                            deleteConfirmBook = book
                        },
                        modifier = Modifier
                            .fillMaxWidth()
                            .heightIn(min = 56.dp)
                            .testTag("delete_book_action"),
                        shape = RoundedCornerShape(12.dp),
                        colors = ButtonDefaults.buttonColors(
                            containerColor = SoftDangerContainer,
                            contentColor = SoftDanger
                        )
                    ) {
                        Icon(Icons.Rounded.Delete, contentDescription = null)
                        Spacer(modifier = Modifier.width(10.dp))
                        Text("删除书籍", fontSize = 18.sp, fontWeight = FontWeight.SemiBold)
                    }
                }
            },
            confirmButton = {
                TextButton(
                    onClick = { actionTargetBook = null },
                    modifier = Modifier.heightIn(min = 48.dp)
                ) {
                    Text("取消", fontSize = 17.sp, color = WarmTextSecondary)
                }
            }
        )
    }

    // 修改书名弹窗
    renameTargetBook?.let { book ->
        AlertDialog(
            onDismissRequest = { renameTargetBook = null },
            containerColor = NightSurfaceElevated,
            titleContentColor = WarmTextPrimary,
            title = { Text("修改书名", style = MaterialTheme.typography.titleLarge) },
            text = {
                OutlinedTextField(
                    value = renameInput,
                    onValueChange = { renameInput = it },
                    singleLine = true,
                    label = { Text("新书名", color = WarmTextSecondary) },
                    modifier = Modifier
                        .fillMaxWidth()
                        .testTag("rename_book_input"),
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
            },
            confirmButton = {
                Button(
                    onClick = {
                        if (renameInput.isNotBlank()) {
                            onRenameBook(book.id, renameInput)
                            renameTargetBook = null
                        }
                    },
                    modifier = Modifier.heightIn(min = 52.dp),
                    colors = ButtonDefaults.buttonColors(containerColor = MoonYellow, contentColor = NightOnAccent)
                ) {
                    Text("保存", fontSize = 17.sp, fontWeight = FontWeight.SemiBold)
                }
            },
            dismissButton = {
                TextButton(
                    onClick = { renameTargetBook = null },
                    modifier = Modifier.heightIn(min = 48.dp)
                ) {
                    Text("取消", fontSize = 17.sp, color = WarmTextSecondary)
                }
            }
        )
    }

    // 删除二次确认弹窗
    deleteConfirmBook?.let { book ->
        AlertDialog(
            onDismissRequest = { deleteConfirmBook = null },
            containerColor = NightSurfaceElevated,
            titleContentColor = SoftDanger,
            title = { Text("确认删除书籍？", style = MaterialTheme.typography.titleLarge) },
            text = {
                Text(
                    text = "确定要删除《${book.title}》吗？\n删除后将一并清除本地保存的书籍副本、章节和书签，无法恢复。",
                    style = MaterialTheme.typography.bodyLarge,
                    color = WarmTextPrimary,
                    lineHeight = 28.sp
                )
            },
            confirmButton = {
                Button(
                    onClick = {
                        onDeleteBook(book)
                        deleteConfirmBook = null
                    },
                    modifier = Modifier
                        .heightIn(min = 52.dp)
                        .testTag("confirm_delete_book_button"),
                    colors = ButtonDefaults.buttonColors(
                        containerColor = SoftDanger,
                        contentColor = NightBackground
                    )
                ) {
                    Text("确认删除", fontSize = 17.sp, fontWeight = FontWeight.SemiBold)
                }
            },
            dismissButton = {
                TextButton(
                    onClick = { deleteConfirmBook = null },
                    modifier = Modifier.heightIn(min = 48.dp)
                ) {
                    Text("取消", fontSize = 17.sp, color = MoonYellow)
                }
            }
        )
    }
}

@OptIn(ExperimentalFoundationApi::class)
@Composable
private fun BookCard(
    book: BookEntity,
    isActive: Boolean,
    isPlaying: Boolean,
    onClick: () -> Unit,
    onLongClick: () -> Unit
) {
    val progressRatio = if (book.totalChapters > 0) {
        ((book.currentChapterIndex + if (book.currentSentenceIndex > 0) 0.5f else 0f) / book.totalChapters.toFloat())
            .coerceIn(0f, 1f)
    } else 0f
    val progressPercent = (progressRatio * 100f).toInt()

    Card(
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(16.dp))
            .combinedClickable(
                onClick = onClick,
                onLongClick = onLongClick
            )
            .testTag("book_card_${book.id}"),
        shape = RoundedCornerShape(16.dp),
        colors = CardDefaults.cardColors(
            containerColor = if (isActive) MoonYellowContainer else NightSurface
        ),
        border = BorderStroke(
            width = if (isActive) 1.5.dp else 1.dp,
            color = if (isActive) MoonYellow.copy(alpha = 0.7f) else NightBorder
        )
    ) {
        Column(modifier = Modifier.padding(16.dp)) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Surface(
                    color = if (isActive) MoonYellow else NightSurfaceElevated,
                    shape = RoundedCornerShape(8.dp)
                ) {
                    Text(
                        text = book.format,
                        modifier = Modifier.padding(horizontal = 10.dp, vertical = 4.dp),
                        fontSize = 13.sp,
                        fontWeight = FontWeight.Bold,
                        color = if (isActive) NightOnAccent else MoonYellow
                    )
                }
                Spacer(modifier = Modifier.width(10.dp))
                Text(
                    text = book.title,
                    style = MaterialTheme.typography.titleLarge,
                    color = WarmTextPrimary,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.weight(1f)
                )
                if (isPlaying) {
                    Spacer(modifier = Modifier.width(8.dp))
                    Icon(
                        imageVector = Icons.Rounded.Headphones,
                        contentDescription = "正在播放",
                        tint = MoonYellow,
                        modifier = Modifier.size(22.dp)
                    )
                }
            }

            Spacer(modifier = Modifier.height(10.dp))

            val chapterLabel = if (book.currentChapterTitle.isNotBlank()) {
                "当前：${book.currentChapterTitle}"
            } else {
                "当前：第 ${book.currentChapterIndex + 1} 章"
            }
            Text(
                text = chapterLabel,
                style = MaterialTheme.typography.bodyMedium,
                color = WarmTextSecondary,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )

            Spacer(modifier = Modifier.height(10.dp))

            LinearProgressIndicator(
                progress = { progressRatio },
                modifier = Modifier
                    .fillMaxWidth()
                    .height(6.dp)
                    .clip(RoundedCornerShape(4.dp)),
                color = MoonYellow,
                trackColor = NightBorder
            )

            Spacer(modifier = Modifier.height(8.dp))

            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween
            ) {
                Text(
                    text = "第 ${book.currentChapterIndex + 1} / ${book.totalChapters} 章 · 第 ${book.currentSentenceIndex + 1} 句",
                    style = MaterialTheme.typography.labelMedium,
                    color = WarmTextSecondary
                )
                Text(
                    text = "$progressPercent%",
                    style = MaterialTheme.typography.labelMedium,
                    color = MoonYellow,
                    fontWeight = FontWeight.SemiBold
                )
            }
        }
    }
}
