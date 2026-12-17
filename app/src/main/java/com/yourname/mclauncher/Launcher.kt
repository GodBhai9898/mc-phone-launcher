package com.yourname.mclauncher

import java.io.File

/** Builds the Java classpath + argument list and spawns the game.
 *
 *  NOTE: this requires a working Java runtime on the device. Without one installed
 *  (e.g. via Termux `pkg install openjdk-17`, or an embedded JRE like MojoLauncher
 *  ships), the launch step will fail. That is the single biggest piece of the
 *  full Android-launcher problem; see README "Roadmap".
 */
object Launcher {

    /** Finds a usable java binary: explicit override, Termux PREFIX, or PATH. */
    fun findJava(override: String?): File? {
        val candidates = mutableListOf<File>()
        override?.takeIf { it.isNotBlank() }?.let { candidates.add(File(it)) }
        System.getenv("PREFIX")?.takeIf { it.isNotBlank() }
            ?.let { candidates.add(File(it, "bin/java")) }
        candidates.add(File("/data/data/com.termux/files/usr/bin/java"))
        for (c in candidates) if (c.exists() && c.canExecute()) return c
        return if (File("/system/bin/java").exists()) File("/system/bin/java") else null
    }

    data class LaunchRequest(
        val javaOverride: String,  // full path to java binary (Settings override), may be blank
        val gameDir: File,
        val username: String,
        val uuid: String,
        val token: String,       // "0" for offline
        val userType: String,    // "legacy" for offline, "msa" for Microsoft
        val version: VersionSpec,
        val memoryMb: Int,
        val resolution: Pair<Int, Int>? // null = fullscreen
    )

    class LaunchResult(val process: Process, val logFile: File)

    fun buildClasspath(gameDir: File, libs: List<Library>): String {
        val cp = StringBuilder()
        for (lib in libs) {
            val d = lib.downloads["jar"] ?: continue
            if (!VersionRuleHelper.applies(lib.rules)) continue
            val f = mavenPath(gameDir, d.let { lib })
            if (cp.isNotEmpty()) cp.append(File.pathSeparator)
            cp.append(f.absolutePath)
        }
        cp.append(File.pathSeparator).append(File(gameDir, "versions").absolutePath)
        return cp.toString()
    }

    private fun mavenPath(gameDir: File, lib: Library): File =
        File(gameDir, "libraries/" + lib.path.replace('/', File.separatorChar))

    object VersionRuleHelper {
        fun applies(rules: List<Rule>): Boolean {
            // Reuse the parser's logic: on Android, treat as linux, no arch filtering beyond that.
            if (rules.isEmpty()) return true
            var allowed = false
            for (r in rules) {
                val osOk = r.osName == null || r.osName == "linux"
                if (osOk && r.action == "allow") allowed = true
                if (osOk && r.action == "disallow") allowed = false
            }
            return allowed
        }
    }

    fun resolveVariables(arg: String, spec: VersionSpec, req: LaunchRequest, gameDir: File): String {
        var s = arg
        s = s.replace("\${auth_player_name}", req.username)
        s = s.replace("\${version_name}", spec.id)
        s = s.replace("\${game_directory}", gameDir.absolutePath)
        s = s.replace("\${assets_root}", File(gameDir, "assets").absolutePath)
        s = s.replace("\${assets_index_name}", spec.assets)
        s = s.replace("\${auth_uuid}", req.uuid)
        s = s.replace("\${auth_access_token}", req.token)
        s = s.replace("\${auth_session}", req.token)
        s = s.replace("\${user_properties}", "{}")
        s = s.replace("\${user_type}", req.userType)
        s = s.replace("\${version_type}", "release")
        return s
    }

    fun launch(req: LaunchRequest, gameDir: File): LaunchResult {
        val javaBin = req.javaOverride.takeIf { it.isNotBlank() }
            ?.let { File(it) }?.takeIf { it.exists() && it.canExecute() }
            ?: Launcher.findJava(null)
            ?: error("No Java runtime found. Install Termux + `pkg install openjdk-17`, " +
                    "or set a Java path in Settings. See README roadmap for embedding a JRE.")

        // Asset index must exist; AssetRepo.ensureIndex downloads it before launch.
        val indexFile = File(gameDir, "assets/indexes/${req.version.assets}.json")
        if (!indexFile.exists()) {
            error("Asset index missing: ${indexFile.name} (run asset install first)")
        }

        val cp = buildClasspath(gameDir, req.version.libraries)

        val cmd = mutableListOf(javaBin.absolutePath)
        cmd.add("-Xmx" + req.memoryMb + "m")
        cmd.add("-Xms" + Math.min(req.memoryMb, 512).toString() + "m")
        for (a in req.version.jvmArgs) {
            val r = resolveVariables(a, req.version, req, gameDir)
            if (r.startsWith("-Djava.library.path") || r.contains("natives")) continue
            if (r.startsWith("-cp") || r.startsWith("-classpath")) continue
            cmd.add(r)
        }
        cmd.add("-cp"); cmd.add(cp)
        // Recent versions also want the natives dir on java.library.path; harmless if unused.
        val nativesDir = File(gameDir, "natives")
        if (nativesDir.exists()) cmd.add("-Djava.library.path=" + nativesDir.absolutePath)
        cmd.add(req.version.mainClass)
        if (req.version.gameArgs.isNotEmpty()) {
            // Modern versions: parsed arguments. Identity comes from --uuid/--token args.
            for (a in req.version.gameArgs) {
                val r = resolveVariables(a, req.version, req, gameDir)
                // Skip flag/value pairs we cannot satisfy on a phone build yet.
                if (r == "--quickPlaySingleplayer" || r == "--quickPlayMultiplayer" ||
                    r == "--quickPlayRealms") continue
                if (r.startsWith("--width") || r.startsWith("--height")) continue
                cmd.add(r)
            }
        } else {
            // Legacy versions: single minecraftArguments string + trailing identity args.
            for (a in req.version.minecraftArgs.split(Regex("\\s+")).filter { it.isNotBlank() }) {
                cmd.add(resolveVariables(a, req.version, req, gameDir))
            }
            cmd.add(req.username)
            cmd.add(req.uuid)
            cmd.add(req.token)
        }

        val log = File(gameDir, "latest-launch.log")
        val pb = ProcessBuilder(cmd)
            .directory(gameDir)
            .redirectErrorStream(true)
            .redirectOutput(log)
        val proc = pb.start()
        return LaunchResult(proc, log)
    }
}
