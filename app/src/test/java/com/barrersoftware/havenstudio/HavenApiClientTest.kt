package com.barrersoftware.havenstudio

import com.barrersoftware.havenstudio.api.HavenApiClient
import org.junit.Assert.assertEquals
import org.junit.Test

class HavenApiClientTest {

    @Test
    fun normalizeBase_addsHttpAndStripsTrailingSlash() {
        val api = HavenApiClient()
        assertEquals("http://192.168.1.50:18799", api.normalizeBase("192.168.1.50:18799/"))
        assertEquals("https://haven.local", api.normalizeBase("  https://haven.local///  "))
        assertEquals("http://10.0.2.2:18799", api.normalizeBase("http://10.0.2.2:18799"))
    }
}
