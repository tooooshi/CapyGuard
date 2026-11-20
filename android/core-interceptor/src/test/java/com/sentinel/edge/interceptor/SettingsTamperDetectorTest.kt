package com.sentinel.edge.interceptor

import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class SettingsTamperDetectorTest {

    @Test
    fun packageDetection_coversAospAndOemPackages() {
        val expectedSettings = listOf(
            "com.android.settings",
            "com.android.packageinstaller",
            "com.google.android.packageinstaller",
            "com.samsung.android.packageinstaller",
            "com.samsung.android.lool",
            "com.miui.securitycenter",
            "com.miui.packageinstaller",
            "com.oplus.packageinstaller",
            "com.coloros.safecenter",
            "com.oplus.safecenter",
            "com.vivo.permissionmanager",
            "com.iqoo.secure",
            "com.huawei.systemmanager"
        )
        for (pkg in expectedSettings) {
            assertTrue("Expected $pkg to be recognized as Settings/Installer", SettingsTamperDetector.isSettingsOrInstallerPackage(pkg))
        }
        assertFalse(SettingsTamperDetector.isSettingsOrInstallerPackage("com.android.chrome"))
        assertFalse(SettingsTamperDetector.isSettingsOrInstallerPackage("com.whatsapp"))
    }

    @Test
    fun resourceIdDetection_triggersInNonEnglishLocalesWithCapyGuardAnchor() {
        // Spanish App Info screen with localized labels but standard AOSP resource IDs
        val spanishReason = SettingsTamperDetector.evaluateSettingsTamper(
            pkg = "com.android.settings",
            nodes = listOf(
                SettingsTamperDetector.NodeSnapshot("CapyGuard", "", "com.android.settings:id/entity_header_title"),
                SettingsTamperDetector.NodeSnapshot("Desinstalar", "", "com.android.settings:id/uninstall_button"),
                SettingsTamperDetector.NodeSnapshot("Forzar detención", "", "com.android.settings:id/force_stop_button")
            )
        )
        assertNotNull(spanishReason)

        // Japanese Accessibility Service detail page with switch_widget
        val japaneseReason = SettingsTamperDetector.evaluateSettingsTamper(
            pkg = "com.android.settings",
            nodes = listOf(
                SettingsTamperDetector.NodeSnapshot("CapyGuard Zen Shield", "", "com.android.settings:id/title"),
                SettingsTamperDetector.NodeSnapshot("使用", "", "com.android.settings:id/switch_widget")
            )
        )
        assertNotNull(japaneseReason)

        // German PackageInstaller confirmation dialog
        val germanInstallerReason = SettingsTamperDetector.evaluateSettingsTamper(
            pkg = "com.google.android.packageinstaller",
            nodes = listOf(
                SettingsTamperDetector.NodeSnapshot("Möchten Sie CapyGuard deinstallieren?", "", "android:id/message"),
                SettingsTamperDetector.NodeSnapshot("OK", "", "android:id/button1")
            )
        )
        assertNotNull(germanInstallerReason)

        // AOSP Device Admin screen
        val deviceAdminReason = SettingsTamperDetector.evaluateSettingsTamper(
            pkg = "com.android.settings",
            nodes = listOf(
                SettingsTamperDetector.NodeSnapshot("CapyGuard Zen Anti-Tamper Engine", "", "com.android.settings:id/admin_name"),
                SettingsTamperDetector.NodeSnapshot("Desactivar esta aplicación", "", "com.android.settings:id/action_button")
            )
        )
        assertNotNull(deviceAdminReason)
    }

    @Test
    fun multiLocaleActionVerbs_triggerEvenWithoutResourceIds() {
        val localizedSamples = listOf(
            "Desinstalar",
            "Désinstaller",
            "Deinstallieren",
            "アンインストール",
            "卸载",
            "제거",
            "إلغاء التثبيت",
            "अनइंस्टॉल",
            "Forçar parada",
            "강제 중지",
            "Остановить",
            "Durmaya zorla",
            "Nonaktifkan"
        )
        for (verb in localizedSamples) {
            val reason = SettingsTamperDetector.evaluateSettingsTamper(
                pkg = "com.android.settings",
                nodes = listOf(
                    SettingsTamperDetector.NodeSnapshot("CapyGuard", "", ""),
                    SettingsTamperDetector.NodeSnapshot(verb, "", "")
                )
            )
            assertNotNull("Expected localized verb '$verb' to trigger with CapyGuard anchor", reason)
        }
    }

    @Test
    fun unrelatedSettingsAndAppLists_doNotFalsePositive() {
        // WhatsApp App Info has uninstall_button & force_stop_button, but no CapyGuard anchor
        val whatsappAppInfo = SettingsTamperDetector.evaluateSettingsTamper(
            pkg = "com.android.settings",
            nodes = listOf(
                SettingsTamperDetector.NodeSnapshot("WhatsApp", "", "com.android.settings:id/entity_header_title"),
                SettingsTamperDetector.NodeSnapshot("Uninstall", "", "com.android.settings:id/uninstall_button"),
                SettingsTamperDetector.NodeSnapshot("Force stop", "", "com.android.settings:id/force_stop_button")
            )
        )
        assertNull(whatsappAppInfo)

        // App list / Battery usage row mentioning CapyGuard without any tamper action/switch/verb
        val batteryRow = SettingsTamperDetector.evaluateSettingsTamper(
            pkg = "com.android.settings",
            nodes = listOf(
                SettingsTamperDetector.NodeSnapshot("Battery usage", "", "com.android.settings:id/header"),
                SettingsTamperDetector.NodeSnapshot("CapyGuard", "", "android:id/title"),
                SettingsTamperDetector.NodeSnapshot("1%", "", "android:id/summary")
            )
        )
        assertNull(batteryRow)

        // Non-settings package
        val chromePage = SettingsTamperDetector.evaluateSettingsTamper(
            pkg = "com.android.chrome",
            nodes = listOf(
                SettingsTamperDetector.NodeSnapshot("CapyGuard", "", ""),
                SettingsTamperDetector.NodeSnapshot("Uninstall", "", "uninstall_button")
            )
        )
        assertNull(chromePage)
    }

    @Test
    fun packageInstaller_allowsLegitimateAppUpdates() {
        // Standard Obtainium / AOSP update dialog for CapyGuard
        val aospUpdatePrompt = SettingsTamperDetector.evaluateSettingsTamper(
            pkg = "com.google.android.packageinstaller",
            nodes = listOf(
                SettingsTamperDetector.NodeSnapshot("CapyGuard", "", "android:id/alertTitle"),
                SettingsTamperDetector.NodeSnapshot("Do you want to install an update to this existing application? Your existing data will not be lost.", "", "android:id/message"),
                SettingsTamperDetector.NodeSnapshot("Update", "", "android:id/button1"),
                SettingsTamperDetector.NodeSnapshot("Cancel", "", "android:id/button2")
            )
        )
        assertNull("PackageInstaller update prompt must never trigger Settings Self-Defense", aospUpdatePrompt)

        // Simple Pixel / One UI update prompt
        val simpleUpdatePrompt = SettingsTamperDetector.evaluateSettingsTamper(
            pkg = "com.android.packageinstaller",
            nodes = listOf(
                SettingsTamperDetector.NodeSnapshot("CapyGuard", "", "android:id/alertTitle"),
                SettingsTamperDetector.NodeSnapshot("Do you want to update this app?", "", "android:id/message"),
                SettingsTamperDetector.NodeSnapshot("Update", "", "android:id/button1")
            )
        )
        assertNull("Update prompt with standard button1 must be permitted", simpleUpdatePrompt)

        // Localized German update prompt
        val germanUpdatePrompt = SettingsTamperDetector.evaluateSettingsTamper(
            pkg = "com.google.android.packageinstaller",
            nodes = listOf(
                SettingsTamperDetector.NodeSnapshot("CapyGuard", "", "android:id/alertTitle"),
                SettingsTamperDetector.NodeSnapshot("Möchten Sie diese App aktualisieren?", "", "android:id/message"),
                SettingsTamperDetector.NodeSnapshot("Aktualisieren", "", "android:id/button1")
            )
        )
        assertNull("German localized update prompt must be permitted", germanUpdatePrompt)

        // Localized Japanese update prompt
        val japaneseUpdatePrompt = SettingsTamperDetector.evaluateSettingsTamper(
            pkg = "com.google.android.packageinstaller",
            nodes = listOf(
                SettingsTamperDetector.NodeSnapshot("CapyGuard", "", "android:id/alertTitle"),
                SettingsTamperDetector.NodeSnapshot("このアプリを更新しますか？", "", "android:id/message"),
                SettingsTamperDetector.NodeSnapshot("更新", "", "android:id/button1")
            )
        )
        assertNull("Japanese localized update prompt must be permitted", japaneseUpdatePrompt)
    }

    @Test
    fun packageInstaller_blocksUninstallationAttempts() {
        // English PackageInstaller uninstall dialog
        val englishUninstallReason = SettingsTamperDetector.evaluateSettingsTamper(
            pkg = "com.google.android.packageinstaller",
            nodes = listOf(
                SettingsTamperDetector.NodeSnapshot("CapyGuard", "", "android:id/alertTitle"),
                SettingsTamperDetector.NodeSnapshot("Do you want to uninstall this app?", "", "android:id/message"),
                SettingsTamperDetector.NodeSnapshot("OK", "", "android:id/button1")
            )
        )
        assertNotNull("PackageInstaller uninstall dialog must be blocked", englishUninstallReason)

        // Korean PackageInstaller uninstall dialog with '삭제'
        val koreanUninstallReason = SettingsTamperDetector.evaluateSettingsTamper(
            pkg = "com.android.packageinstaller",
            nodes = listOf(
                SettingsTamperDetector.NodeSnapshot("CapyGuard", "", "android:id/alertTitle"),
                SettingsTamperDetector.NodeSnapshot("이 앱을 삭제하시겠습니까?", "", "android:id/message"),
                SettingsTamperDetector.NodeSnapshot("확인", "", "android:id/button1")
            )
        )
        assertNotNull("Korean PackageInstaller uninstall dialog must be blocked", koreanUninstallReason)

        // Specific uninstall confirmation resource ID
        val resourceUninstallReason = SettingsTamperDetector.evaluateSettingsTamper(
            pkg = "com.samsung.android.packageinstaller",
            nodes = listOf(
                SettingsTamperDetector.NodeSnapshot("CapyGuard", "", "android:id/title"),
                SettingsTamperDetector.NodeSnapshot("OK", "", "com.samsung.android.packageinstaller:id/uninstall_confirm")
            )
        )
        assertNotNull("PackageInstaller with uninstall_confirm resource must be blocked", resourceUninstallReason)
    }
}
