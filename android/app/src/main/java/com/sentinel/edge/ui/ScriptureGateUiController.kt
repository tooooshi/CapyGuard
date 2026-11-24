package com.sentinel.edge.ui

import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import com.sentinel.edge.decision.BibleRepository
import com.sentinel.edge.decision.CustomFilterManager
import com.sentinel.edge.decision.DevotionalRepository
import com.sentinel.edge.decision.ScriptureGateManager
import com.sentinel.edge.decision.ScriptureTranslationCatalog
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

/**
 * UI state and Partner-PIN-guarded actions for the Scripture Gate feature,
 * including multi-translation management, ESV BYOK, and downloadable devotionals.
 */
internal class ScriptureGateUiController(
    private val scriptureGateManager: ScriptureGateManager,
    private val bibleRepository: BibleRepository,
    private val devotionalRepository: DevotionalRepository,
    private val coroutineScope: CoroutineScope,
    private val getPartnerName: () -> String,
    private val requirePartnerUnlockOrRun: (
        condition: Boolean,
        lockedMessage: String,
        action: () -> Unit
    ) -> Unit,
    private val showStatus: (String) -> Unit
) {
    var enabled by mutableStateOf(scriptureGateManager.isScriptureGateEnabled())
    var gatedPackages by mutableStateOf(scriptureGateManager.getGatedPackages())
    var gatedWebsites by mutableStateOf(scriptureGateManager.getGatedWebsites())
    var passDurationMinutes by mutableStateOf(scriptureGateManager.getPassDurationMinutes())
    var minReadSeconds by mutableStateOf(scriptureGateManager.getMinReadSeconds())
    var todayPassages by mutableIntStateOf(scriptureGateManager.getTodayPassagesCompleted())
    var totalPassages by mutableIntStateOf(scriptureGateManager.getTotalPassagesCompleted())
    var showReaderDialog by mutableStateOf(false)
    var readerTargetPackage by mutableStateOf<String?>(null)
    var readerTargetWebsite by mutableStateOf<String?>(null)

    var selectedTranslationId by mutableStateOf(scriptureGateManager.getSelectedTranslationId())
    var downloadedTranslations by mutableStateOf(bibleRepository.getDownloadedTranslationIds())
    var esvApiKey by mutableStateOf(scriptureGateManager.getEsvApiKey())
    var esvCachedVerses by mutableIntStateOf(bibleRepository.getEsvCachedVerseCount())

    var readingMode by mutableStateOf(scriptureGateManager.getReadingMode())
    var selectedDevotionalId by mutableStateOf(scriptureGateManager.getSelectedDevotionalId())
    var installedDevotionals by mutableStateOf(devotionalRepository.getInstalledPacks())
    var isLibraryBusy by mutableStateOf(false)
    var downloadProgressText by mutableStateOf<String?>(null)

    fun refresh() {
        enabled = scriptureGateManager.isScriptureGateEnabled()
        gatedPackages = scriptureGateManager.getGatedPackages()
        gatedWebsites = scriptureGateManager.getGatedWebsites()
        passDurationMinutes = scriptureGateManager.getPassDurationMinutes()
        minReadSeconds = scriptureGateManager.getMinReadSeconds()
        todayPassages = scriptureGateManager.getTodayPassagesCompleted()
        totalPassages = scriptureGateManager.getTotalPassagesCompleted()
        selectedTranslationId = scriptureGateManager.getSelectedTranslationId()
        downloadedTranslations = bibleRepository.getDownloadedTranslationIds()
        esvApiKey = scriptureGateManager.getEsvApiKey()
        esvCachedVerses = bibleRepository.getEsvCachedVerseCount()
        readingMode = scriptureGateManager.getReadingMode()
        selectedDevotionalId = scriptureGateManager.getSelectedDevotionalId()
        installedDevotionals = devotionalRepository.getInstalledPacks()
    }

    fun toggleEnabled(wantEnabled: Boolean) {
        requirePartnerUnlockOrRun(
            !wantEnabled,
            "Locked by ${getPartnerName()}! Partner PIN required to turn off Scripture Gate."
        ) {
            scriptureGateManager.setScriptureGateEnabled(wantEnabled)
            enabled = wantEnabled
        }
    }

    fun toggleGatedPackage(packageName: String, wantGated: Boolean) {
        requirePartnerUnlockOrRun(
            !wantGated,
            "Locked by ${getPartnerName()}! Partner PIN required to un-gate an app."
        ) {
            if (wantGated) {
                scriptureGateManager.addGatedPackage(packageName)
            } else {
                scriptureGateManager.removeGatedPackage(packageName)
            }
            gatedPackages = scriptureGateManager.getGatedPackages()
        }
    }

    fun toggleGatedWebsite(domain: String, wantGated: Boolean) {
        val normalized = CustomFilterManager.normalizeDomain(domain)
        if (normalized.isBlank()) return
        requirePartnerUnlockOrRun(
            !wantGated,
            "Locked by ${getPartnerName()}! Partner PIN required to un-gate a website."
        ) {
            if (wantGated) {
                scriptureGateManager.addGatedWebsite(normalized)
            } else {
                scriptureGateManager.removeGatedWebsite(normalized)
            }
            gatedWebsites = scriptureGateManager.getGatedWebsites()
        }
    }

    fun selectPassDuration(minutes: Int) {
        requirePartnerUnlockOrRun(
            minutes > passDurationMinutes,
            "Locked by ${getPartnerName()}! Partner PIN required to lengthen unlock passes."
        ) {
            scriptureGateManager.setPassDurationMinutes(minutes)
            passDurationMinutes = scriptureGateManager.getPassDurationMinutes()
        }
    }

    fun selectMinReadSeconds(seconds: Int) {
        requirePartnerUnlockOrRun(
            seconds < minReadSeconds,
            "Locked by ${getPartnerName()}! Partner PIN required to shorten minimum read time."
        ) {
            scriptureGateManager.setMinReadSeconds(seconds)
            minReadSeconds = scriptureGateManager.getMinReadSeconds()
        }
    }

    fun selectTranslation(translationId: String) {
        scriptureGateManager.setSelectedTranslationId(translationId)
        selectedTranslationId = scriptureGateManager.getSelectedTranslationId()
    }

    fun downloadTranslation(translationId: String) {
        if (isLibraryBusy) return
        val info = ScriptureTranslationCatalog.findById(translationId)
        isLibraryBusy = true
        downloadProgressText = "Downloading ${info.code}..."
        coroutineScope.launch {
            try {
                val res = bibleRepository.downloadTranslation(info.id) { done, total ->
                    downloadProgressText = "Downloading ${info.code} ($done/$total books)..."
                }
                downloadedTranslations = bibleRepository.getDownloadedTranslationIds()
                if (res.isSuccess) {
                    selectTranslation(info.id)
                    showStatus("${info.code} downloaded for offline reading!")
                } else {
                    showStatus("${info.code} download failed: ${res.exceptionOrNull()?.message ?: "offline"}")
                }
            } finally {
                isLibraryBusy = false
                downloadProgressText = null
            }
        }
    }

    fun removeTranslation(translationId: String) {
        bibleRepository.removeDownloadedTranslation(translationId)
        downloadedTranslations = bibleRepository.getDownloadedTranslationIds()
        if (selectedTranslationId == translationId) {
            selectTranslation(ScriptureTranslationCatalog.ID_BBE)
        }
        showStatus("Removed offline translation cache.")
    }

    fun saveEsvApiKey(key: String) {
        scriptureGateManager.setEsvApiKey(key)
        esvApiKey = scriptureGateManager.getEsvApiKey()
        showStatus(
            if (esvApiKey.isNotEmpty()) {
                "ESV BYOK key saved in encrypted storage."
            } else {
                "ESV API key cleared."
            }
        )
    }

    fun clearEsvCache() {
        bibleRepository.clearEsvCache()
        esvCachedVerses = bibleRepository.getEsvCachedVerseCount()
        showStatus("Cleared ESV verse cache.")
    }

    fun selectDevotional(packId: String) {
        scriptureGateManager.setSelectedDevotionalId(packId)
        selectedDevotionalId = packId
        scriptureGateManager.setReadingMode(ScriptureGateManager.MODE_DEVOTIONAL)
        readingMode = ScriptureGateManager.MODE_DEVOTIONAL
    }

    fun downloadCuratedDevotional(packId: String) {
        if (isLibraryBusy) return
        isLibraryBusy = true
        downloadProgressText = "Downloading devotional..."
        coroutineScope.launch {
            try {
                val res = devotionalRepository.downloadCuratedPack(packId)
                installedDevotionals = devotionalRepository.getInstalledPacks()
                res.onSuccess { pack ->
                    selectDevotional(pack.id)
                    showStatus("Downloaded ${pack.title} (${pack.entries.size} readings).")
                }.onFailure { err ->
                    showStatus("Devotional download failed: ${err.message ?: "offline"}")
                }
            } finally {
                isLibraryBusy = false
                downloadProgressText = null
            }
        }
    }

    fun importDevotionalUrl(url: String) {
        if (isLibraryBusy) return
        isLibraryBusy = true
        downloadProgressText = "Importing devotional..."
        coroutineScope.launch {
            try {
                val res = devotionalRepository.importFromUrl(url)
                installedDevotionals = devotionalRepository.getInstalledPacks()
                res.onSuccess { pack ->
                    selectDevotional(pack.id)
                    showStatus("Imported ${pack.title} (${pack.entries.size} readings).")
                }.onFailure { err ->
                    showStatus("Import failed: ${err.message ?: "invalid URL"}")
                }
            } finally {
                isLibraryBusy = false
                downloadProgressText = null
            }
        }
    }

    fun importDevotionalJson(rawJson: String) {
        coroutineScope.launch {
            val res = withContext(Dispatchers.IO) { devotionalRepository.importFromJson(rawJson) }
            installedDevotionals = devotionalRepository.getInstalledPacks()
            res.onSuccess { pack ->
                selectDevotional(pack.id)
                showStatus("Imported ${pack.title} (${pack.entries.size} readings).")
            }.onFailure { err ->
                showStatus("Invalid devotional JSON: ${err.message ?: "parse error"}")
            }
        }
    }

    fun removeDevotional(packId: String) {
        devotionalRepository.removePack(packId)
        installedDevotionals = devotionalRepository.getInstalledPacks()
        if (selectedDevotionalId == packId) {
            val next = installedDevotionals.firstOrNull()?.id.orEmpty()
            scriptureGateManager.setSelectedDevotionalId(next)
            selectedDevotionalId = next
            if (next.isEmpty()) {
                scriptureGateManager.setReadingMode(ScriptureGateManager.MODE_BIBLE)
                readingMode = ScriptureGateManager.MODE_BIBLE
            }
        }
        showStatus("Removed devotional pack.")
    }

    fun openReader(targetPackage: String? = null, targetWebsite: String? = null) {
        readerTargetPackage = targetPackage
        readerTargetWebsite = targetWebsite
        showReaderDialog = true
    }

    fun dismissReader() {
        showReaderDialog = false
        readerTargetPackage = null
        readerTargetWebsite = null
        esvCachedVerses = bibleRepository.getEsvCachedVerseCount()
    }

    fun onReaderCompleted(unlockedTarget: String?) {
        showReaderDialog = false
        readerTargetPackage = null
        readerTargetWebsite = null
        todayPassages = scriptureGateManager.getTodayPassagesCompleted()
        totalPassages = scriptureGateManager.getTotalPassagesCompleted()
        gatedPackages = scriptureGateManager.getGatedPackages()
        gatedWebsites = scriptureGateManager.getGatedWebsites()
        esvCachedVerses = bibleRepository.getEsvCachedVerseCount()
        readingMode = scriptureGateManager.getReadingMode()
        if (!unlockedTarget.isNullOrBlank()) {
            showStatus("Passage completed! Unlocked for $passDurationMinutes min.")
        } else {
            showStatus("Scripture reading completed!")
        }
    }

    fun revokeAllPasses() {
        scriptureGateManager.revokeAllPasses()
        showStatus("All gated app passes revoked.")
    }
}
