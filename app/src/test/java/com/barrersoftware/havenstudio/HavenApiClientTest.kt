package com.barrersoftware.havenstudio

import com.barrersoftware.havenstudio.api.HavenApiClient
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Test

class HavenApiClientTest {

    @Test
    fun normalizeBase_addsHttpAndStripsTrailingSlash() {
        val api = HavenApiClient()
        assertEquals("http://192.168.1.50:18799", api.normalizeBase("192.168.1.50:18799/"))
        assertEquals("https://haven.local", api.normalizeBase("  https://haven.local///  "))
        assertEquals("http://10.0.2.2:18799", api.normalizeBase("http://10.0.2.2:18799"))
    }

    @Test
    fun parseQrPayload_parsesMultiIpServerPayload() {
        val api = HavenApiClient()
        val json = """{"ips":["192.168.1.42","100.84.2.15"],"port":18799,"code":"a7k9m2","username":"daniel"}"""
        val parsed = api.parseQrPayload(json)
        assertNotNull(parsed)
        assertEquals(listOf("192.168.1.42", "100.84.2.15"), parsed!!.ips)
        assertEquals(18799, parsed.port)
        assertEquals("A7K9M2", parsed.code)
        assertEquals("daniel", parsed.username)
    }

    @Test
    fun parseQrPayload_parsesMeshFqdnAndMultiIpServerPayload() {
        val api = HavenApiClient()
        val json = """{"ips":["100.95.198.162","192.168.1.42","169.254.71.125"],"port":18799,"code":"a7k9m2","username":"daniel","mesh_provider":"netbird","mesh_fqdn":"ns1003135.mesh.barrer.net"}"""
        val parsed = api.parseQrPayload(json)
        assertNotNull(parsed)
        assertEquals(listOf("ns1003135.mesh.barrer.net", "100.95.198.162", "192.168.1.42"), parsed!!.ips)
        assertEquals("netbird", parsed.meshProvider)
        assertEquals("ns1003135.mesh.barrer.net", parsed.meshFqdn)
        assertEquals(18799, parsed.port)
        assertEquals("A7K9M2", parsed.code)
        assertEquals("daniel", parsed.username)
    }

    @Test
    fun parseQrPayload_rejectsInvalidText() {
        val api = HavenApiClient()
        assertNull(api.parseQrPayload("not json at all"))
        assertNull(api.parseQrPayload("""{"ips":[],"port":18799,"code":"ABC123"}"""))
        assertNull(api.parseQrPayload("""{"ips":["10.0.2.2"],"code":"12"}"""))
    }
}
