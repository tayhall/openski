package com.openski.android

import org.json.JSONArray
import org.json.JSONObject
import java.io.File
import java.io.IOException
import java.net.HttpURLConnection
import java.net.URL
import java.security.MessageDigest
import java.util.Base64

class FirmwareImage(val target: String, val file: String, val size: Int, val sha256: String,
    val buildNumber: Long, val signature: ByteArray, val url: String)
class Release(val build: String, val apkUrl: String?, val firmware: List<FirmwareImage>)

/** The app and boot builds published by the release workflow. Firmware is downloaded ahead and kept, so a boot
 *  can be updated with no signal. Blocking: call from a background thread. */
class ReleaseClient(private val dir: File, private val fetch: (String) -> ByteArray = ::httpGet) {

    /** The published release with the highest build number that carries a manifest, or null. GitHub does not list
     *  releases in build order ("build-10" sorts below "build-9"). Throws when it cannot be reached. */
    fun latest(): Release? {
        val releases = JSONArray(String(fetch(RELEASES_URL), Charsets.UTF_8))
        val published = (0 until releases.length()).map(releases::getJSONObject).filterNot { it.optBoolean("draft") }
        for (release in published.sortedByDescending { it.optString("tag_name").substringAfterLast('-').toLongOrNull() ?: -1L }) {
            val assets = release.getJSONArray("assets")
            val urls = (0 until assets.length()).associate { assets.getJSONObject(it).let { a -> a.getString("name") to a.getString("browser_download_url") } }
            val manifest = urls["manifest.json"] ?: continue
            return parse(String(fetch(manifest), Charsets.UTF_8), urls)
        }
        return null
    }

    /** Fetches every firmware image, checks each against its hash, and only then replaces what was kept. */
    fun download(release: Release) {
        val images = release.firmware.associateWith { image ->
            fetch(image.url).also { if (it.size != image.size || sha256(it) != image.sha256) throw IOException("${image.file} is damaged. Download it again.") }
        }
        val next = File(dir.path + ".part")
        next.deleteRecursively()
        if (!next.mkdirs()) throw IOException("Could not store the download")
        images.forEach { (image, bytes) -> File(next, image.file).writeBytes(bytes) }
        File(next, "release.json").writeText(toJson(release).toString())
        dir.deleteRecursively()
        if (!next.renameTo(dir)) throw IOException("Could not store the download")
    }

    fun stored(): Release? = try {
        val json = JSONObject(File(dir, "release.json").readText())
        parse(json.toString(), json.getJSONObject("urls").let { u -> u.keys().asSequence().associateWith { u.getString(it) } })
    } catch (_: Exception) { null }

    fun image(image: FirmwareImage): ByteArray = File(dir, image.file).readBytes()

    private fun parse(manifest: String, urls: Map<String, String>): Release {
        val json = JSONObject(manifest)
        val list = json.getJSONArray("firmware")
        val firmware = (0 until list.length()).map { list.getJSONObject(it) }.map {
            val file = it.getString("file")
            if (!SAFE_NAME.matches(file)) throw IOException("Unexpected file name in the release")
            FirmwareImage(it.getString("target"), file, it.getInt("size"), it.getString("sha256"), it.getLong("build_number"),
                Base64.getDecoder().decode(it.getString("signature")), urls[file] ?: throw IOException("$file is missing from the release"))
        }
        return Release(json.getString("build"), urls[json.optJSONObject("apk")?.optString("file").orEmpty()], firmware)
    }

    private fun toJson(release: Release) = JSONObject().apply {
        put("build", release.build)
        val urls = JSONObject()
        release.apkUrl?.let { put("apk", JSONObject().put("file", "app.apk")); urls.put("app.apk", it) }
        put("firmware", JSONArray(release.firmware.map {
            urls.put(it.file, it.url)
            JSONObject().put("target", it.target).put("file", it.file).put("size", it.size).put("sha256", it.sha256)
                .put("build_number", it.buildNumber).put("signature", Base64.getEncoder().encodeToString(it.signature))
        }))
        put("urls", urls)
    }

    private fun sha256(bytes: ByteArray) = MessageDigest.getInstance("SHA-256").digest(bytes).joinToString("") { "%02x".format(it) }

    companion object {
        const val RELEASES_URL = "https://api.github.com/repos/tayhall/openski/releases?per_page=100"
        private val SAFE_NAME = Regex("[A-Za-z0-9][A-Za-z0-9._-]*")
        private const val MAX_BYTES = 8 * 1024 * 1024

        private fun httpGet(url: String): ByteArray {
            if (!url.startsWith("https://")) throw IOException("Refusing a download that is not HTTPS")
            val connection = URL(url).openConnection() as HttpURLConnection
            return try {
                connection.connectTimeout = 15_000
                connection.readTimeout = 30_000
                connection.setRequestProperty("User-Agent", "OpenSki-app")
                if (connection.responseCode != HttpURLConnection.HTTP_OK) throw IOException("The download server answered ${connection.responseCode}")
                connection.inputStream.use { input ->
                    val out = java.io.ByteArrayOutputStream()
                    val buffer = ByteArray(16 * 1024)
                    while (true) {
                        val read = input.read(buffer)
                        if (read < 0) break
                        out.write(buffer, 0, read)
                        if (out.size() > MAX_BYTES) throw IOException("The download is larger than expected")
                    }
                    out.toByteArray()
                }
            } finally { connection.disconnect() }
        }
    }
}
