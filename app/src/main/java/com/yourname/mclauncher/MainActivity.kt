package com.yourname.mclauncher

import android.content.Intent
import android.os.Bundle
import android.view.View
import android.widget.*
import androidx.appcompat.app.AppCompatActivity
import androidx.lifecycle.lifecycleScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import org.json.JSONObject
import java.io.File

class MainActivity : AppCompatActivity() {

    private lateinit var status: TextView
    private lateinit var usernameEdit: EditText
    private lateinit var versionSpinner: Spinner
    private lateinit var memorySlider: SeekBar
    private lateinit var memoryLabel: TextView
    private lateinit var playBtn: Button
    private lateinit var installBtn: Button
    private lateinit var logView: TextView
    private lateinit var serverNameEdit: EditText
    private lateinit var serverPortEdit: EditText
    private lateinit var serverMemEdit: EditText
    private lateinit var startServerBtn: Button
    private lateinit var stopServerBtn: Button
    private lateinit var serverStatus: TextView
    private lateinit var downloadJarBtn: Button

    private var versions: List<MinecraftVersion> = emptyList()
    private var selectedSpec: VersionSpec? = null
    private var selectedVersionJson: JSONObject? = null

    private val gameDir get() = getExternalFilesDir(null)!!

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setContentView(R.layout.activity_main)

        status = findViewById(R.id.status)
        usernameEdit = findViewById(R.id.username)
        versionSpinner = findViewById(R.id.versionSpinner)
        memorySlider = findViewById(R.id.memorySlider)
        memoryLabel = findViewById(R.id.memoryLabel)
        playBtn = findViewById(R.id.playBtn)
        installBtn = findViewById(R.id.installBtn)
        logView = findViewById(R.id.logView)
        serverNameEdit = findViewById(R.id.serverName)
        serverPortEdit = findViewById(R.id.serverPort)
        serverMemEdit = findViewById(R.id.serverMemory)
        startServerBtn = findViewById(R.id.startServerBtn)
        stopServerBtn = findViewById(R.id.stopServerBtn)
        serverStatus = findViewById(R.id.serverStatus)
        downloadJarBtn = findViewById(R.id.downloadJarBtn)

        memorySlider.max = 7 // 512 + step*256
        updateMemoryLabel()
        memorySlider.setOnSeekBarChangeListener(object : SeekBar.OnSeekBarChangeListener {
            override fun onProgressChanged(s: SeekBar?, p: Int, u: Boolean) = updateMemoryLabel()
            override fun onStartTrackingTouch(s: SeekBar?) {}
            override fun onStopTrackingTouch(s: SeekBar?) {}
        })

        startServerBtn.setOnClickListener { startServer() }
        stopServerBtn.setOnClickListener { stopServer() }
        downloadJarBtn.setOnClickListener { downloadServerJar() }
        playBtn.setOnClickListener { launchGame() }
        installBtn.setOnClickListener { installVersion() }

        loadVersions()
        refreshServerState()
    }

    private fun updateMemoryLabel() {
        val mb = 512 + memorySlider.progress * 256
        memoryLabel.text = "Memory: ${mb} MB"
    }

    private fun memMb() = 512 + memorySlider.progress * 256

    // ---------- Version list ----------

    private fun loadVersions() {
        setStatus("Loading version list...")
        lifecycleScope.launch {
            try {
                val list = withContext(Dispatchers.IO) { VersionRepo.list() }
                versions = list
                val names = list.map { "${it.id} (${it.type})" }
                versionSpinner.adapter = ArrayAdapter(
                    this@MainActivity, android.R.layout.simple_spinner_dropdown_item, names)
                versionSpinner.onItemSelectedListener = object : AdapterView.OnItemSelectedListener {
                    override fun onItemSelected(p: AdapterView<*>?, v: View?, pos: Int, id: Long) {
                        lifecycleScope.launch {
                            try {
                                setStatus("Fetching metadata for ${list[pos].id}...")
                                val spec = withContext(Dispatchers.IO) {
                                    val vj = VersionRepo.versionJson(list[pos].url)
                                    selectedVersionJson = vj
                                    VersionParser.parse(vj)
                                }
                                selectedSpec = spec
                                setStatus("Selected: ${spec.id} (Java ${spec.javaMajorVersion})")
                            } catch (e: Exception) { setStatus("Error: ${e.message}") }
                        }
                    }
                    override fun onNothingSelected(p: AdapterView<*>?) {}
                }
                setStatus("Loaded ${list.size} versions.")
            } catch (e: Exception) {
                setStatus("Failed to load versions: ${e.message}")
            }
        }
    }

    // ---------- Install ----------

    private fun installVersion() {
        val spec = selectedSpec ?: return setStatus("Pick a version first.")
        val vj = selectedVersionJson ?: return setStatus("Version metadata not loaded.")
        setStatus("Installing ${spec.id}...")
        installBtn.isEnabled = false
        lifecycleScope.launch {
            try {
                withContext(Dispatchers.IO) {
                    // Client jar
                    spec.clientJar?.let { (url, sha1) ->
                        val target = File(gameDir, "versions/${spec.id}/${spec.id}.jar")
                        if (!target.exists()) Net.download(url, target, sha1)
                    }
                    // Libraries
                    for (lib in spec.libraries) {
                        val d = lib.downloads["jar"] ?: continue
                        if (!Launcher.VersionRuleHelper.applies(lib.rules)) continue
                        val f = File(gameDir, "libraries/" + lib.path.replace('/', File.separatorChar))
                        if (!f.exists()) Net.download(d.url, f, d.sha1)
                    }
                    // Asset index + objects
                    val idx = AssetRepo.ensureIndex(gameDir, spec.assets, vj)
                    AssetRepo.ensureObjects(gameDir, idx) { done, total, cur ->
                        runOnUiThread { setStatus("Assets $done/$total ($cur)") }
                    }
                }
                setStatus("Installed ${spec.id} ✔")
            } catch (e: Exception) {
                setStatus("Install failed: ${e.message}")
            } finally {
                installBtn.isEnabled = true
            }
        }
    }

    // ---------- Launch ----------

    private fun launchGame() {
        val spec = selectedSpec ?: return setStatus("Pick a version first.")
        val name = usernameEdit.text.toString().trim()
        if (!Accounts.validUsername(name))
            return setStatus("Username must be 3-16 chars: letters, digits, underscore.")
        setStatus("Launching $name on ${spec.id}...")
        lifecycleScope.launch {
            try {
                val result = withContext(Dispatchers.IO) {
                    Launcher.launch(
                        Launcher.LaunchRequest(
                            javaHome = System.getenv("PREFIX"), // Termux $PREFIX, else PATH
                            gameDir = gameDir,
                            username = name,
                            uuid = Accounts.offlineUuid(name),
                            token = "0",
                            version = spec,
                            memoryMb = memMb(),
                            resolution = null
                        ), gameDir)
                }
                setStatus("Game process started (pid alive: ${result.process.isAlive}). Log: ${result.logFile.name}")
                // Stream log tail to the UI
                lifecycleScope.launch(Dispatchers.IO) {
                    result.logFile.inputBufferedReader().use { r ->
                        while (true) {
                            val line = r.readLine() ?: break
                            runOnUiThread {
                                logView.append(line + "\n")
                                // keep log from growing forever
                                if (logView.lineCount > 400) {
                                    val t = logView.text
                                    logView.text = t.substring(t.length / 2)
                                }
                            }
                        }
                    }
                }
            } catch (e: Exception) {
                setStatus("Launch failed: ${e.message}")
            }
        }
    }

    // ---------- LAN server ----------

    private fun startServer() {
        val name = serverNameEdit.text.toString().trim().ifEmpty { "server" }
        if (!Accounts.validUsername(name.replace(" ", "")) && !name.matches(Regex("[A-Za-z0-9_\\-]{1,16}")))
            return setStatus("Server name: letters, digits, _ or - only.")
        val dir = File(gameDir, "servers/$name")
        dir.mkdirs()
        if (dir.listFiles()?.none { it.name.endsWith(".jar") } == true)
            return setStatus("No server jar found. Download one first (button below).")
        val intent = Intent(this, ServerService::class.java).apply {
            action = ServerService.ACTION_START
            putExtra(ServerService.EXTRA_NAME, name)
            putExtra(ServerService.EXTRA_PORT, serverPortEdit.text.toString().toIntOrNull() ?: 25565)
            putExtra(ServerService.EXTRA_MEMORY, serverMemEdit.text.toString().toIntOrNull() ?: 1024)
        }
        startForegroundService(intent)
        refreshServerState()
    }

    private fun stopServer() {
        startForegroundService(Intent(this, ServerService::class.java)
            .apply { action = ServerService.ACTION_STOP })
        refreshServerState()
    }

    private fun downloadServerJar() {
        val spec = selectedSpec ?: return setStatus("Pick a version first (for its server jar).")
        val vj = selectedVersionJson ?: return setStatus("Version metadata not loaded.")
        val name = serverNameEdit.text.toString().trim().ifEmpty { "server" }
        val serverUrl = vj.optJSONObject("downloads")?.optJSONObject("server")?.getString("url")
            ?: return setStatus("This version has no server download.")
        val sha1 = vj.getJSONObject("downloads").getJSONObject("server")
            .optString("sha1").ifEmpty { null }
        downloadJarBtn.isEnabled = false
        setStatus("Downloading server jar...")
        lifecycleScope.launch {
            try {
                withContext(Dispatchers.IO) {
                    val target = File(gameDir, "servers/$name/server.jar")
                    if (!target.exists()) Net.download(serverUrl, target, sha1)
                }
                setStatus("Server jar installed into servers/$name/ ✔  You must accept the Mojang EULA in eula.txt (set eula=true) before it starts.")
            } catch (e: Exception) {
                setStatus("Server download failed: ${e.message}")
            } finally {
                downloadJarBtn.isEnabled = true
            }
        }
    }

    private fun refreshServerState() {
        serverStatus.text = if (ServerService.running)
            "RUNNING — join at ${ServerService.localIp} (same Wi-Fi)"
        else "Server stopped."
    }

    private fun setStatus(s: String) { status.text = s }
}
