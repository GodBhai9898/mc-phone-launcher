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

    /** Downloads every object listed in the index, 4 at a time. */
    fun ensureObjects(gameDir: File, indexFile: File,
                     onProgress: (done: Int, total: Int, current: String) -> Unit): Int {
        val json = JSONObject(indexFile.readText())
        val objects = json.getJSONObject("objects")
        val base = "https://resources.download.minecraft.net/"
        val objectsDir = File(gameDir, "assets/objects")

        // Clean stale partial downloads from interrupted runs.
        objectsDir.walkTopDown().filter { it.name.endsWith(".part") }.forEach { it.delete() }

        data class Job(val hash: String, val target: File)
        val jobs = mutableListOf<Job>()
        val keys = objects.keys()
        while (keys.hasNext()) {
            val key = keys.next()
            val hash = objects.getJSONObject(key).getString("hash")
            val prefix = hash.substring(0, 2)
            val target = File(objectsDir, "$prefix/$hash")
            if (!target.exists()) jobs.add(Job(hash, target))
        }

        val pool = java.util.concurrent.Executors.newFixedThreadPool(4)
        try {
            val done = java.util.concurrent.atomic.AtomicInteger(objects.length() - jobs.size)
            jobs.forEach { job ->
                pool.execute {
                    try {
                        job.target.parentFile?.mkdirs()
                        Net.download("$base${job.hash.substring(0, 2)}/${job.hash}", job.target, job.hash)
                    } catch (_: Exception) { /* surfaced on next launch when file is still missing */ }
                    val n = done.incrementAndGet()
                    if (n % 25 == 0 || n == objects.length()) {
                        onProgress(n, objects.length(), job.hash)
                    }
                }
            }
        } finally {
            pool.shutdown()
            pool.awaitTermination(30, java.util.concurrent.TimeUnit.MINUTES)
        }
        return objects.length()
    }
}
