package com.sentinel.edge.interceptor

import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.provider.Telephony
import com.sentinel.edge.decision.DecisionEngine
import java.util.concurrent.ConcurrentHashMap

/**
 * Registry of known and dynamically discovered Android messaging/SMS/RCS packages
 * so CapyGuard guards inbound pictures across all messaging apps.
 */
object MessagingPackageRegistry {

    private val dynamicMessagingPackages: MutableSet<String> = ConcurrentHashMap.newKeySet()

    fun isMessagingPackage(pkg: String): Boolean {
        if (pkg.isBlank()) return false
        return pkg in dynamicMessagingPackages || DecisionEngine.isMessagingAppContext(pkg)
    }

    /**
     * Queries Android's default SMS provider and messaging app intent category so OEM or
     * newly installed messaging apps are automatically guarded without extra manifest permissions.
     */
    fun refreshInstalledMessagingApps(context: Context): Set<String> {
        try {
            val discovered = HashSet<String>(DecisionEngine.MESSAGING_APP_PACKAGES)
            val defaultSmsPkg = try {
                Telephony.Sms.getDefaultSmsPackage(context)
            } catch (_: Throwable) {
                null
            }
            if (!defaultSmsPkg.isNullOrBlank() &&
                defaultSmsPkg != "android" &&
                !defaultSmsPkg.contains("intentresolver") &&
                defaultSmsPkg != context.packageName
            ) {
                discovered.add(defaultSmsPkg)
            }

            val pm = context.packageManager
            val messagingIntent = Intent(Intent.ACTION_MAIN).addCategory(Intent.CATEGORY_APP_MESSAGING)
            val resolved = pm.queryIntentActivities(messagingIntent, PackageManager.MATCH_ALL)
            for (info in resolved) {
                val pkg = info.activityInfo?.packageName ?: continue
                if (pkg != "android" && !pkg.contains("intentresolver") && pkg != context.packageName) {
                    discovered.add(pkg)
                }
            }

            dynamicMessagingPackages.addAll(discovered)
            dynamicMessagingPackages.retainAll(discovered)
        } catch (_: Throwable) {
        }
        return dynamicMessagingPackages
    }

    internal fun setDynamicPackagesForTesting(packages: Set<String>) {
        dynamicMessagingPackages.clear()
        dynamicMessagingPackages.addAll(packages)
    }
}
