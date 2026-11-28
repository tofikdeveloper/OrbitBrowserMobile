package com.orbitbrowser.android

import com.google.zxing.BarcodeFormat
import com.google.zxing.qrcode.QRCodeWriter
import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class LogicTest {
    private val dl = "https://github.com/tofikdeveloper/OrbitBrowserMobile/releases/download/"
    private val sum = "a".repeat(64)

    private fun asset(name: String, url: String, size: Long = 1000, digest: String? = "sha256:$sum") =
        """{"name":"$name","browser_download_url":"$url","size":$size${if (digest != null) ",\"digest\":\"$digest\"" else ""}}"""

    @Test fun versions() {
        assertTrue(Updates.newer("0.2.1", "0.2.0"))
        assertTrue(Updates.newer("0.10.0", "0.9.9"))
        assertTrue(Updates.newer("v1.0.0", "0.99.99"))
        assertFalse(Updates.newer("0.2.0", "0.2.0"))
        assertFalse(Updates.newer("0.1.9", "0.2.0"))
        assertFalse(Updates.newer("junk", "0.2.0"))
    }

    @Test fun picksNewestAndroidAsset() {
        val json = """[
          {"html_url":"d","assets":[${asset("Orbit-Browser-0.24.0-Setup.exe", dl + "v0.24.0/x.exe")}]},
          {"html_url":"a","assets":[${asset("Orbit-Browser-Mobile-0.2.0.apk", dl + "a/Orbit-Browser-Mobile-0.2.0.apk")}]},
          {"html_url":"b","assets":[${asset("Orbit-Browser-Mobile-0.3.1.apk", dl + "b/Orbit-Browser-Mobile-0.3.1.apk")}]},
          {"html_url":"draft","draft":true,"assets":[${asset("Orbit-Browser-Mobile-9.0.0.apk", dl + "c/Orbit-Browser-Mobile-9.0.0.apk")}]},
          {"html_url":"evil","assets":[${asset("Orbit-Browser-Mobile-5.0.0.apk", "https://evil.example/Orbit-Browser-Mobile-5.0.0.apk")}]}
        ]"""
        val r = Updates.pick(json, testHosts = false)!!
        assertEquals("0.3.1", r.version)
        assertEquals("b", r.page)
        assertEquals(sum, r.digest)
    }

    @Test fun testHostsOnlyWhenAllowed() {
        val json = """[{"html_url":"t","assets":[${asset("Orbit-Browser-Mobile-0.2.1.apk", "http://10.0.2.2:8765/Orbit-Browser-Mobile-0.2.1.apk")}]}]"""
        assertNull(Updates.pick(json, testHosts = false))
        assertEquals("0.2.1", Updates.pick(json, testHosts = true)!!.version)
    }

    @Test fun missingDigestIsKeptAsNull() {
        val json = """[{"html_url":"t","assets":[${asset("Orbit-Browser-Mobile-0.2.1.apk", dl + "t/Orbit-Browser-Mobile-0.2.1.apk", digest = null)}]}]"""
        assertNull(Updates.pick(json, false)!!.digest)
    }

    @Test fun syncCryptoRoundTrip() {
        val key = ByteArray(32) { it.toByte() }
        val plain = """{"v":1,"device":"Test"}""".toByteArray()
        val sealed = Sync.seal(key, plain)
        assertEquals(12 + plain.size + 16, sealed.size)
        assertArrayEquals(plain, Sync.open(key, sealed))
        val tampered = sealed.copyOf().also { it[20] = (it[20].toInt() xor 1).toByte() }
        assertTrue(runCatching { Sync.open(key, tampered) }.isFailure)
        val other = ByteArray(32) { 7 }
        assertTrue(runCatching { Sync.open(other, sealed) }.isFailure)
    }

    @Test fun qrRoundTrip() {
        val text = "orbit://pair?h=192.168.1.20&p=48123&k=AAECAwQFBgcICQoLDA0ODxAREhMUFRYXGBkaGxwdHh8&n=Desk"
        val m = QRCodeWriter().encode(text, BarcodeFormat.QR_CODE, 300, 300)
        val px = IntArray(300 * 300) { if (m.get(it % 300, it / 300)) 0xFF000000.toInt() else -1 }
        assertEquals(text, Qr.decode(px, 300, 300))
        val inverted = IntArray(px.size) { px[it] xor 0x00FFFFFF }
        assertEquals(text, Qr.decode(inverted, 300, 300))
    }
}
