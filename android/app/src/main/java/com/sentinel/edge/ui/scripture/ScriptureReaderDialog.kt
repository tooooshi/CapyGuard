package com.sentinel.edge.ui.scripture

import android.app.Activity
import android.content.Intent
import android.net.Uri
import androidx.activity.compose.BackHandler
import androidx.compose.foundation.BorderStroke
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
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.FilterChip
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.sentinel.edge.decision.BibleBook
import com.sentinel.edge.decision.BibleRepository
import com.sentinel.edge.decision.ComprehensionChallenge
import com.sentinel.edge.decision.DevotionalEntry
import com.sentinel.edge.decision.DevotionalPack
import com.sentinel.edge.decision.DevotionalRepository
import com.sentinel.edge.decision.ScriptureGateManager
import com.sentinel.edge.decision.ScripturePassage
import com.sentinel.edge.decision.ScriptureTranslationCatalog
import com.sentinel.edge.ui.theme.CapyGuardColors
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.withContext

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun ScriptureReaderDialog(
    targetPackage: String?,
    targetWebsite: String? = null,
    bibleRepository: BibleRepository,
    scriptureGateManager: ScriptureGateManager,
    devotionalRepository: DevotionalRepository? = null,
    onDismiss: () -> Unit,
    onCompleted: (unlockedTarget: String?) -> Unit
) {
    val context = LocalContext.current
    val minReadSeconds = remember { scriptureGateManager.getMinReadSeconds() }
    val passDurationMin = remember { scriptureGateManager.getPassDurationMinutes() }
    val activeTranslationId = remember { scriptureGateManager.getSelectedTranslationId() }
    val activeTranslationInfo = remember(activeTranslationId) {
        ScriptureTranslationCatalog.findById(activeTranslationId)
    }

    val targetAppLabel = remember(targetPackage, targetWebsite) {
        if (!targetWebsite.isNullOrBlank()) {
            targetWebsite
        } else if (!targetPackage.isNullOrBlank()) {
            try {
                val pm = context.packageManager
                pm.getApplicationLabel(pm.getApplicationInfo(targetPackage, 0)).toString()
            } catch (_: Exception) {
                targetPackage
            }
        } else {
            null
        }
    }

    var readingMode by remember { mutableStateOf(scriptureGateManager.getReadingMode()) }
    var books by remember { mutableStateOf<List<BibleBook>>(emptyList()) }
    var passage by remember { mutableStateOf<ScripturePassage?>(null) }
    var installedPacks by remember { mutableStateOf<List<DevotionalPack>>(emptyList()) }
    var activePack by remember { mutableStateOf<DevotionalPack?>(null) }
    var activeDevotionalEntry by remember { mutableStateOf<DevotionalEntry?>(null) }
    var challenge by remember { mutableStateOf<ComprehensionChallenge?>(null) }
    var secondsRemaining by remember { mutableIntStateOf(minReadSeconds) }
    var selectedAnswer by remember { mutableStateOf<String?>(null) }
    var answerError by remember { mutableStateOf(false) }
    var showBookPicker by remember { mutableStateOf(false) }
    var showChapterPicker by remember { mutableStateOf(false) }
    var showAllBooksPicker by remember { mutableStateOf(false) }
    var reloadNonce by remember { mutableIntStateOf(0) }

    var loadError by remember { mutableStateOf<String?>(null) }
    var isLoading by remember { mutableStateOf(true) }

    LaunchedEffect(reloadNonce, readingMode) {
        isLoading = true
        loadError = null
        selectedAnswer = null
        answerError = false
        try {
            val packs = withContext(Dispatchers.IO) {
                devotionalRepository?.getInstalledPacks().orEmpty()
            }
            installedPacks = packs

            if (readingMode == ScriptureGateManager.MODE_DEVOTIONAL && packs.isNotEmpty()) {
                val savedId = scriptureGateManager.getSelectedDevotionalId()
                val chosen = packs.firstOrNull { it.id == savedId } ?: packs.first()
                activePack = chosen
                val entryIdx = scriptureGateManager.getDevotionalEntryIndex()
                val entry = if (chosen.entries.isNotEmpty()) {
                    chosen.entries[entryIdx % chosen.entries.size]
                } else {
                    null
                }
                activeDevotionalEntry = entry
                passage = null
                challenge = entry?.let { DevotionalRepository.buildComprehensionChallenge(it) }
            } else {
                activePack = null
                activeDevotionalEntry = null
                val loadedBooks = withContext(Dispatchers.IO) {
                    bibleRepository.getBooks(activeTranslationId)
                }
                books = loadedBooks
                val loadedPassage = bibleRepository.getPassageAsync(
                    bookIndex = scriptureGateManager.getCurrentBookIndex(),
                    chapterIndex = scriptureGateManager.getCurrentChapterIndex(),
                    startVerseIndex = scriptureGateManager.getCurrentVerseOffset(),
                    translationId = activeTranslationId,
                    esvApiKey = scriptureGateManager.getEsvApiKey()
                )
                passage = loadedPassage
                challenge = loadedPassage?.let { BibleRepository.buildComprehensionChallenge(it) }
            }
        } catch (e: Throwable) {
            loadError = "${e.javaClass.simpleName}: ${e.message}"
        } finally {
            isLoading = false
        }
    }

    val hasContent = if (readingMode == ScriptureGateManager.MODE_DEVOTIONAL && installedPacks.isNotEmpty()) {
        activeDevotionalEntry != null
    } else {
        passage != null
    }

    LaunchedEffect(passage, activeDevotionalEntry, readingMode, minReadSeconds) {
        if (!hasContent) return@LaunchedEffect
        secondsRemaining = minReadSeconds
        while (secondsRemaining > 0) {
            delay(1000L)
            secondsRemaining--
        }
    }

    val timerDone = secondsRemaining <= 0
    val challengePassed = challenge == null || selectedAnswer == challenge?.correctWord
    val canUnlock = hasContent && timerDone && challengePassed && !isLoading
    val onNavigatePrevAction: () -> Unit = {
        if (readingMode == ScriptureGateManager.MODE_DEVOTIONAL && activePack != null) {
            val total = activePack!!.entries.size
            if (total > 0) {
                val prev = (scriptureGateManager.getDevotionalEntryIndex() - 1 + total) % total
                scriptureGateManager.setDevotionalEntryIndex(prev)
                reloadNonce++
            }
        } else {
            val currentPassage = passage
            if (currentPassage != null) {
                val curOffset = scriptureGateManager.getCurrentVerseOffset()
                if (curOffset > 0) {
                    val newOffset = (curOffset - 6).coerceAtLeast(0)
                    scriptureGateManager.setReadingPosition(
                        currentPassage.bookIndex,
                        currentPassage.chapterNumber - 1,
                        newOffset
                    )
                } else if (currentPassage.chapterNumber > 1) {
                    val prevChapter = currentPassage.chapterNumber - 2
                    scriptureGateManager.setReadingPosition(
                        currentPassage.bookIndex,
                        prevChapter,
                        0
                    )
                } else if (currentPassage.bookIndex > 0) {
                    val prevBook = currentPassage.bookIndex - 1
                    scriptureGateManager.switchToBook(prevBook)
                }
                reloadNonce++
            }
        }
    }

    val onNavigateNextAction: () -> Unit = {
        if (readingMode == ScriptureGateManager.MODE_DEVOTIONAL && activePack != null) {
            val total = activePack!!.entries.size
            if (total > 0) {
                val next = (scriptureGateManager.getDevotionalEntryIndex() + 1) % total
                scriptureGateManager.setDevotionalEntryIndex(next)
                reloadNonce++
            }
        } else {
            val currentPassage = passage
            if (currentPassage != null) {
                val currentBookChapters = books.getOrNull(currentPassage.bookIndex)?.chapters?.size ?: 1
                if (currentPassage.endVerse < currentPassage.totalVersesInChapter) {
                    scriptureGateManager.setReadingPosition(
                        currentPassage.bookIndex,
                        currentPassage.chapterNumber - 1,
                        currentPassage.endVerse
                    )
                } else if (currentPassage.chapterNumber < currentBookChapters) {
                    scriptureGateManager.setReadingPosition(
                        currentPassage.bookIndex,
                        currentPassage.chapterNumber,
                        0
                    )
                } else {
                    val nextBook = (currentPassage.bookIndex + 1) % books.size.coerceAtLeast(1)
                    scriptureGateManager.switchToBook(nextBook)
                }
                reloadNonce++
            }
        }
    }

    BackHandler(onBack = onDismiss)

    Surface(
        modifier = Modifier.fillMaxSize(),
        color = MaterialTheme.colorScheme.background
    ) {
            Column(
                modifier = Modifier
                    .fillMaxSize()
                    .padding(horizontal = 20.dp, vertical = 18.dp)
            ) {
                ReaderHeaderRow(
                    targetAppLabel = targetAppLabel,
                    passDurationMin = passDurationMin,
                    translationCode = passage?.translationCode ?: activeTranslationInfo.code,
                    isDevotional = readingMode == ScriptureGateManager.MODE_DEVOTIONAL && activePack != null,
                    onDismiss = onDismiss
                )

                if (installedPacks.isNotEmpty()) {
                    Spacer(modifier = Modifier.height(6.dp))
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        FilterChip(
                            selected = readingMode == ScriptureGateManager.MODE_BIBLE,
                            onClick = {
                                scriptureGateManager.setReadingMode(ScriptureGateManager.MODE_BIBLE)
                                readingMode = ScriptureGateManager.MODE_BIBLE
                            },
                            label = { Text("📖 Bible (${activeTranslationInfo.code})") }
                        )
                        FilterChip(
                            selected = readingMode == ScriptureGateManager.MODE_DEVOTIONAL,
                            onClick = {
                                scriptureGateManager.setReadingMode(ScriptureGateManager.MODE_DEVOTIONAL)
                                readingMode = ScriptureGateManager.MODE_DEVOTIONAL
                            },
                            label = { Text("🕊️ Devotionals") }
                        )
                    }
                }

                Spacer(modifier = Modifier.height(10.dp))

                val timerProgress = if (minReadSeconds > 0) {
                    1f - (secondsRemaining.toFloat() / minReadSeconds.toFloat())
                } else {
                    1f
                }
                LinearProgressIndicator(
                    progress = { timerProgress.coerceIn(0f, 1f) },
                    modifier = Modifier.fillMaxWidth(),
                    color = if (timerDone) CapyGuardColors.SuccessLight else CapyGuardColors.Primary,
                    trackColor = MaterialTheme.colorScheme.surfaceVariant
                )
                Spacer(modifier = Modifier.height(6.dp))
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text(
                        text = if (timerDone) {
                            "✓ Read timer complete"
                        } else {
                            "Read carefully • ${secondsRemaining}s remaining"
                        },
                        style = MaterialTheme.typography.labelMedium,
                        fontFamily = FontFamily.Monospace,
                        color = if (timerDone) CapyGuardColors.SuccessLight else CapyGuardColors.WarningText
                    )
                    if (readingMode == ScriptureGateManager.MODE_BIBLE) {
                        Row(horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                            TextButton(onClick = { showChapterPicker = true }) {
                                Text("Chapters")
                            }
                            TextButton(onClick = { showBookPicker = !showBookPicker }) {
                                Text(if (showBookPicker) "Hide Books" else "Switch Book")
                            }
                        }
                    }
                }

                if (readingMode == ScriptureGateManager.MODE_BIBLE && showBookPicker && books.isNotEmpty()) {
                    FlowRow(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(bottom = 8.dp),
                        horizontalArrangement = Arrangement.spacedBy(6.dp),
                        verticalArrangement = Arrangement.spacedBy(4.dp)
                    ) {
                        val quickBooks = listOf(18, 19, 39, 42, 44, 48, 58)
                        quickBooks.filter { it < books.size }.forEach { idx ->
                            val b = books[idx]
                            FilterChip(
                                selected = passage?.bookIndex == idx,
                                onClick = {
                                    scriptureGateManager.switchToBook(idx)
                                    showBookPicker = false
                                    reloadNonce++
                                },
                                label = { Text(b.name, style = MaterialTheme.typography.labelSmall) }
                            )
                        }
                        FilterChip(
                            selected = false,
                            onClick = {
                                showBookPicker = false
                                showAllBooksPicker = true
                            },
                            label = { Text("All 66 Books…", style = MaterialTheme.typography.labelSmall, fontWeight = FontWeight.Bold) }
                        )
                    }
                }

                if (readingMode == ScriptureGateManager.MODE_DEVOTIONAL && installedPacks.size > 1) {
                    FlowRow(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(bottom = 8.dp),
                        horizontalArrangement = Arrangement.spacedBy(6.dp)
                    ) {
                        installedPacks.forEach { pack ->
                            FilterChip(
                                selected = activePack?.id == pack.id,
                                onClick = {
                                    scriptureGateManager.setSelectedDevotionalId(pack.id)
                                    reloadNonce++
                                },
                                label = { Text(pack.title, style = MaterialTheme.typography.labelSmall) }
                            )
                        }
                    }
                }

                if (!hasContent) {
                    val err = loadError ?: bibleRepository.lastAssetError
                    val message = when {
                        err != null -> "Unable to load Scripture: $err"
                        !isLoading -> "Unable to load Scripture (books=${books.size})"
                        else -> "Loading Scripture..."
                    }
                    Text(
                        text = message,
                        style = MaterialTheme.typography.bodyMedium,
                        color = if (err != null || !isLoading) MaterialTheme.colorScheme.error else MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier.padding(vertical = 24.dp)
                    )
                } else {
                    Surface(
                        color = MaterialTheme.colorScheme.surface,
                        shape = RoundedCornerShape(16.dp),
                        border = BorderStroke(1.dp, MaterialTheme.colorScheme.surfaceVariant),
                        modifier = Modifier
                            .weight(1f)
                            .fillMaxWidth()
                    ) {
                        Column(
                            modifier = Modifier
                                .fillMaxSize()
                                .verticalScroll(rememberScrollState())
                                .padding(16.dp),
                            verticalArrangement = Arrangement.spacedBy(12.dp)
                        ) {
                            val currentPassage = passage
                            val currentEntry = activeDevotionalEntry
                            val currentPack = activePack

                            if (readingMode == ScriptureGateManager.MODE_DEVOTIONAL &&
                                currentEntry != null &&
                                currentPack != null
                            ) {
                                DevotionalContentView(
                                    pack = currentPack,
                                    entry = currentEntry,
                                    onNavigatePrevious = onNavigatePrevAction,
                                    onNavigateNext = onNavigateNextAction
                                )
                            } else if (currentPassage != null) {
                                BiblePassageContentView(
                                    passage = currentPassage,
                                    onNavigatePrevious = onNavigatePrevAction,
                                    onNavigateNext = onNavigateNextAction,
                                    onOpenChapterPicker = { showChapterPicker = true }
                                )
                            }

                            val activeChallenge = challenge
                            if (timerDone && activeChallenge != null) {
                                ComprehensionCheckCard(
                                    challenge = activeChallenge,
                                    selectedAnswer = selectedAnswer,
                                    answerError = answerError,
                                    challengePassed = challengePassed,
                                    onSelectOption = { option ->
                                        selectedAnswer = option
                                        answerError = option != activeChallenge.correctWord
                                    }
                                )
                            }
                        }
                    }

                    Spacer(modifier = Modifier.height(14.dp))

                    Button(
                        onClick = {
                            if (readingMode == ScriptureGateManager.MODE_DEVOTIONAL && activePack != null) {
                                scriptureGateManager.advanceDevotionalEntry(activePack!!.entries.size)
                            } else {
                                val currentPassage = passage
                                if (currentPassage != null) {
                                    val currentBookChapters =
                                        books.getOrNull(currentPassage.bookIndex)?.chapters?.size ?: 1
                                    scriptureGateManager.advancePassage(
                                        versesRead = currentPassage.verses.size,
                                        totalVersesInChapter = currentPassage.totalVersesInChapter,
                                        currentBookChaptersCount = currentBookChapters,
                                        totalBooksCount = books.size.coerceAtLeast(1)
                                    )
                                }
                            }
                            if (!targetWebsite.isNullOrBlank()) {
                                scriptureGateManager.grantWebsiteUnlockPass(targetWebsite)
                                try {
                                    val browserIntent = Intent(Intent.ACTION_VIEW, Uri.parse("https://$targetWebsite")).apply {
                                        if (!targetPackage.isNullOrBlank()) {
                                            setPackage(targetPackage)
                                        }
                                        flags = Intent.FLAG_ACTIVITY_NEW_TASK
                                    }
                                    context.startActivity(browserIntent)
                                } catch (_: Exception) {
                                }
                                (context as? Activity)?.finish()
                                onCompleted(targetWebsite)
                            } else if (!targetPackage.isNullOrBlank()) {
                                scriptureGateManager.grantUnlockPass(targetPackage)
                                try {
                                    val launchIntent = context.packageManager.getLaunchIntentForPackage(targetPackage)
                                    if (launchIntent != null) {
                                        context.startActivity(launchIntent)
                                    }
                                } catch (_: Exception) {
                                }
                                (context as? Activity)?.finish()
                                onCompleted(targetPackage)
                            } else {
                                onCompleted(null)
                            }
                        },
                        enabled = canUnlock,
                        colors = ButtonDefaults.buttonColors(
                            containerColor = CapyGuardColors.Primary,
                            contentColor = Color.White
                        ),
                        shape = RoundedCornerShape(12.dp),
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(50.dp)
                    ) {
                        val btnLabel = when {
                            !timerDone -> "Read for ${secondsRemaining}s..."
                            !challengePassed -> "Complete Quick Check Above"
                            targetAppLabel != null -> "✓ Unlock $targetAppLabel for $passDurationMin min"
                            else -> "✓ Mark Reading Complete"
                        }
                        Text(btnLabel, fontWeight = FontWeight.Bold)
                    }

                    if (!targetPackage.isNullOrBlank() || !targetWebsite.isNullOrBlank()) {
                        Spacer(modifier = Modifier.height(6.dp))
                        OutlinedButton(
                            onClick = onDismiss,
                            shape = RoundedCornerShape(12.dp),
                            modifier = Modifier.fillMaxWidth()
                        ) {
                            Text("Stay Off $targetAppLabel")
                        }
                    }
                }
            }
        }

    if (showChapterPicker && passage != null) {
        val currentBook = books.getOrNull(passage!!.bookIndex)
        val totalChapters = currentBook?.chapters?.size ?: 1
        ChapterPickerDialog(
            bookName = passage!!.bookName,
            totalChapters = totalChapters,
            currentChapterIndex = passage!!.chapterNumber - 1,
            onSelectChapter = { selectedChapter ->
                scriptureGateManager.setReadingPosition(passage!!.bookIndex, selectedChapter, 0)
                showChapterPicker = false
                reloadNonce++
            },
            onDismiss = { showChapterPicker = false }
        )
    }

    if (showAllBooksPicker && books.isNotEmpty()) {
        BookPickerDialog(
            books = books,
            currentBookIndex = passage?.bookIndex ?: scriptureGateManager.getCurrentBookIndex(),
            onSelectBook = { selectedBookIdx ->
                scriptureGateManager.switchToBook(selectedBookIdx)
                showAllBooksPicker = false
                reloadNonce++
            },
            onDismiss = { showAllBooksPicker = false }
        )
    }
}

@Composable
private fun ReaderHeaderRow(
    targetAppLabel: String?,
    passDurationMin: Int,
    translationCode: String,
    isDevotional: Boolean,
    onDismiss: () -> Unit
) {
    Row(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.SpaceBetween,
        verticalAlignment = Alignment.CenterVertically
    ) {
        Column(modifier = Modifier.weight(1f)) {
            Text(
                text = "📖 Scripture Gate",
                style = MaterialTheme.typography.titleLarge,
                fontWeight = FontWeight.Bold,
                color = CapyGuardColors.WarningText
            )
            Text(
                text = when {
                    targetAppLabel != null -> "Read to unlock $targetAppLabel ($passDurationMin min pass)"
                    isDevotional -> "Daily Devotional reading"
                    else -> "Daily Bible reading ($translationCode)"
                },
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
        }
        TextButton(onClick = onDismiss) {
            Text("Close")
        }
    }
}

@Composable
private fun BiblePassageContentView(
    passage: ScripturePassage,
    onNavigatePrevious: () -> Unit,
    onNavigateNext: () -> Unit,
    onOpenChapterPicker: () -> Unit
) {
    if (passage.isFallback && !passage.fallbackNote.isNullOrBlank()) {
        Surface(
            color = MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.45f),
            shape = RoundedCornerShape(8.dp),
            modifier = Modifier.fillMaxWidth()
        ) {
            Text(
                text = passage.fallbackNote.orEmpty(),
                style = MaterialTheme.typography.labelSmall,
                color = CapyGuardColors.WarningText,
                modifier = Modifier.padding(horizontal = 10.dp, vertical = 6.dp)
            )
        }
    }

    Row(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.SpaceBetween,
        verticalAlignment = Alignment.CenterVertically
    ) {
        OutlinedButton(
            onClick = onNavigatePrevious,
            contentPadding = PaddingValues(horizontal = 12.dp, vertical = 6.dp),
            shape = RoundedCornerShape(8.dp)
        ) {
            Text("◀", fontWeight = FontWeight.Bold, fontSize = 16.sp)
        }

        Surface(
            shape = RoundedCornerShape(8.dp),
            color = MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.45f),
            border = BorderStroke(1.dp, MaterialTheme.colorScheme.primary.copy(alpha = 0.25f)),
            modifier = Modifier.clickable { onOpenChapterPicker() }
        ) {
            Row(
                modifier = Modifier.padding(horizontal = 10.dp, vertical = 6.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(4.dp)
            ) {
                Text(
                    text = "${passage.bookName} ${passage.chapterNumber}:${passage.startVerse}-${passage.endVerse} (${passage.translationCode}) ▾",
                    style = MaterialTheme.typography.titleSmall,
                    fontWeight = FontWeight.Bold,
                    color = CapyGuardColors.WarningText
                )
            }
        }

        OutlinedButton(
            onClick = onNavigateNext,
            contentPadding = PaddingValues(horizontal = 12.dp, vertical = 6.dp),
            shape = RoundedCornerShape(8.dp)
        ) {
            Text("▶", fontWeight = FontWeight.Bold, fontSize = 16.sp)
        }
    }

    passage.verses.forEach { verse ->
        Text(
            text = "${verse.number}. ${verse.text}",
            fontSize = 16.sp,
            lineHeight = 24.sp,
            color = MaterialTheme.colorScheme.onSurface
        )
    }
    if (!passage.attribution.isNullOrBlank()) {
        Text(
            text = passage.attribution.orEmpty(),
            style = MaterialTheme.typography.labelSmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant
        )
    }
}

@Composable
private fun DevotionalContentView(
    pack: DevotionalPack,
    entry: DevotionalEntry,
    onNavigatePrevious: () -> Unit,
    onNavigateNext: () -> Unit
) {
    Row(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.SpaceBetween,
        verticalAlignment = Alignment.CenterVertically
    ) {
        OutlinedButton(
            onClick = onNavigatePrevious,
            contentPadding = PaddingValues(horizontal = 12.dp, vertical = 6.dp),
            shape = RoundedCornerShape(8.dp)
        ) {
            Text("◀", fontWeight = FontWeight.Bold, fontSize = 16.sp)
        }

        Text(
            text = "${pack.title} • Day ${entry.day}",
            style = MaterialTheme.typography.labelMedium,
            fontWeight = FontWeight.Bold,
            color = CapyGuardColors.WarningText
        )

        OutlinedButton(
            onClick = onNavigateNext,
            contentPadding = PaddingValues(horizontal = 12.dp, vertical = 6.dp),
            shape = RoundedCornerShape(8.dp)
        ) {
            Text("▶", fontWeight = FontWeight.Bold, fontSize = 16.sp)
        }
    }
    Text(
        text = entry.title,
        style = MaterialTheme.typography.titleMedium,
        fontWeight = FontWeight.Bold,
        color = MaterialTheme.colorScheme.onSurface
    )
    if (entry.scriptureRef.isNotBlank()) {
        Text(
            text = entry.scriptureRef,
            style = MaterialTheme.typography.bodySmall,
            fontStyle = FontStyle.Italic,
            color = CapyGuardColors.WarningText
        )
    }
    Text(
        text = entry.body,
        fontSize = 16.sp,
        lineHeight = 24.sp,
        color = MaterialTheme.colorScheme.onSurface
    )
    val meta = listOfNotNull(
        pack.author.takeIf { it.isNotBlank() },
        pack.editionNote.takeIf { it.isNotBlank() }
    ).joinToString(" • ")
    if (meta.isNotBlank()) {
        Text(
            text = meta,
            style = MaterialTheme.typography.labelSmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant
        )
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun ChapterPickerDialog(
    bookName: String,
    totalChapters: Int,
    currentChapterIndex: Int,
    onSelectChapter: (Int) -> Unit,
    onDismiss: () -> Unit
) {
    val count = totalChapters.coerceAtLeast(1)
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("Select Chapter — $bookName") },
        text = {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .heightIn(max = 380.dp)
                    .verticalScroll(rememberScrollState()),
                verticalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                FlowRow(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                    verticalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    for (c in 0 until count) {
                        val isSelected = c == currentChapterIndex
                        FilterChip(
                            selected = isSelected,
                            onClick = { onSelectChapter(c) },
                            label = { Text("${c + 1}") }
                        )
                    }
                }
            }
        },
        confirmButton = {},
        dismissButton = {
            TextButton(onClick = onDismiss) {
                Text("Cancel")
            }
        }
    )
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun BookPickerDialog(
    books: List<BibleBook>,
    currentBookIndex: Int,
    onSelectBook: (Int) -> Unit,
    onDismiss: () -> Unit
) {
    var searchQuery by remember { mutableStateOf("") }
    val oldTestament = remember(books) { books.filter { it.index in 0..38 } }
    val newTestament = remember(books) { books.filter { it.index >= 39 } }

    val filteredBooks = remember(books, searchQuery) {
        if (searchQuery.isBlank()) null
        else books.filter { it.name.contains(searchQuery.trim(), ignoreCase = true) }
    }

    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("Select Book of the Bible") },
        text = {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .heightIn(max = 420.dp),
                verticalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                OutlinedTextField(
                    value = searchQuery,
                    onValueChange = { searchQuery = it },
                    placeholder = { Text("Search 66 books...") },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth()
                )

                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .weight(1f, fill = false)
                        .verticalScroll(rememberScrollState()),
                    verticalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    if (filteredBooks != null) {
                        Text(
                            text = "Search Results (${filteredBooks.size})",
                            style = MaterialTheme.typography.labelMedium,
                            color = CapyGuardColors.WarningText
                        )
                        FlowRow(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.spacedBy(6.dp),
                            verticalArrangement = Arrangement.spacedBy(6.dp)
                        ) {
                            filteredBooks.forEach { book ->
                                FilterChip(
                                    selected = book.index == currentBookIndex,
                                    onClick = { onSelectBook(book.index) },
                                    label = { Text(book.name, style = MaterialTheme.typography.labelSmall) }
                                )
                            }
                        }
                    } else {
                        Text(
                            text = "Old Testament (39 books)",
                            style = MaterialTheme.typography.labelMedium,
                            fontWeight = FontWeight.Bold,
                            color = CapyGuardColors.WarningText
                        )
                        FlowRow(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.spacedBy(6.dp),
                            verticalArrangement = Arrangement.spacedBy(6.dp)
                        ) {
                            oldTestament.forEach { book ->
                                FilterChip(
                                    selected = book.index == currentBookIndex,
                                    onClick = { onSelectBook(book.index) },
                                    label = { Text(book.name, style = MaterialTheme.typography.labelSmall) }
                                )
                            }
                        }

                        Spacer(modifier = Modifier.height(6.dp))

                        Text(
                            text = "New Testament (27 books)",
                            style = MaterialTheme.typography.labelMedium,
                            fontWeight = FontWeight.Bold,
                            color = CapyGuardColors.WarningText
                        )
                        FlowRow(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.spacedBy(6.dp),
                            verticalArrangement = Arrangement.spacedBy(6.dp)
                        ) {
                            newTestament.forEach { book ->
                                FilterChip(
                                    selected = book.index == currentBookIndex,
                                    onClick = { onSelectBook(book.index) },
                                    label = { Text(book.name, style = MaterialTheme.typography.labelSmall) }
                                )
                            }
                        }
                    }
                }
            }
        },
        confirmButton = {},
        dismissButton = {
            TextButton(onClick = onDismiss) {
                Text("Close")
            }
        }
    )
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun ComprehensionCheckCard(
    challenge: ComprehensionChallenge,
    selectedAnswer: String?,
    answerError: Boolean,
    challengePassed: Boolean,
    onSelectOption: (String) -> Unit
) {
    Spacer(modifier = Modifier.height(6.dp))
    Surface(
        color = MaterialTheme.colorScheme.background,
        shape = RoundedCornerShape(12.dp),
        border = BorderStroke(1.dp, CapyGuardColors.OutlineAmber),
        modifier = Modifier.fillMaxWidth()
    ) {
        Column(
            modifier = Modifier.padding(12.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            Text(
                text = "Quick Check (${challenge.verseNumber})",
                style = MaterialTheme.typography.labelLarge,
                fontWeight = FontWeight.Bold,
                color = CapyGuardColors.WarningText
            )
            Text(
                text = challenge.promptWithBlank,
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
            FlowRow(
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                verticalArrangement = Arrangement.spacedBy(6.dp)
            ) {
                challenge.options.forEach { option ->
                    FilterChip(
                        selected = selectedAnswer == option,
                        onClick = { onSelectOption(option) },
                        label = { Text(option) }
                    )
                }
            }
            if (answerError) {
                Text(
                    text = "Not quite — check the reading above.",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.error
                )
            } else if (challengePassed) {
                Text(
                    text = "✓ Verified!",
                    style = MaterialTheme.typography.bodySmall,
                    color = CapyGuardColors.SuccessLight
                )
            }
        }
    }
}
