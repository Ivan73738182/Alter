package com.ivangames.alter

import android.app.AlertDialog
import android.content.Intent
import android.graphics.Color
import android.net.Uri
import android.os.Bundle
import android.os.Build
import android.util.Base64
import android.view.Gravity
import android.view.View
import android.view.inputmethod.InputMethodManager
import android.content.Context
import android.widget.*
import androidx.appcompat.app.AppCompatActivity
import org.json.JSONArray
import org.json.JSONObject
import java.io.File
import java.net.HttpURLConnection
import java.net.URL
import java.nio.charset.StandardCharsets
import java.security.KeyStore
import java.util.Date
import java.text.SimpleDateFormat
import java.util.Locale
import java.util.concurrent.Executors
import javax.crypto.Cipher
import javax.crypto.KeyGenerator
import javax.crypto.SecretKey
import javax.crypto.spec.GCMParameterSpec
import android.security.keystore.KeyGenParameterSpec
import android.security.keystore.KeyProperties

class MainActivity : AppCompatActivity() {
    private val purple = Color.rgb(155, 107, 255)
    private val teal = Color.rgb(33, 214, 178)
    private val bg = Color.rgb(17, 16, 23)
    private val panel = Color.rgb(35, 33, 45)
    private val white = Color.rgb(245, 243, 250)
    private val muted = Color.rgb(160, 155, 173)
    private val executor = Executors.newSingleThreadExecutor()
    private lateinit var pageHost: LinearLayout
    private lateinit var statusLine: TextView
    private val workspace by lazy { File(filesDir, "workspace").apply { mkdirs() } }
    private val appPrefs by lazy { getSharedPreferences("alter_app_state", MODE_PRIVATE) }
    private var currentFile = "hello.txt"
    private var editorContent = ""
    private var selectedRepo: JSONObject? = null
    private var repos = JSONArray()
    private var githubUser = ""
    private var terminalOutput = "ALTER Terminal ready.\nType help to see built-in commands.\n"
    private val tokenStore by lazy { SecureTokenStore(this) }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        currentFile = appPrefs.getString("current_file", "hello.txt") ?: "hello.txt"
        if (!File(workspace, currentFile).exists()) File(workspace, currentFile).writeText("Welcome to ALTER CORE v1.2\\n")
        buildShell()
        showPage("Dashboard")
        startAlterBackgroundService()
        requestNotificationPermission()
        if (tokenStore.getToken().isNotBlank()) verifySavedToken()
    }

    private fun buildShell() {
        val root = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setBackgroundColor(bg)
            setPadding(dp(16), dp(12), dp(16), dp(12))
        }
        val header = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
        }
        header.addView(label("ALTER", 27, purple, true), LinearLayout.LayoutParams(0, -2, 1f))
        header.addView(label("CORE  •  v1.2", 12, muted, true))
        root.addView(header)
        root.addView(label("YOUR ENVIRONMENT. YOUR RULES.", 12, muted, false).apply {
            setPadding(0, dp(2), 0, dp(12))
        })
        val navScroll = HorizontalScrollView(this).apply { isHorizontalScrollBarEnabled = false }
        val nav = LinearLayout(this).apply { orientation = LinearLayout.HORIZONTAL }
        listOf("Dashboard", "GitHub", "Terminal", "Editor", "Files", "Memory", "Build", "Settings").forEach { name ->
            val b = Button(this).apply {
                text = name
                isAllCaps = false
                textSize = 12f
                setTextColor(white)
                backgroundTintList = android.content.res.ColorStateList.valueOf(panel)
                setOnClickListener { showPage(name) }
            }
            nav.addView(b, LinearLayout.LayoutParams(-2, dp(44)).apply { rightMargin = dp(6) })
        }
        navScroll.addView(nav)
        root.addView(navScroll)
        statusLine = label("●  ALTER CORE ONLINE", 12, teal, true).apply {
            setPadding(0, dp(8), 0, dp(8))
        }
        root.addView(statusLine)
        val scroll = ScrollView(this)
        pageHost = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(0, dp(4), 0, dp(20))
        }
        scroll.addView(pageHost)
        root.addView(scroll, LinearLayout.LayoutParams(-1, 0, 1f))
        setContentView(root)
    }

    private fun showPage(page: String) {
        pageHost.removeAllViews()
        when (page) {
            "Dashboard" -> dashboard()
            "GitHub" -> githubPage()
            "Terminal" -> terminalPage()
            "Editor" -> editorPage()
            "Files" -> filesPage()
            "Memory" -> memoryPage()
            "Build" -> buildPage()
            "Settings" -> settingsPage()
        }
    }

    private fun dashboard() {
        pageHost.addView(title("Dashboard", "YOUR ENVIRONMENT. YOUR RULES."))
        card("SYSTEM STATUS", "ALTER CORE ONLINE", teal)
        card("WORKSPACE", "Local workspace is ready. Files are stored in the app's private storage.", white)
        card("GITHUB", if (githubUser.isBlank()) "Not connected. Open GitHub to connect your account." else "Connected as @$githubUser", purple)
        card("BACKGROUND SESSION", "ALTER background service is active. Use the ongoing notification to manage the session and wake lock.", teal)
        card("NEXT STEP", "Connect GitHub, create a file in Editor, then send it to a repository.", white)
    }

    private fun githubPage() {
        pageHost.addView(title("GitHub Center", "ACCOUNT • REPOSITORIES • COMMITS"))
        val tokenInput = edit("GitHub fine-grained token (hidden)", true)
        val connectRow = row()
        connectRow.addView(actionButton("Connect / Verify") {
            val token = tokenInput.text.toString().trim()
            if (token.isBlank()) { toast("Paste your token first"); return@actionButton }
            status("Verifying GitHub token…")
            executor.execute {
                try {
                    val user = api("/user", "GET", token = token)
                    tokenStore.saveToken(token)
                    githubUser = user.optString("login")
                    runOnUiThread {
                        status("Connected as @$githubUser")
                        toast("GitHub connected")
                        showPage("GitHub")
                    }
                } catch (e: Exception) {
                    runOnUiThread { status("GitHub connection failed"); toast("Connection failed: ${e.message}") }
                }
            }
        })
        connectRow.addView(actionButton("Forget token") {
            tokenStore.clear()
            githubUser = ""
            status("GitHub disconnected")
            showPage("GitHub")
        })
        pageHost.addView(tokenInput)
        pageHost.addView(connectRow)
        pageHost.addView(label("Create a fine-grained token on GitHub with repository Metadata read and Contents read/write permissions. Never share it in chat.", 12, muted, false))
        pageHost.addView(actionButton("Load my repositories") { loadRepos() })
        if (githubUser.isNotBlank()) pageHost.addView(label("Connected: @$githubUser", 14, teal, true))
        if (repos.length() > 0) {
            pageHost.addView(label("YOUR REPOSITORIES", 14, purple, true))
            for (i in 0 until repos.length()) {
                val repo = repos.optJSONObject(i) ?: continue
                val full = repo.optString("full_name")
                val privateText = if (repo.optBoolean("private")) "PRIVATE" else "PUBLIC"
                pageHost.addView(actionButton("$full  •  $privateText") {
                    selectedRepo = repo
                    showRepoDetails(repo)
                })
            }
        }
        selectedRepo?.let { repo ->
            pageHost.addView(label("SELECTED: ${repo.optString("full_name")}", 14, teal, true))
            pageHost.addView(actionButton("Refresh recent commits") { loadCommits(repo) })
            pageHost.addView(actionButton("Send current editor file to this repo") { pushEditorFile(repo) })
        }
    }

    private fun loadRepos() {
        val token = tokenStore.getToken()
        if (token.isBlank()) { toast("Connect GitHub first"); return }
        status("Loading repositories…")
        executor.execute {
            try {
                val arr = apiArray("/user/repos?sort=updated&per_page=50", token = token)
                val user = api("/user", token = token).optString("login")
                runOnUiThread {
                    repos = arr
                    githubUser = user
                    status("Loaded ${arr.length()} repositories")
                    showPage("GitHub")
                }
            } catch (e: Exception) {
                runOnUiThread { status("Repository loading failed"); toast(e.message ?: "Network error") }
            }
        }
    }

    private fun showRepoDetails(repo: JSONObject) {
        val full = repo.optString("full_name")
        pageHost.addView(label("Repository: $full", 15, teal, true))
        pageHost.addView(label("Default branch: ${repo.optString("default_branch")}", 12, muted, false))
        pageHost.addView(actionButton("Open repository on GitHub") {
            openUrl(repo.optString("html_url"))
        })
        pageHost.addView(actionButton("Load recent commits") { loadCommits(repo) })
        pageHost.addView(actionButton("Send current editor file here") { pushEditorFile(repo) })
    }

    private fun loadCommits(repo: JSONObject) {
        val token = tokenStore.getToken()
        val full = repo.optString("full_name")
        if (token.isBlank() || full.isBlank()) return
        status("Loading commits…")
        executor.execute {
            try {
                val arr = apiArray("/repos/$full/commits?per_page=10", token = token)
                runOnUiThread {
                    pageHost.addView(label("RECENT COMMITS", 14, purple, true))
                    for (i in 0 until arr.length()) {
                        val item = arr.optJSONObject(i) ?: continue
                        val commit = item.optJSONObject("commit") ?: JSONObject()
                        val msg = commit.optString("message").lineSequence().firstOrNull() ?: "Commit"
                        val author = commit.optJSONObject("author")?.optString("name") ?: "Unknown"
                        pageHost.addView(cardView(msg, author, white))
                    }
                    status("Loaded ${arr.length()} commits")
                }
            } catch (e: Exception) {
                runOnUiThread { status("Could not load commits"); toast(e.message ?: "Network error") }
            }
        }
    }

    private fun pushEditorFile(repo: JSONObject) {
        val token = tokenStore.getToken()
        if (token.isBlank()) { toast("Connect GitHub first"); return }
        val pathInput = edit("Repository file path, e.g. notes/hello.txt")
        val messageInput = edit("Commit message")
        val dialogContent = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(dp(20), dp(8), dp(20), dp(4))
            addView(label("Local file: $currentFile", 13, teal, true))
            addView(pathInput)
            addView(messageInput)
        }
        AlertDialog.Builder(this).setTitle("Commit file to ${repo.optString("name")}")
            .setView(dialogContent)
            .setNegativeButton("Cancel", null)
            .setPositiveButton("Commit & push") { _, _ ->
                val path = pathInput.text.toString().trim()
                val message = messageInput.text.toString().trim().ifBlank { "Update from ALTER" }
                if (!validRepoPath(path)) { toast("Enter a safe repository path"); return@setPositiveButton }
                val file = safeWorkspaceFile(currentFile)
                if (file == null || !file.exists()) { toast("Editor file not found"); return@setPositiveButton }
                val content = file.readText()
                val full = repo.optString("full_name")
                status("Sending commit to GitHub…")
                executor.execute {
                    try {
                        val existing = try { api("/repos/$full/contents/$path", token = token) } catch (_: Exception) { JSONObject() }
                        val body = JSONObject()
                            .put("message", message)
                            .put("content", Base64.encodeToString(content.toByteArray(StandardCharsets.UTF_8), Base64.NO_WRAP))
                            .put("branch", repo.optString("default_branch"))
                        if (existing.has("sha")) body.put("sha", existing.optString("sha"))
                        api("/repos/$full/contents/$path", "PUT", body, token)
                        runOnUiThread { status("Commit pushed successfully"); toast("File sent to GitHub") }
                    } catch (e: Exception) {
                        runOnUiThread { status("Push failed"); toast(e.message ?: "GitHub API error") }
                    }
                }
            }.show()
    }

    private fun terminalPage() {
        pageHost.addView(title("Terminal", "ALTER BUILT-IN COMMAND CONSOLE"))
        val output = TextView(this).apply {
            text = terminalOutput
            textSize = 13f
            typeface = android.graphics.Typeface.MONOSPACE
            setTextColor(teal)
            setBackgroundColor(Color.rgb(8, 8, 12))
            setPadding(dp(12), dp(12), dp(12), dp(12))
        }
        pageHost.addView(output, LinearLayout.LayoutParams(-1, dp(260)))
        val command = edit("Enter command (help)")
        pageHost.addView(command)
        pageHost.addView(actionButton("Run command") {
            val line = command.text.toString().trim()
            if (line.isNotBlank()) {
                terminalOutput += "\n$ $line\n${runBuiltInCommand(line)}\n"
                output.text = terminalOutput
                command.setText("")
            }
        })
        pageHost.addView(label("Supported commands: help, pwd, ls, date, echo, cat, touch, mkdir, clear. This console does not execute arbitrary Android/Linux shell commands.", 12, muted, false))
    }

    private fun runBuiltInCommand(line: String): String {
        val parts = line.split(Regex("\\s+"), limit = 3)
        val name = parts[0].lowercase(Locale.ROOT)
        val arg = if (parts.size > 1) parts[1] else ""
        return try {
            when (name) {
                "help" -> "help  pwd  ls  date  echo TEXT  cat FILE  touch FILE  mkdir DIR  clear"
                "pwd" -> "/ALTER/workspace"
                "ls" -> workspace.list()?.sorted()?.joinToString("\n").orEmpty().ifBlank { "(empty)" }
                "date" -> SimpleDateFormat("yyyy-MM-dd HH:mm:ss", Locale.getDefault()).format(Date())
                "echo" -> line.removePrefix(parts[0]).trim()
                "cat" -> {
                    val f = safeWorkspaceFile(arg)
                    if (f != null && f.isFile) f.readText().take(4000) else "File not found"
                }
                "touch" -> {
                    val f = safeWorkspaceFile(arg)
                    if (f == null) "Invalid file name" else { f.parentFile?.mkdirs(); if (!f.exists()) f.createNewFile(); "Created $arg" }
                }
                "mkdir" -> {
                    val f = safeWorkspaceFile(arg)
                    if (f == null) "Invalid folder name" else { f.mkdirs(); "Directory ready: $arg" }
                }
                "clear" -> { terminalOutput = ""; "Terminal cleared" }
                else -> "Unknown built-in command. Type help."
            }
        } catch (e: Exception) { "Error: ${e.message}" }
    }

    private fun editorPage() {
        pageHost.addView(title("Code Editor", "CREATE • EDIT • SAVE"))
        val name = edit("File name", false)
        name.setText(currentFile)
        val content = EditText(this).apply {
            setTextColor(white)
            setHintTextColor(muted)
            setHint("Write code or text here…")
            textSize = 14f
            gravity = Gravity.TOP or Gravity.START
            minLines = 12
            setPadding(dp(12), dp(12), dp(12), dp(12))
            setBackgroundColor(panel)
            setText(safeWorkspaceFile(currentFile)?.takeIf { it.exists() }?.readText().orEmpty())
        }
        pageHost.addView(name)
        pageHost.addView(content, LinearLayout.LayoutParams(-1, dp(300)))
        pageHost.addView(actionButton("Save file") {
            val fileName = name.text.toString().trim()
            val f = safeWorkspaceFile(fileName)
            if (f == null || fileName.isBlank()) { toast("Invalid file name"); return@actionButton }
            try {
                f.parentFile?.mkdirs()
                f.writeText(content.text.toString())
                currentFile = fileName
                appPrefs.edit().putString("current_file", currentFile).apply()
                editorContent = content.text.toString()
                status("Saved $fileName")
                toast("File saved")
            } catch (e: Exception) { toast("Save failed: ${e.message}") }
        })
        pageHost.addView(actionButton("Open file manager") { showPage("Files") })
    }

    private fun filesPage() {
        pageHost.addView(title("File Manager", "PRIVATE ALTER WORKSPACE"))
        pageHost.addView(label("Workspace: /ALTER/workspace", 12, muted, false))
        val entries = workspace.walkTopDown().filter { it != workspace }.take(100).toList()
        if (entries.isEmpty()) pageHost.addView(label("No files yet.", 14, muted, false))
        entries.forEach { file ->
            val relative = file.relativeTo(workspace).path
            pageHost.addView(actionButton((if (file.isDirectory) "📁 " else "▤ ") + relative) {
                if (file.isFile) {
                    currentFile = relative
                    showPage("Editor")
                } else toast("Folder: $relative")
            })
        }
        pageHost.addView(actionButton("Create new text file") {
            currentFile = "new-file.txt"
            showPage("Editor")
        })
    }


    private fun memoryPage() {
        pageHost.addView(title("Persistent Memory", "LOCAL NOTES • SAVED ON DEVICE"))
        val note = EditText(this).apply {
            setTextColor(white)
            setHintTextColor(muted)
            setHint("Write notes, project plans, TODOs or settings to remember…")
            textSize = 14f
            gravity = Gravity.TOP or Gravity.START
            minLines = 10
            setPadding(dp(12), dp(12), dp(12), dp(12))
            setBackgroundColor(panel)
            setText(appPrefs.getString("memory_notes", "").orEmpty())
        }
        pageHost.addView(note, LinearLayout.LayoutParams(-1, dp(260)))
        pageHost.addView(actionButton("Save memory") {
            appPrefs.edit().putString("memory_notes", note.text.toString()).apply()
            status("Memory saved on this device")
            toast("Memory saved")
        })
        pageHost.addView(label("Notes are stored locally in ALTER app data. They remain after normal app restarts, but are removed if app data is cleared or the app is uninstalled.", 12, muted, false))
    }

    private fun startAlterBackgroundService() {
        try {
            val intent = Intent(this, AlterKeepAliveService::class.java)
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) startForegroundService(intent) else startService(intent)
        } catch (e: Exception) {
            status("Background service could not start: ${e.message ?: "restricted"}")
        }
    }

    private fun requestNotificationPermission() {
        if (Build.VERSION.SDK_INT >= 33 &&
            checkSelfPermission(android.Manifest.permission.POST_NOTIFICATIONS) != android.content.pm.PackageManager.PERMISSION_GRANTED) {
            requestPermissions(arrayOf(android.Manifest.permission.POST_NOTIFICATIONS), 7401)
        }
    }

    private fun buildPage() {
        pageHost.addView(title("Build Center", "AUTOMATED ANDROID BUILDS"))
        card("GITHUB ACTIONS", "Your repository workflow builds the release APK when code is pushed to main.", teal)
        pageHost.addView(actionButton("Open ALTER GitHub Actions") {
            openUrl("https://github.com/Ivan73738182/Alter/actions")
        })
        pageHost.addView(actionButton("Open repository") {
            openUrl("https://github.com/Ivan73738182/Alter")
        })
        pageHost.addView(label("After a successful run, open the workflow run and download the Alter-APK artifact.", 12, muted, false))
    }

    private fun settingsPage() {
        pageHost.addView(title("Settings", "APP • SECURITY • CONNECTIONS"))
        card("BACKGROUND SESSION", "A persistent notification is shown while the ALTER foreground service is running.", teal)
        pageHost.addView(actionButton("Restart background service") { startAlterBackgroundService(); toast("Background service requested") })
        pageHost.addView(actionButton("Open persistent memory") { showPage("Memory") })
        card("GITHUB SECURITY", if (tokenStore.getToken().isBlank()) "No GitHub token saved." else "A GitHub token is stored encrypted on this device.", teal)
        pageHost.addView(actionButton("Disconnect GitHub and erase saved token") {
            tokenStore.clear()
            githubUser = ""
            repos = JSONArray()
            selectedRepo = null
            status("GitHub token erased")
            showPage("Settings")
        })
        pageHost.addView(actionButton("Open GitHub token settings") { openUrl("https://github.com/settings/personal-access-tokens") })
        pageHost.addView(label("ALTER stores workspace files in app-private storage. Uninstalling the app removes this local workspace.", 12, muted, false))
    }

    private fun api(path: String, method: String = "GET", body: JSONObject? = null, token: String = tokenStore.getToken()): JSONObject {
        val conn = (URL("https://api.github.com$path").openConnection() as HttpURLConnection)
        try {
            conn.requestMethod = method
            conn.connectTimeout = 15000
            conn.readTimeout = 20000
            conn.setRequestProperty("Accept", "application/vnd.github+json")
            conn.setRequestProperty("X-GitHub-Api-Version", "2022-11-28")
            conn.setRequestProperty("User-Agent", "ALTER-Android")
            if (token.isNotBlank()) conn.setRequestProperty("Authorization", "Bearer $token")
            if (body != null) {
                conn.doOutput = true
                conn.setRequestProperty("Content-Type", "application/json; charset=utf-8")
                conn.outputStream.use { it.write(body.toString().toByteArray(StandardCharsets.UTF_8)) }
            }
            val code = conn.responseCode
            val stream = if (code in 200..299) conn.inputStream else conn.errorStream
            val response = stream?.bufferedReader()?.use { it.readText() }.orEmpty()
            if (code !in 200..299) {
                val message = try { JSONObject(response).optString("message") } catch (_: Exception) { response }
                throw Exception("HTTP $code: $message")
            }
            return JSONObject(response)
        } finally { conn.disconnect() }
    }

    private fun apiArray(path: String, token: String): JSONArray {
        val conn = (URL("https://api.github.com$path").openConnection() as HttpURLConnection)
        try {
            conn.requestMethod = "GET"
            conn.connectTimeout = 15000
            conn.readTimeout = 20000
            conn.setRequestProperty("Accept", "application/vnd.github+json")
            conn.setRequestProperty("X-GitHub-Api-Version", "2022-11-28")
            conn.setRequestProperty("User-Agent", "ALTER-Android")
            conn.setRequestProperty("Authorization", "Bearer $token")
            val code = conn.responseCode
            val stream = if (code in 200..299) conn.inputStream else conn.errorStream
            val response = stream?.bufferedReader()?.use { it.readText() }.orEmpty()
            if (code !in 200..299) throw Exception("HTTP $code: ${try { JSONObject(response).optString("message") } catch (_: Exception) { response }}")
            return JSONArray(response)
        } finally { conn.disconnect() }
    }

    private fun verifySavedToken() {
        executor.execute {
            try {
                val user = api("/user")
                githubUser = user.optString("login")
                runOnUiThread { status("GitHub connected as @$githubUser") }
            } catch (_: Exception) { runOnUiThread { status("ALTER CORE ONLINE • GitHub not verified") } }
        }
    }

    private fun safeWorkspaceFile(relative: String): File? {
        if (relative.isBlank() || relative.startsWith("/") || relative.contains("\\") || relative.split("/").any { it == ".." || it.isBlank() }) return null
        return try {
            val root = workspace.canonicalFile
            val target = File(root, relative).canonicalFile
            if (target.path == root.path || target.path.startsWith(root.path + File.separator)) target else null
        } catch (_: Exception) { null }
    }

    private fun validRepoPath(path: String): Boolean =
        path.isNotBlank() && !path.startsWith("/") && !path.contains("\\") &&
            path.split("/").none { it.isBlank() || it == "." || it == ".." }

    private fun title(main: String, sub: String): View {
        val box = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL; setPadding(0, dp(12), 0, dp(12)) }
        box.addView(label(main, 26, white, true))
        box.addView(label(sub, 11, purple, true))
        return box
    }

    private fun card(heading: String, body: String, accent: Int) { pageHost.addView(cardView(heading, body, accent)) }

    private fun cardView(heading: String, body: String, accent: Int): View {
        val box = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(dp(16), dp(16), dp(16), dp(16))
            setBackgroundColor(panel)
        }
        box.addView(label(heading, 14, accent, true))
        box.addView(label(body, 16, white, false).apply { setPadding(0, dp(8), 0, 0) })
        val lp = LinearLayout.LayoutParams(-1, -2).apply { bottomMargin = dp(12) }
        box.layoutParams = lp
        return box
    }

    private fun row() = LinearLayout(this).apply { orientation = LinearLayout.HORIZONTAL; gravity = Gravity.CENTER_VERTICAL }
    private fun label(text: String, size: Int, color: Int, bold: Boolean) = TextView(this).apply {
        this.text = text
        textSize = size.toFloat()
        setTextColor(color)
        if (bold) setTypeface(null, android.graphics.Typeface.BOLD)
    }

    private fun edit(hintText: String, password: Boolean = false) = EditText(this).apply {
        hint = hintText
        textSize = 14f
        setTextColor(white)
        setHintTextColor(muted)
        setPadding(dp(12), dp(10), dp(12), dp(10))
        setBackgroundColor(panel)
        if (password) inputType = android.text.InputType.TYPE_CLASS_TEXT or android.text.InputType.TYPE_TEXT_VARIATION_PASSWORD
        val lp = LinearLayout.LayoutParams(-1, -2).apply { bottomMargin = dp(8); topMargin = dp(4) }
        layoutParams = lp
    }

    private fun actionButton(textValue: String, action: () -> Unit) = Button(this).apply {
        text = textValue
        isAllCaps = false
        textSize = 13f
        setTextColor(white)
        backgroundTintList = android.content.res.ColorStateList.valueOf(Color.rgb(65, 48, 91))
        setOnClickListener { action() }
        layoutParams = LinearLayout.LayoutParams(-1, -2).apply { bottomMargin = dp(8) }
    }

    private fun status(message: String) { runOnUiThread { statusLine.text = "●  $message" } }
    private fun toast(message: String) = Toast.makeText(this, message, Toast.LENGTH_LONG).show()
    private fun dp(value: Int): Int = (value * resources.displayMetrics.density).toInt()
    private fun openUrl(url: String) {
        if (url.isBlank()) return
        try { startActivity(Intent(Intent.ACTION_VIEW, Uri.parse(url))) } catch (_: Exception) { toast("Cannot open link") }
    }

    override fun onDestroy() {
        executor.shutdown()
        super.onDestroy()
    }
}

private class SecureTokenStore(context: Context) {
    private val prefs = context.getSharedPreferences("alter_secure_store", Context.MODE_PRIVATE)
    private val alias = "alter_github_token_key"

    fun saveToken(token: String) {
        val cipher = Cipher.getInstance("AES/GCM/NoPadding")
        cipher.init(Cipher.ENCRYPT_MODE, getKey())
        val encrypted = cipher.doFinal(token.toByteArray(StandardCharsets.UTF_8))
        val packed = cipher.iv + encrypted
        prefs.edit().putString("github_token", Base64.encodeToString(packed, Base64.NO_WRAP)).apply()
    }

    fun getToken(): String {
        val packedText = prefs.getString("github_token", null) ?: return ""
        return try {
            val packed = Base64.decode(packedText, Base64.NO_WRAP)
            val iv = packed.copyOfRange(0, 12)
            val encrypted = packed.copyOfRange(12, packed.size)
            val cipher = Cipher.getInstance("AES/GCM/NoPadding")
            cipher.init(Cipher.DECRYPT_MODE, getKey(), GCMParameterSpec(128, iv))
            String(cipher.doFinal(encrypted), StandardCharsets.UTF_8)
        } catch (_: Exception) { "" }
    }

    fun clear() { prefs.edit().remove("github_token").apply() }

    private fun getKey(): SecretKey {
        val store = KeyStore.getInstance("AndroidKeyStore").apply { load(null) }
        val existing = store.getKey(alias, null) as? SecretKey
        if (existing != null) return existing
        val generator = KeyGenerator.getInstance(KeyProperties.KEY_ALGORITHM_AES, "AndroidKeyStore")
        val spec = KeyGenParameterSpec.Builder(
            alias,
            KeyProperties.PURPOSE_ENCRYPT or KeyProperties.PURPOSE_DECRYPT
        ).setBlockModes(KeyProperties.BLOCK_MODE_GCM)
            .setEncryptionPaddings(KeyProperties.ENCRYPTION_PADDING_NONE)
            .setRandomizedEncryptionRequired(true)
            .build()
        generator.init(spec)
        return generator.generateKey()
    }
}
