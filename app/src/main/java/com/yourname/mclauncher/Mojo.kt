package com.yourname.mclauncher

import org.json.JSONArray
import org.json.JSONObject
import java.io.File
import java.net.HttpURLConnection
import java.net.URL
import java.security.MessageDigest

/** Small shared helpers: HTTP downloads with progress, SHA-1 verification, offline UUIDs. */

data class DownloadProgress(val file: String, val done: Long, val total: Long)

object Net {
    fun get(url: String, bearer: String? = null): String {
        val conn = (URL(url).openConnection() as HttpURLConnection).apply {
            connectTimeout = 15000
            readTimeout = 30000
            setRequestProperty("User-Agent", "MC-Phone-Launcher/0.1")
            if (bearer != null) setRequestProperty("Authorization", "Bearer $bearer")
        }
        if (conn.responseCode !in 200..299) error("HTTP ${conn.responseCode} for $url")
        return conn.inputStream.bufferedReader().readText()
    }

    fun post(url: String, json: String, bearer: String? = null): String {
        val conn = (URL(url).openConnection() as HttpURLConnection).apply {
            requestMethod = "POST"
            connectTimeout = 15000
            readTimeout = 30000
            doOutput = true
            setRequestProperty("Content-Type", "application/json")
            setRequestProperty("Accept", "application/json")
            setRequestProperty("User-Agent", "MC-Phone-Launcher/0.1")
            if (bearer != null) setRequestProperty("Authorization", "Bearer $bearer")
        }
        conn.outputStream.write(json.toByteArray())
        val stream = if (conn.responseCode in 200..299) conn.inputStream else conn.errorStream
        val body = stream?.bufferedReader()?.readText() ?: ""
        if (conn.responseCode !in 200..299) error("HTTP ${conn.responseCode}: $body")
        return body
    }

    fun postForm(url: String, form: String): String {
        val conn = (URL(url).openConnection() as HttpURLConnection).apply {
            requestMethod = "POST"
            connectTimeout = 15000
            readTimeout = 30000
            doOutput = true
            setRequestProperty("Content-Type", "application/x-www-form-urlencoded")
            setRequestProperty("User-Agent", "MC-Phone-Launcher/0.1")
        }
        conn.outputStream.write(form.toByteArray())
        val stream = if (conn.responseCode in 200..299) conn.inputStream else conn.errorStream
        val body = stream?.bufferedReader()?.readText() ?: ""
        if (conn.responseCode !in 200..299) error("HTTP ${conn.responseCode}: $body")
        return body
    }

    fun download(url: String, target: File, sha1: String? = null,
                 onProgress: (DownloadProgress) -> Unit = {}) {
        target.parentFile?.mkdirs()
        val conn = (URL(url).openConnection() as HttpURLConnection).apply {
            connectTimeout = 15000
            readTimeout = 60000
            setRequestProperty("User-Agent", "MC-Phone-Launcher/0.1")
        }
        if (conn.responseCode !in 200..299) error("HTTP ${conn.responseCode} for $url")
        val total = conn.contentLengthLong
        val tmp = File(target.parentFile, target.name + ".part")
        tmp.outputStream().use { out ->
            conn.inputStream.use { input ->
                val buf = ByteArray(64 * 1024)
                var done = 0L
                while (true) {
                    val n = input.read(buf)
                    if (n == -1) break
                    out.write(buf, 0, n)
                    done += n
                    onProgress(DownloadProgress(target.name, done, total))
                }
            }
        }
        if (sha1 != null) {
            val digest = MessageDigest.getInstance("SHA-1").digest(tmp.readBytes())
                .joinToString("") { "%02x".format(it) }
            if (digest != sha1) {
                tmp.delete()
                error("SHA-1 mismatch for ${target.name}")
            }
        }
        if (!tmp.renameTo(target)) { tmp.copyTo(target, overwrite = true); tmp.delete() }
    }
}

object Accounts {
    /** Classic offline-mode UUID format used by vanilla offline servers and AuthMe plugins. */
    fun offlineUuid(username: String): String {
        val md = MessageDigest.getInstance("MD5")
        val digest = md.digest(("OfflinePlayer:" + username).toByteArray(Charsets.UTF_8))
        digest[6] = ((digest[6].toInt() and 0x0f) or 0x20).toByte() // version 2
        digest[8] = ((digest[8].toInt() and 0x3f) or 0x80).toByte() // variant
        digest[0] = 0
        digest[1] = 0
        digest[2] = 0
        digest[3] = 0
        val hex = digest.joinToString("") { "%02x".format(it) }
        return "%s%s%s%s%s".format(
            hex.substring(0, 8), hex.substring(8, 12), hex.substring(12, 16),
            hex.substring(16, 20), hex.substring(20, 32)
        )
    }

    fun validUsername(name: String) = name.matches(Regex("[A-Za-z0-9_]{3,16}"))
}

// ---------- Minecraft metadata ----------

class MinecraftVersion(
    val id: String, val type: String, val releaseTime: String,
    val url: String
)

object VersionRepo {
    private const val MANIFEST =
        "https://piston-meta.mojang.com/mc/game/version_manifest_v2.json"

    fun list(): List<MinecraftVersion> {
        val json = JSONObject(Net.get(MANIFEST))
        val out = mutableListOf<MinecraftVersion>()
        val arr = json.getJSONArray(if (json.has("versions")) "versions" else "versions")
        for (i in 0 until arr.length()) {
            val v = arr.getJSONObject(i)
            out.add(MinecraftVersion(v.getString("id"), v.getString("type"),
                v.getString("releaseTime"), v.getString("url")))
        }
        return out
    }

    fun versionJson(url: String): JSONObject = JSONObject(Net.get(url))
}

/** Parses a version JSON into something we can launch with. */
class VersionSpec(
    val id: String,
    val mainClass: String,
    val assets: String,
    val libraries: List<Library>,
    val clientJar: Pair<String, String?>?, // url, sha1
    val jvmArgs: List<String>,
    val gameArgs: List<String>,
    val minecraftArgs: String, // legacy versions: raw "minecraftArguments" string
    val javaMajorVersion: Int
)

class Library(val name: String, val path: String, val downloads: Map<String, LibDownload>,
              val rules: List<Rule>)

class LibDownload(val url: String, val sha1: String?)

class Rule(val action: String, val osName: String?, val osArch: String?)

object VersionParser {
    /** True if this rule applies on Android/arm64 or x86_64 linux. */
    private fun ruleApplies(rules: List<Rule>): Boolean {
        if (rules.isEmpty()) return true
        var allowed = false
        for (r in rules) {
            val osOk = when {
                r.osName == null -> true
                r.osName == "linux" -> true // Android is linux
                else -> false
            }
            if (osOk && r.action == "allow") allowed = true
            if (osOk && r.action == "disallow") allowed = false
        }
        return allowed
    }

    fun parse(vj: JSONObject): VersionSpec {
        val id = vj.getString("id")
        val assets = vj.optString("assets", "3")
        val libraries = mutableListOf<Library>()
        val libsArr = vj.optJSONArray("libraries") ?: JSONArray()
        for (i in 0 until libsArr.length()) {
            val l = libsArr.getJSONObject(i)
            val downloads = l.optJSONObject("downloads") ?: continue
            val natives = downloads.optJSONObject("natives-" + System.getProperty("os.arch"))
                ?: downloads.optJSONObject("natives-linux")
            // On Android arm64, prefer the universal/classic jar; natives handled separately if present.
            val d = downloads.optJSONObject("classic") ?: natives?.optJSONObject("jar") ?: continue
            val rulesArr = l.optJSONArray("rules") ?: JSONArray()
            val rules = (0 until rulesArr.length()).map {
                val r = rulesArr.getJSONObject(it)
                val os = r.optJSONObject("os")
                Rule(r.getString("action"), os?.optString("name"), os?.optString("arch"))
            }
            libraries.add(Library(l.getString("name"), l.optString("path"),
                mapOf("jar" to LibDownload(d.getString("url"), d.optString("sha1").ifEmpty { null })),
                rules))
        }
        val client = vj.optJSONObject("downloads")?.optJSONObject("client")
        val jvm = mutableListOf<String>()
        val game = mutableListOf<String>()
        vj.optJSONObject("arguments")?.let { args ->
            args.optJSONArray("jvm")?.let { a -> (0 until a.length()).forEach { jvm.add(a.getString(it)) } }
            args.optJSONArray("game")?.let { a -> (0 until a.length()).forEach { game.add(a.getString(it)) } }
        }
        val javaMajor = vj.optJSONObject("javaVersion")?.optInt("majorVersion", 17) ?: 17
        return VersionSpec(id, vj.getString("mainClass"), assets, libraries,
            if (client != null) client.getString("url") to client.optString("sha1").ifEmpty { null } else null,
            jvm, game, vj.optString("minecraftArguments", ""), javaMajor)
    }
}
