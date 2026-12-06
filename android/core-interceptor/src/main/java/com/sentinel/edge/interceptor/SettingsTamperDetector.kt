package com.sentinel.edge.interceptor

import java.text.Normalizer
import java.util.Locale

/**
 * Pure-Kotlin locale-independent Settings / PackageInstaller tamper detector.
 * Combines:
 * 1. Expanded AOSP + OEM Settings / PackageInstaller package detection
 * 2. Mandatory CapyGuard anchor ("capyguard", "sentineledge", "com.sentinel.edge")
 * 3. Locale-independent viewIdResourceName structural matching
 * 4. NFD-normalized multi-locale action verb fallback
 */
object SettingsTamperDetector {

    val PACKAGE_INSTALLER_PACKAGES: Set<String> = setOf(
        "com.android.packageinstaller",
        "com.google.android.packageinstaller",
        "com.samsung.android.packageinstaller",
        "com.miui.packageinstaller",
        "com.oplus.packageinstaller"
    )

    val SETTINGS_PACKAGES: Set<String> = setOf(
        "com.android.settings",
        "com.samsung.android.lool",
        "com.miui.securitycenter",
        "com.coloros.safecenter",
        "com.oplus.safecenter",
        "com.vivo.permissionmanager",
        "com.iqoo.secure",
        "com.huawei.systemmanager",
        "com.android.systemui",
        "com.google.android.permissioncontroller",
        "android"
    ) + PACKAGE_INSTALLER_PACKAGES

    private val CAPYGUARD_ANCHORS = listOf(
        "capyguard",
        "com.capyguard.app",
        "sentineledge",
        "com.sentinel.edge"
    )

    // Resource entries that indicate uninstallation in PackageInstaller
    private val PACKAGE_INSTALLER_TAMPER_RESOURCE_ENTRIES = setOf(
        "uninstall_button",
        "btn_uninstall",
        "uninstall_app",
        "uninstall_confirm"
    )

    private val TAMPER_ACTION_RESOURCE_ENTRIES = setOf(
        "uninstall_button",
        "force_stop_button",
        "disable_button",
        "btn_uninstall",
        "uninstall_app",
        "uninstall_confirm",
        "middle_button",
        "right_button",
        "action_button",
        "switch_widget",
        "accessibility_service_switch",
        "switch_bar",
        "sesl_switch_track",
        "sliding_button",
        "coui_switch"
    )

    private val COMBINING_DIACRITICS = Regex("\\p{Mn}+")
    private val WHITESPACE_REGEX = Regex("\\s+")

    // Multi-locale uninstall verbs for detecting uninstallation attempts across Settings and PackageInstaller
    private val MULTI_LOCALE_UNINSTALL_VERBS = listOf(
        "uninstall", "desinstalar", "desinstaller", "deinstallieren", "disinstalla",
        "verwijderen", "odinstaluj", "удалить", "kaldır", "kaldir",
        "hapus instalan", "copot pemasangan", "アンインストール", "卸载", "解除安裝",
        "제거", "삭제", "إلغاء التثبيت", "अनइंस्टॉल"
    ).map(::normalizeForMatching)

    // Multi-locale update verbs: when present in PackageInstaller without uninstall verbs, confirms legitimate update
    private val MULTI_LOCALE_UPDATE_VERBS = listOf(
        "update", "atualizar", "actualizar", "mise a jour", "mettre a jour",
        "aktualisieren", "aggiorna", "aggiornare", "bijwerken", "zaktualizuj",
        "обновить", "guncelle", "güncelle", "perbarui", "更新", "업데이트",
        "تحديث", "अपडेट"
    ).map(::normalizeForMatching)

    // Normalized (NFD-stripped, lowercase) multi-locale action verbs
    private val MULTI_LOCALE_TAMPER_VERBS = (
        MULTI_LOCALE_UNINSTALL_VERBS + listOf(
            // Force stop
            "force stop", "forzar detencion", "forcer l'arret", "beenden erzwingen",
            "stopp erzwingen", "forcar parada", "interruzione forzata", "arresto forzato",
            "gedwongen stoppen", "wymus zatrzymanie", "остановить", "durmaya zorla",
            "paksa berhenti", "強制停止", "强行停止", "強行停止", "강제 중지",
            "إيقاف إجباري", "فرض الإيقاف", "जबरन रोकें", "फोर्स स्टॉप",
            // Deactivate / Turn off / Toggle
            "deactivate", "turn off", "use capyguard", "use sentineledge", "stop capyguard",
            "desactivar", "desactiver", "deaktivieren", "desativar", "disattiva",
            "отключить", "деактивировать", "devre disi birak", "nonaktifkan",
            "無効にする", "capyguardを使用", "capyguard を使用",
            "停用", "取消激活", "使用capyguard", "使用 capyguard",
            "비활성화", "사용 안 함", "capyguard 사용",
            "إلغاء التفعيل", "إيقاف تشغيل", "निष्क्रिय करें", "बंद करें"
        ).map(::normalizeForMatching)
    ).distinct()

    fun isSettingsOrInstallerPackage(pkg: String): Boolean = pkg in SETTINGS_PACKAGES

    fun isPackageInstaller(pkg: String): Boolean = pkg in PACKAGE_INSTALLER_PACKAGES

    internal fun normalizeForMatching(input: String): String {
        if (input.isBlank()) return ""
        val nfd = Normalizer.normalize(input, Normalizer.Form.NFD)
        val stripped = COMBINING_DIACRITICS.replace(nfd, "")
        return WHITESPACE_REGEX.replace(
            stripped.replace('’', '\'').lowercase(Locale.ROOT),
            " "
        ).trim()
    }

    internal fun extractResourceEntry(viewId: String): String {
        if (viewId.isBlank()) return ""
        return viewId.lowercase(Locale.ROOT).substringAfterLast('/').trim()
    }

    data class NodeSnapshot(
        val text: String,
        val contentDescription: String,
        val viewIdResourceName: String,
        val className: String = ""
    )

    class Tracker(private val pkg: String) {
        private val isInstaller = isPackageInstaller(pkg)
        private var mentionsCapyGuard = false
        private var tamperSignal: String? = null
        private var isUpdateDetected = false
        private var hasUninstallIndicator = false

        fun inspectNode(text: String, contentDesc: String, viewId: String) {
            val normalizedCombined = normalizeForMatching("$text $contentDesc")
            if (!mentionsCapyGuard && normalizedCombined.isNotEmpty() &&
                CAPYGUARD_ANCHORS.any { normalizedCombined.contains(it) }
            ) {
                mentionsCapyGuard = true
            }

            if (isInstaller && normalizedCombined.isNotEmpty() &&
                MULTI_LOCALE_UPDATE_VERBS.any { normalizedCombined.contains(it) }
            ) {
                isUpdateDetected = true
            }

            val entry = extractResourceEntry(viewId)

            if (isInstaller) {
                // In PackageInstaller, only uninstallation actions/verbs represent tampering.
                // Package installation/update dialogs (e.g. from Obtainium) must never be blocked.
                val matchedUninstallResource = entry.isNotEmpty() && entry in PACKAGE_INSTALLER_TAMPER_RESOURCE_ENTRIES
                val matchedUninstallVerb = if (normalizedCombined.isNotEmpty()) {
                    MULTI_LOCALE_UNINSTALL_VERBS.firstOrNull { normalizedCombined.contains(it) }
                } else null

                if (matchedUninstallResource || matchedUninstallVerb != null) {
                    hasUninstallIndicator = true
                    if (tamperSignal == null) {
                        tamperSignal = text.ifBlank { contentDesc }
                            .ifBlank { matchedUninstallVerb ?: entry }
                            .take(40)
                    }
                }
            } else {
                // Standard Settings packages (App Info, Accessibility Settings, Device Admin)
                if (tamperSignal == null) {
                    if (entry.isNotEmpty() && entry in TAMPER_ACTION_RESOURCE_ENTRIES) {
                        val label = text.ifBlank { contentDesc }.ifBlank { entry }.take(40)
                        tamperSignal = label
                        return
                    }

                    if (normalizedCombined.isNotEmpty()) {
                        val matchedVerb = MULTI_LOCALE_TAMPER_VERBS.firstOrNull { normalizedCombined.contains(it) }
                        if (matchedVerb != null) {
                            tamperSignal = text.ifBlank { contentDesc }.ifBlank { matchedVerb }.take(40)
                        }
                    }
                }
            }
        }

        fun buildTamperReason(): String? {
            if (!isSettingsOrInstallerPackage(pkg)) return null
            if (isInstaller && isUpdateDetected && !hasUninstallIndicator) {
                return null
            }
            val signal = tamperSignal ?: return null
            return if (mentionsCapyGuard) {
                "CapyGuard Settings ($signal)"
            } else {
                null
            }
        }
    }

    fun evaluateSettingsTamper(pkg: String, nodes: List<NodeSnapshot>): String? {
        if (!isSettingsOrInstallerPackage(pkg)) return null
        val tracker = Tracker(pkg)
        for (node in nodes) {
            tracker.inspectNode(
                text = node.text,
                contentDesc = node.contentDescription,
                viewId = node.viewIdResourceName
            )
        }
        return tracker.buildTamperReason()
    }
}
