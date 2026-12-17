package com.yourname.mclauncher

import org.json.JSONObject

/** Downloads the latest Paper server build (free, open-source, performance server). */
object Paper {

    /** @return URL of the newest stable-ish build's server jar. */
    fun latestJarUrl(versionId: String? = null): Pair<String, String> {
        val proj = JSONObject(Net.get("https://api.papermc.io/v2/projects/paper"))
        val versions = proj.getJSONArray("versions")
        val version = versionId?.takeIf { it in versions.toList().map { v -> v.toString() } }
            ?: versions.getString(versions.length() - 1)
        val builds = JSONObject(Net.get(
            "https://api.papermc.io/v2/projects/paper/versions/$version"))
            .getJSONArray("builds")
        val build = builds.getInt(builds.length() - 1)
        val details = JSONObject(Net.get(
            "https://api.papermc.io/v2/projects/paper/versions/$version/builds/$build"))
        val name = details.getJSONObject("downloads")
            .getJSONObject("application").getString("name")
        return version to name
    }

    fun downloadUrl(version: String, buildName: String): String =
        "https://api.papermc.io/v2/projects/paper/versions/$version/builds/$buildName/downloads/$buildName"
}
