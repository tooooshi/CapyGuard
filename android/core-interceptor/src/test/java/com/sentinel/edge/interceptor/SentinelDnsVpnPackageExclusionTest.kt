package com.sentinel.edge.interceptor

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class SentinelDnsVpnPackageExclusionTest {

    @Test
    fun `default disallowed packages include Android Auto to avoid communication error 21`() {
        assertTrue(
            "Android Auto package (gearhead) must be disallowed from VPN",
            SentinelDnsVpnService.DEFAULT_DISALLOWED_PACKAGES.contains(SentinelDnsVpnService.PACKAGE_ANDROID_AUTO)
        )
        assertEquals("com.google.android.projection.gearhead", SentinelDnsVpnService.PACKAGE_ANDROID_AUTO)
    }

    @Test
    fun `getDisallowedPackages includes host app package and default disallowed packages`() {
        val testHostPackage = "com.capyguard.app"
        val disallowed = SentinelDnsVpnService.getDisallowedPackages(testHostPackage)
        assertTrue(disallowed.contains(testHostPackage))
        assertTrue(disallowed.contains(SentinelDnsVpnService.PACKAGE_ANDROID_AUTO))
        assertEquals(2, disallowed.size)
    }
}
