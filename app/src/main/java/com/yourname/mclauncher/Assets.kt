package com.yourname.mclauncher

import org.json.JSONObject
import java.io.File

/** Downloads the asset index and object files for a version. */
object AssetRepo {

    fun ensureIndex(gameDir: File, assetIndexName: String, versionJson: JSONObject): File {
        val indexFile = File(gameDir, "assets/indexes/$assetIndexName.json")
        if (indexFile.exists()) return indexFile
        val url = versionJson.getJSONObject("assetIndex").getString("url")
        Net.download(url, indexFile)
        return indexFile
    }

    /** Downloads every object listed in the index. Call from a background thread. */
    fun ensureObjects(gameDir: File, indexFile: File,
                     onProgress: (done: Int, total: Int, current: String) -> Unit): Int {
        val json = JSONObject(indexFile.readText())
        val objects = json.getJSONObject("objects")
        val base = "https://resources.download.minecraft.net/"
        val objectsDir = File(gameDir, "assets/objects")
        var done = 0
        val total = objects.length()
        val keys = objects.keys()
        while (keys.hasNext()) {
            val key = keys.next()
            val obj = objects.getJSONObject(key)
            val hash = obj.getString("hash")
            val prefix = hash.substring(0, 2)
            val target = File(objectsDir, "$prefix/$hash")
            if (!target.exists()) {
                onProgress(done, total, key)
                Net.download("$base$prefix/$hash", target, hash)
            }
            done++
        }
        return total
    }
}
