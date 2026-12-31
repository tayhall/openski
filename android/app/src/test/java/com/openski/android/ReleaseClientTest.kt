package com.openski.android

import org.junit.Assert.*
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import java.io.File
import java.io.IOException
import java.security.MessageDigest

class ReleaseClientTest {
    @get:Rule val folder = TemporaryFolder()
    private val image = ByteArray(64) { it.toByte() }
    private val served = mutableMapOf<String, ByteArray>()
    private var offline = false
    private fun sha(b: ByteArray) = MessageDigest.getInstance("SHA-256").digest(b).joinToString("") { "%02x".format(it) }
    private fun client(dir: File) = ReleaseClient(dir) { url -> if (offline) throw IOException("no signal"); served[url] ?: throw IOException("404 $url") }

    private fun publish(tag: String, build: Int, hash: String = sha(image)) {
        served["https://x/$tag/manifest.json"] = """{"build":"b$build","apk":{"file":"app.apk","sha256":"00"},
            "firmware":[{"target":"xiao-boot","file":"xiao-boot.bin","size":${image.size},"sha256":"$hash","build_number":$build,"signature":"AQID"}]}""".toByteArray()
        served["https://x/$tag/xiao-boot.bin"] = image
    }
    private fun release(tag: String, names: List<String> = listOf("manifest.json", "xiao-boot.bin", "app.apk"), draft: Boolean = false) =
        """{"tag_name":"$tag","draft":$draft,"prerelease":true,"assets":[${names.joinToString(",") { """{"name":"$it","browser_download_url":"https://x/$tag/$it"}""" }}]}"""
    private fun list(vararg releases: String) { served[ReleaseClient.RELEASES_URL] = "[${releases.joinToString(",")}]".toByteArray() }

    @Test fun theNewestReleaseWithAManifestWins() {
        publish("build-7", 7); publish("build-6", 6)
        list(release("notes-only", listOf("readme.txt")), release("build-8", draft = true), release("build-7"), release("build-6"))
        val found = client(folder.root).latest()!!
        assertEquals(7L, found.firmware.single().buildNumber)
        assertEquals("https://x/build-7/app.apk", found.apkUrl)
        assertArrayEquals(byteArrayOf(1, 2, 3), found.firmware.single().signature)
    }

    // The order GitHub really gave: tag names as text, so build-10 came after build-6.
    @Test fun theHighestBuildNumberWinsWhateverTheListOrder() {
        publish("build-9", 9); publish("build-10", 10)
        list(release("build-9"), release("build-8", draft = true), release("build-10"))
        assertEquals(10L, client(folder.root).latest()!!.firmware.single().buildNumber)
    }

    @Test fun aDownloadIsKeptOnlyWhenItMatchesItsHash() {
        val dir = File(folder.root, "release")
        publish("build-6", 6); list(release("build-6"))
        val client = client(dir)
        client.download(client.latest()!!)
        publish("build-7", 7, hash = sha(byteArrayOf(9))); list(release("build-7"))
        assertThrows(IOException::class.java) { client.download(client.latest()!!) }
        assertEquals(6L, client.stored()!!.firmware.single().buildNumber)   // the good one is still there
        assertArrayEquals(image, client.image(client.stored()!!.firmware.single()))
    }

    @Test fun aStoredReleaseWorksWithNoSignal() {
        val dir = File(folder.root, "release")
        publish("build-6", 6); list(release("build-6"))
        client(dir).let { it.download(it.latest()!!) }
        offline = true
        assertThrows(IOException::class.java) { client(dir).latest() }
        assertEquals("b6", client(dir).stored()!!.build)
        assertNull(client(File(folder.root, "empty")).stored())
    }
}
