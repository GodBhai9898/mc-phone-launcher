package com.yourname.mclauncher

import android.content.ClipboardManager
import android.content.Context
import android.content.Intent
import android.os.Bundle
import android.view.View
import android.widget.*
import androidx.appcompat.app.AppCompatActivity
import androidx.lifecycle.lifecycleScope
import com.google.android.material.appbar.MaterialToolbar
import com.google.android.material.progressindicator.LinearProgressIndicator
import com.google.android.material.tabs.TabLayout
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import org.json.JSONObject
import java.io.File

class MainActivity : AppCompatActivity() {

    // Play tab
    private lateinit var accountSpinner: Spinner
    private lateinit var offlineName: EditText
    private lateinit var addOfflineBtn: Button
    private lateinit var msLoginBtn: Button
    private lateinit var versionSpinner: Spinner
    private lateinit var versionInfo: TextView
    private lateinit var memorySlider: SeekBar
    private lateinit var memoryLabel: TextView
    private lateinit var installProgress: LinearProgressIndicator
    private lateinit var installBtn: Button
    private lateinit var playBtn: Button
    private lateinit var logView: TextView

    // Servers tab
    private lateinit var serverName: EditText
    private lateinit var serverPort: EditText
    private lateinit var serverMemory: EditText
    private lateinit var jarType: RadioGroup
    private lateinit var jarProgress: LinearProgressIndicator
    private lateinit var downloadJarBtn: Button
    private lateinit var serverStatus: TextView
    private lateinit var serverIp: TextView
    private lateinit var startServerBtn: Button
    private lateinit var stopServerBtn: Button

    // Settings tab
    private lateinit var javaStatus: TextView
    private lateinit var javaPath: EditText

    private lateinit var status: TextView

    private var versions: List<MinecraftVersion> = emptyList()
    private var selectedSpec: VersionSpec? = null
    private var selectedVersionJson: JSONObject? = null
    private val accounts = mutableListOf<Account>()
    private lateinit var store: AccountStore

    private val gameDir get() = getExternalFilesDir(null)!!

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setContentView(R.layout.activity_main)

        toolbarViews()
        playViews()
        serverViews()
        settingsViews()

        store = AccountStore(File(filesDir, "accounts.json"))
        accounts.addAll(store.load())

        setupTabs()
        refreshAccounts()
        refreshJavaStatus()
        loadVersions()
        refreshServerState()
    }

    private fun toolbarViews() {
        findViewById<MaterialToolbar>(R.id.toolbar)
    }

    private fun playViews() {
        accountSpinner = findViewById(R.id.accountSpinner)
        offlineName = findViewById(R.id.offlineName)
        addOfflineBtn = findViewById(R.id.addOfflineBtn)
        msLoginBtn = findViewById(R.id.msLoginBtn)
        versionSpinner = findViewById(R.id.versionSpinner)
        versionInfo = findViewById(R.id.versionInfo)
        memorySlider = findViewById(R.id.memorySlider)
        memoryLabel = findViewById(R.id.memoryLabel)
        installProgress = findViewById(R.id.installProgress)
        installBtn = findViewById(R.id.installBtn)
        playBtn = findViewById(R.id.playBtn)
        logView = findViewById(R.id.logView)

        memorySlider.max = 7 // 512 + step*256 -> up to 2304 MB
        updateMemoryLabel()
        memorySlider.setOnSeekBarChangeListener(object : SeekBar.OnSeekBarChangeListener {
            override fun onProgressChanged(s: SeekBar?, p: Int, u: Boolean) = updateMemoryLabel()
            override fun onStartTrackingTouch(s: SeekBar?) {}
            override fun onStopTrackingTouch(s: SeekBar?) {}
        })

        addOfflineBtn.setOnClickListener { addOfflineAccount() }
        msLoginBtn.setOnClickListener { microsoftLogin() }
        playBtn.setOnClickListener { launchGame() }
        installBtn.setOnClickListener { installVersion() }
    }

    private fun serverViews() {
        serverName = findViewById(R.id.serverName)
        serverPort = findViewById(R.id.serverPort)
        serverMemory = findViewById(R.id.serverMemory)
        jarType = findViewById(R.id.jarType)
        jarProgress = findViewById(R.id.jarProgress)
        downloadJarBtn = findViewById(R.id.downloadJarBtn)
        serverStatus = findViewById(R.id.serverStatus)
        serverIp = findViewById(R.id.serverIp)
        startServerBtn = findViewById(R.id.startServerBtn)
        stopServerBtn = findViewById(R.id.stopServerBtn)

        startServerBtn.setOnClickListener { startServer() }
        stopServerBtn.setOnClickListener { stopServer() }
        downloadJarBtn.setOnClickListener { downloadServerJar() }
    }

    private fun settingsViews() {
        javaStatus = findViewById(R.id.javaStatus)
        javaPath = findViewById(R.id.javaPath)
        javaPath.setText(prefs().getString("javaPath", ""))
        javaPath.addTextChangedListener(object : android.text.TextWatcher {
            override fun afterTextChanged(s: android.text.Editable?) {
                prefs().edit().putString("javaPath", s?.toString() ?: "").apply()
                refreshJavaStatus()
            }
            override fun beforeTextChanged(s: CharSequence?, a: Int, b: Int, c: Int) {}
            override fun onTextChanged(s: CharSequence?, a: Int, b: Int, c: Int) {}
        })
    }

    private fun prefs() = getSharedPreferences("mclauncher", Context.MODE_PRIVATE)

    private fun setupTabs() {
        val tabs = findViewById<TabLayout>(R.id.tabs)
        val pages = listOf(
            findViewById<View>(R.id.pagePlay),
            findViewById<View>(R.id.pageServers),
            findViewById<View>(R.id.pageSettings))
        tabs.addOnTabSelectedListener(object : TabLayout.OnTabSelectedListener {
            override fun onTabSelected(tab: TabLayout.Tab) {
                pages.forEachIndexed { i, v -> v.visibility = if (i == tab.position) View.VISIBLE else View.GONE }
                if (tab.position == 2) refreshJavaStatus()
            }
            override fun onTabUnselected(tab: TabLayout.Tab) {}
            override fun onTabReselected(tab: TabLayout.Tab) {}
        })
    }

    // ---------- Accounts ----------

    private fun refreshAccounts() {
        val names = accounts.map {
            if (it.type == "microsoft") "⭐ ${it.username} (Microsoft)" else "👤 ${it.username} (offline)"
        }
        accountSpinner.adapter = ArrayAdapter(
            this, android.R.layout.simple_spinner_dropdown_item,
            if (names.isEmpty()) listOf("No accounts yet — add one below") else names)
    }

    private fun addOfflineAccount() {
        val name = offlineName.text.toString().trim()
        if (!Accounts.validUsername(name))
            return setStatus("Username must be 3-16 chars: letters, digits, underscore.")
        if (accounts.any { it.type == "offline" && it.username.equals(name, true) })
            return setStatus("That offline account already exists.")
        accounts.add(Account("offline", name, Accounts.offlineUuid(name), "0"))
        store.save(accounts)
        offlineName.setText("")
        refreshAccounts()
        accountSpinner.setSelection(accounts.size - 1)
        setStatus("Added offline account: $name")
    }

    private fun microsoftLogin() {
        if (MicrosoftAuth.CLIENT_ID.startsWith("REPLACE_")) {
            return setStatus("Microsoft login needs an Azure app client ID. " +
                    "See README → 'Microsoft login setup'. Offline accounts work now.")
        }
        setStatus("Requesting Microsoft device code…")
        msLoginBtn.isEnabled = false
        lifecycleScope.launch {
            try {
                val dc = withContext(Dispatchers.IO) { MicrosoftAuth.requestDeviceCode() }
                withContext(Dispatchers.Main) {
                    setStatus("Open ${dc.verificationUrl} and enter code: ${dc.userCode}")
                    Toast.makeText(this@MainActivity,
                        "Go to ${dc.verificationUrl}\nCode: ${dc.userCode}", Toast.LENGTH_LONG).show()
                }
                val rpt = withContext(Dispatchers.IO) {
                    MicrosoftAuth.pollToken(dc.deviceCode, dc.intervalSeconds)
                }
                val acc = withContext(Dispatchers.IO) { MicrosoftAuth.completeLogin(rpt) }
                withContext(Dispatchers.Main) {
                    accounts.add(acc)
                    store.save(accounts)
                    refreshAccounts()
                    setStatus("Signed in as ${acc.username} ⭐")
                }
            } catch (e: Exception) {
                setStatus("Microsoft login: ${e.message}")
            } finally {
                msLoginBtn.isEnabled = true
            }
        }
    }

    private fun currentAccount(): Account? =
        accounts.getOrNull(accountSpinner.selectedItemPosition)

    // ---------- Version list ----------

    private fun loadVersions() {
        setStatus("Loading version list…")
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
                                versionInfo.text = "Loading ${list[pos].id}…"
                                val parsed = withContext(Dispatchers.IO) {
                                    val vj = VersionRepo.versionJson(list[pos].url)
                                    selectedVersionJson = vj
                                    VersionParser.parse(vj) to vj
                                }
                                selectedSpec = parsed.first
                                versionInfo.text = "${parsed.first.id} · Java ${parsed.first.javaMajorVersion} · " +
                                    "${parsed.first.libraries.size} libraries"
                                setStatus("Selected: ${parsed.first.id}")
                            } catch (e: Exception) { versionInfo.text = "Error: ${e.message}" }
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
        installBtn.isEnabled = false
        installProgress.visibility = View.VISIBLE
        setStatus("Installing ${spec.id}…")
        lifecycleScope.launch {
            try {
                withContext(Dispatchers.IO) {
                    spec.clientJar?.let { (url, sha1) ->
                        val target = File(gameDir, "versions/${spec.id}/${spec.id}.jar")
                        if (!target.exists()) Net.download(url, target, sha1)
                    }
                    for (lib in spec.libraries) {
                        val d = lib.downloads["jar"] ?: continue
                        if (!Launcher.VersionRuleHelper.applies(lib.rules)) continue
                        val f = File(gameDir, "libraries/" + lib.path.replace('/', File.separatorChar))
                        if (!f.exists()) Net.download(d.url, f, d.sha1)
                    }
                    val idx = AssetRepo.ensureIndex(gameDir, spec.assets, vj)
                    AssetRepo.ensureObjects(gameDir, idx) { done, total, _ ->
                        runOnUiThread {
                            installProgress.max = total
                            installProgress.progress = done
                            setStatus("Assets $done/$total")
                        }
                    }
                }
                setStatus("Installed ${spec.id} ✔")
            } catch (e: Exception) {
                setStatus("Install failed: ${e.message}")
            } finally {
                installBtn.isEnabled = true
                installProgress.visibility = View.GONE
            }
        }
    }

    // ---------- Launch ----------

    private fun launchGame() {
        val spec = selectedSpec ?: return setStatus("Pick a version first.")
        val acc = currentAccount() ?: return setStatus("Add an account first.")
        setStatus("Launching ${acc.username} on ${spec.id}…")
        lifecycleScope.launch {
            try {
                val result = withContext(Dispatchers.IO) {
                    Launcher.launch(
                        Launcher.LaunchRequest(
                            javaOverride = prefs().getString("javaPath", "") ?: "",
                            gameDir = gameDir,
                            username = acc.username,
                            uuid = acc.prettyUuid,
                            token = acc.token,
                            userType = if (acc.type == "microsoft") "msa" else "legacy",
                            version = spec,
                            memoryMb = memMb(),
                            resolution = null
                        ), gameDir)
                }
                setStatus("Game started. Streaming log…")
                lifecycleScope.launch(Dispatchers.IO) {
                    result.logFile.inputStream().bufferedReader().use { r ->
                        while (true) {
                            val line = r.readLine() ?: break
                            runOnUiThread {
                                logView.append(line + "\n")
                                if (logView.lineCount > 400) {
                                    val t = logView.text.toString()
                                    logView.text = t.substring(t.length / 2)
                                }
                            }
                        }
                        runOnUiThread { setStatus("Game exited.") }
                    }
                }
            } catch (e: Exception) {
                setStatus("Launch failed: ${e.message}")
            }
        }
    }

    private fun memMb() = 512 + memorySlider.progress * 256

    private fun updateMemoryLabel() {
        memoryLabel.text = "${memMb()} MB"
    }

    // ---------- LAN server ----------

    private fun startServer() {
        val name = serverName.text.toString().trim().ifEmpty { "server" }
        if (!name.matches(Regex("[A-Za-z0-9_\\-]{1,16}")))
            return setStatus("Server name: letters, digits, _ or - only.")
        val dir = File(gameDir, "servers/$name")
        dir.mkdirs()
        if (dir.listFiles()?.none { it.name.endsWith(".jar") } == true)
            return setStatus("No server jar in servers/$name. Download one first.")
        if (!File(dir, "eula.txt").exists() ||
            !File(dir, "eula.txt").readText().contains("eula=true"))
            return setStatus("Set eula=true in servers/$name/eula.txt first (Mojang EULA).")
        startForegroundService(Intent(this, ServerService::class.java).apply {
            action = ServerService.ACTION_START
            putExtra(ServerService.EXTRA_NAME, name)
            putExtra(ServerService.EXTRA_PORT, serverPort.text.toString().toIntOrNull() ?: 25565)
            putExtra(ServerService.EXTRA_MEMORY, serverMemory.text.toString().toIntOrNull() ?: 1024)
        })
        setStatus("Server starting… watch the notification for the join IP.")
        refreshServerState()
    }

    private fun stopServer() {
        startForegroundService(Intent(this, ServerService::class.java)
            .apply { action = ServerService.ACTION_STOP })
        refreshServerState()
        setStatus("Server stopped.")
    }

    private fun downloadServerJar() {
        val name = serverName.text.toString().trim().ifEmpty { "server" }
        if (!name.matches(Regex("[A-Za-z0-9_\\-]{1,16}")))
            return setStatus("Server name: letters, digits, _ or - only.")
        val wantPaper = jarType.checkedRadioButtonId == R.id.jarPaper
        downloadJarBtn.isEnabled = false
        jarProgress.visibility = View.VISIBLE
        setStatus("Downloading server jar…")
        lifecycleScope.launch {
            try {
                val target = File(gameDir, "servers/$name/server.jar")
                if (!target.exists()) {
                    withContext(Dispatchers.IO) {
                        if (wantPaper) {
                            val (ver, build) = Paper.latestJarUrl()
                            setStatus("Paper $ver build $build…")
                            Net.download(Paper.downloadUrl(ver, build), target)
                        } else {
                            val vj = selectedVersionJson
                                ?: error("Pick a vanilla version in the Play tab first.")
                            val dl = vj.getJSONObject("downloads").getJSONObject("server")
                            Net.download(dl.getString("url"), target,
                                dl.optString("sha1").ifEmpty { null })
                        }
                    }
                }
                val eula = File(gameDir, "servers/$name/eula.txt")
                if (!eula.exists()) eula.writeText("eula=false\n")
                setStatus("Server jar ready in servers/$name/. Set eula=true there, then Start.")
            } catch (e: Exception) {
                setStatus("Server download failed: ${e.message}")
            } finally {
                downloadJarBtn.isEnabled = true
                jarProgress.visibility = View.GONE
            }
        }
    }

    private fun refreshServerState() {
        if (ServerService.running) {
            val ip = ServerService.localIp
            serverStatus.text = "RUNNING — friends on the same Wi-Fi can join:"
            serverIp.text = ip
            serverIp.visibility = View.VISIBLE
            serverIp.setOnClickListener {
                val cm = getSystemService(Context.CLIPBOARD_SERVICE) as ClipboardManager
                cm.setPrimaryClip(android.content.ClipData.newPlainText("ip", ip))
                setStatus("IP copied: $ip")
            }
        } else {
            serverStatus.text = getString(R.string.server_stopped)
            serverIp.visibility = View.GONE
        }
    }

    // ---------- Settings ----------

    private fun refreshJavaStatus() {
        val found = Launcher.findJava(javaPath.text.toString().ifBlank { null })
        javaStatus.text = if (found != null) "Found: ${found.absolutePath} ✔"
        else "Not found. Install Termux and run: pkg install openjdk-17\n" +
                "(or set a path above / embed a JRE — see README roadmap)."
    }

    private fun setStatus(s: String) { status.text = s }
}
