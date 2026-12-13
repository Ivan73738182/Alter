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
import android.text.Editable
import android.text.TextWatcher
import android.text.style.ForegroundColorSpan
import java.io.FileInputStream
import java.io.FileOutputStream
import java.util.zip.ZipEntry
import java.util.zip.ZipOutputStream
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
    private var activeBranch = "main"
    private var pendingBackupFile: File? = null
    private var terminalOutput = "ALTER Terminal ready.\nType help to see built-in commands.\n"
    private val tokenStore by lazy { SecureTokenStore(this) }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        currentFile = appPrefs.getString("current_file", "hello.txt") ?: "hello.txt"
        if (!File(workspace, currentFile).exists()) File(workspace, currentFile).apply { parentFile?.mkdirs(); writeText("Welcome to ALTER CORE v1.5\n") }
        buildShell()
        showPage("Terminal")
        startAlterBackgroundService()
        requestNotificationPermission()
        if (tokenStore.getToken().isNotBlank()) verifySavedToken()
    }

    private fun buildShell() {
        window.statusBarColor = Color.BLACK
        window.navigationBarColor = Color.BLACK
        window.decorView.systemUiVisibility = 0

        bg = Color.BLACK
        panel = Color.BLACK
        white = Color.rgb(75, 255, 125)
        muted = Color.rgb(35, 155, 75)
        teal = Color.rgb(75, 255, 125)
        purple = Color.rgb(75, 255, 125)

        val root = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setBackgroundColor(Color.BLACK)
            setPadding(dp(12), dp(8), dp(12), dp(8))
        }

        statusLine = TextView(this).apply {
            text = "ALTER CORE ONLINE"
            setTextColor(Color.BLACK)
        }

        pageHost = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setBackgroundColor(Color.BLACK)
        }

        root.addView(
            pageHost,
            LinearLayout.LayoutParams(-1, -1)
        )

        setContentView(root)
    }

    private fun showPage(page: String) {
        pageHost.removeAllViews()
        when (page) {
            "Dashboard" -> dashboard()
            "GitHub" -> githubPage()
            "Projects" -> projectsPage()
            "Git" -> gitPage()
            "Logs" -> logsPage()
            "Backup" -> backupPage()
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
                    activeBranch = appPrefs.getString("active_branch", repo.optString("default_branch", "main")) ?: repo.optString("default_branch", "main")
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
                val arr = apiArray("/repos/$full/commits?sha=$activeBranch&per_page=10", token = token)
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
                            .put("branch", activeBranch.ifBlank { repo.optString("default_branch") })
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
        pageHost.removeAllViews()
        pageHost.setBackgroundColor(Color.BLACK)

        val history = mutableListOf<String>()
        var historyIndex = 0

        val output = TextView(this).apply {
            text = terminalOutput.ifBlank {
                "ALTER TERMINAL v2.0\nGREEN TERMINAL\nType 'help' to begin.\n\n"
            }
            textSize = 14f
            typeface = android.graphics.Typeface.MONOSPACE
            setTextColor(Color.rgb(75, 255, 125))
            setBackgroundColor(Color.BLACK)
            setPadding(dp(4), dp(8), dp(4), dp(12))
            setTextIsSelectable(true)
        }

        val scroll = ScrollView(this).apply {
            isFillViewport = true
            setBackgroundColor(Color.BLACK)
            addView(output)
        }

        val inputRow = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            setBackgroundColor(Color.BLACK)
        }

        val prompt = TextView(this).apply {
            text = "ALTER >"
            textSize = 14f
            typeface = android.graphics.Typeface.MONOSPACE
            setTextColor(Color.rgb(75, 255, 125))
            setPadding(0, 0, dp(8), 0)
        }

        val command = EditText(this).apply {
            hint = "Enter command..."
            textSize = 14f
            typeface = android.graphics.Typeface.MONOSPACE
            setTextColor(Color.rgb(75, 255, 125))
            setHintTextColor(Color.rgb(35, 110, 55))
            setBackgroundColor(Color.BLACK)
            setSingleLine(true)
            imeOptions = android.view.inputmethod.EditorInfo.IME_ACTION_DONE
            inputType = android.text.InputType.TYPE_CLASS_TEXT
            setPadding(dp(4), dp(8), dp(4), dp(8))
        }

        fun executeCommand() {
            val line = command.text.toString().trim()
            if (line.isBlank()) return

            history.add(line)
            historyIndex = history.size

            val result = runBuiltInCommand(line)

            if (line == "clear") {
                terminalOutput = ""
                output.text = ""
            } else {
                terminalOutput += "\nALTER > $line\n$result\n"
                output.text = terminalOutput
            }

            command.setText("")
            scroll.post { scroll.fullScroll(View.FOCUS_DOWN) }
        }

        command.setOnEditorActionListener { _, actionId, event ->
            val enter = event?.keyCode == android.view.KeyEvent.KEYCODE_ENTER
            if (actionId == android.view.inputmethod.EditorInfo.IME_ACTION_DONE || enter) {
                executeCommand()
                true
            } else {
                false
            }
        }

        command.setOnKeyListener { _, keyCode, event ->
            if (event.action != android.view.KeyEvent.ACTION_DOWN) {
                return@setOnKeyListener false
            }

            when (keyCode) {
                android.view.KeyEvent.KEYCODE_DPAD_UP -> {
                    if (history.isNotEmpty()) {
                        historyIndex = (historyIndex - 1).coerceAtLeast(0)
                        command.setText(history[historyIndex])
                        command.setSelection(command.text.length)
                    }
                    true
                }

                android.view.KeyEvent.KEYCODE_DPAD_DOWN -> {
                    if (history.isNotEmpty()) {
                        historyIndex = (historyIndex + 1).coerceAtMost(history.size)
                        command.setText(
                            if (historyIndex == history.size) "" else history[historyIndex]
                        )
                        command.setSelection(command.text.length)
                    }
                    true
                }

                else -> false
            }
        }

        inputRow.addView(prompt)

        inputRow.addView(
            command,
            LinearLayout.LayoutParams(0, -2, 1f)
        )

        pageHost.addView(
            scroll,
            LinearLayout.LayoutParams(-1, 0, 1f)
        )

        pageHost.addView(
            View(this).apply {
                setBackgroundColor(Color.rgb(35, 110, 55))
            },
            LinearLayout.LayoutParams(-1, dp(1))
        )

        pageHost.addView(
            inputRow,
            LinearLayout.LayoutParams(-1, -2)
        )

        command.requestFocus()
    }

    private fun runBuiltInCommand(line: String): String {
        val parts = line.split(Regex("\\s+"), limit = 3)
        val name = parts[0].lowercase(Locale.ROOT)
        val arg = if (parts.size > 1) parts[1] else ""
        return try {
            when (name) {
                "help" -> "help | pwd | whoami | ls [DIR] | tree | date | echo TEXT | cat FILE | head FILE | touch FILE | mkdir DIR | write FILE TEXT | append FILE TEXT | find TEXT | stat FILE | clear"
                "pwd" -> "/ALTER/workspace"
                "whoami" -> "alter-user (private app workspace)"
                "ls" -> {
                    val dir = if (arg.isBlank()) workspace else safeWorkspaceFile(arg)
                    if (dir == null || !dir.isDirectory) "Directory not found"
                    else dir.listFiles()?.sortedBy { it.name }?.joinToString("\n") { if (it.isDirectory) "[DIR]  ${it.name}" else it.name }.orEmpty().ifBlank { "(empty)" }
                }
                "tree" -> {
                    val rows = workspace.walkTopDown().filter { it != workspace }.take(100)
                        .map { it.relativeTo(workspace).path + if (it.isDirectory) "/" else "" }.toList()
                    rows.joinToString("\n").ifBlank { "(empty workspace)" }
                }
                "date" -> SimpleDateFormat("yyyy-MM-dd HH:mm:ss", Locale.getDefault()).format(Date())
                "echo" -> line.removePrefix(parts[0]).trim()
                "cat" -> {
                    val f = safeWorkspaceFile(arg)
                    if (f != null && f.isFile) f.readText().take(12000) else "File not found"
                }
                "head" -> {
                    val f = safeWorkspaceFile(arg)
                    if (f != null && f.isFile) f.readLines().take(20).joinToString("\n") else "File not found"
                }
                "touch" -> {
                    val f = safeWorkspaceFile(arg)
                    if (f == null) "Invalid file name" else { f.parentFile?.mkdirs(); if (!f.exists()) f.createNewFile(); "Created $arg" }
                }
                "mkdir" -> {
                    val f = safeWorkspaceFile(arg)
                    if (f == null) "Invalid folder name" else { f.mkdirs(); "Directory ready: $arg" }
                }
                "write", "append" -> {
                    val rest = line.substringAfter(parts[0], "").trimStart()
                    val fileName = rest.substringBefore(" ")
                    val value = rest.substringAfter(" ", "")
                    val f = safeWorkspaceFile(fileName)
                    if (f == null || fileName.isBlank()) "Usage: $name FILE TEXT"
                    else {
                        f.parentFile?.mkdirs()
                        if (name == "append") f.appendText(value + "\n") else f.writeText(value + "\n")
                        "Saved ${value.length} characters to $fileName"
                    }
                }
                "find" -> {
                    val needle = line.substringAfter(parts[0], "").trim()
                    if (needle.isBlank()) "Usage: find TEXT"
                    else workspace.walkTopDown().filter { it.isFile }.take(200)
                        .filter { runCatching { it.readText().contains(needle, ignoreCase = true) }.getOrDefault(false) }
                        .joinToString("\n") { it.relativeTo(workspace).path }.ifBlank { "No matches" }
                }
                "stat" -> {
                    val f = safeWorkspaceFile(arg)
                    if (f == null || !f.exists()) "File not found"
                    else "Name: ${f.name}\nType: ${if (f.isDirectory) "directory" else "file"}\nSize: ${f.length()} bytes\nModified: ${Date(f.lastModified())}"
                }
                "clear" -> { terminalOutput = ""; "Terminal cleared" }
                else -> "Unknown built-in command. Type help."
            }
        } catch (e: Exception) { "Error: ${e.message}" }
    }


    private fun runInTermux(command: String) {
        try {
            val intent = Intent("com.termux.RUN_COMMAND").apply {
                setClassName("com.termux", "com.termux.app.RunCommandService")
                putExtra("com.termux.RUN_COMMAND_PATH", "/data/data/com.termux/files/usr/bin/bash")
                putExtra("com.termux.RUN_COMMAND_ARGUMENTS", arrayOf("-lc", command))
                putExtra("com.termux.RUN_COMMAND_WORKDIR", "/data/data/com.termux/files/home")
                putExtra("com.termux.RUN_COMMAND_BACKGROUND", false)
            }
            startService(intent)
            logEvent("Termux command dispatched (command text omitted)")
            toast("Command sent to Termux")
        } catch (e: Exception) {
            toast("Termux bridge unavailable. Check Termux install and external-app permission.")
            logEvent("Termux bridge dispatch failed")
        }
    }

    private fun editorPage() {
        pageHost.addView(title("Code Editor", "MULTI-FILE • LINE NUMBERS • SYNTAX COLORS"))
        val name = edit("File name", false)
        name.setText(currentFile)
        pageHost.addView(name)
        val editorRow = LinearLayout(this).apply { orientation = LinearLayout.HORIZONTAL; setBackgroundColor(panel) }
        val lineNumbers = TextView(this).apply {
            text = "1"
            setTextColor(muted)
            textSize = 13f
            typeface = android.graphics.Typeface.MONOSPACE
            gravity = Gravity.TOP or Gravity.END
            setPadding(dp(8), dp(12), dp(8), dp(12))
            setBackgroundColor(Color.rgb(26, 24, 34))
        }
        val content = EditText(this).apply {
            setTextColor(white)
            setHintTextColor(muted)
            setHint("Write Kotlin, Java, XML, JSON, Markdown or text…")
            textSize = 13f
            typeface = android.graphics.Typeface.MONOSPACE
            gravity = Gravity.TOP or Gravity.START
            minLines = 14
            setPadding(dp(10), dp(12), dp(10), dp(12))
            setBackgroundColor(panel)
            inputType = android.text.InputType.TYPE_CLASS_TEXT or
                android.text.InputType.TYPE_TEXT_FLAG_MULTI_LINE or
                android.text.InputType.TYPE_TEXT_FLAG_NO_SUGGESTIONS
            setText(safeWorkspaceFile(currentFile)?.takeIf { it.exists() }?.readText().orEmpty())
        }
        editorRow.addView(lineNumbers, LinearLayout.LayoutParams(dp(42), dp(320)))
        editorRow.addView(content, LinearLayout.LayoutParams(0, dp(320), 1f))
        pageHost.addView(editorRow)
        fun updateLines() {
            val count = content.text.toString().count { it == '\n' } + 1
            lineNumbers.text = (1..count).joinToString("\n")
        }
        content.addTextChangedListener(object : TextWatcher {
            override fun beforeTextChanged(s: CharSequence?, start: Int, count: Int, after: Int) {}
            override fun onTextChanged(s: CharSequence?, start: Int, before: Int, count: Int) { updateLines() }
            override fun afterTextChanged(editable: Editable?) {
                editable ?: return
                applySyntaxColors(editable)
            }
        })
        updateLines()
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
        pageHost.addView(actionButton("Open project manager") { showPage("Projects") })
        pageHost.addView(actionButton("Open file manager") { showPage("Files") })
    }

    private fun applySyntaxColors(editable: Editable) {
        try {
            editable.getSpans(0, editable.length, ForegroundColorSpan::class.java).forEach {
                editable.removeSpan(it)
            }
            val text = editable.toString()
            val extension = currentFile.substringAfterLast('.', "").lowercase(Locale.ROOT)
            val rules: List<Pair<Regex, Int>> = when (extension) {
                "kt", "java", "js", "ts", "c", "cpp", "h" -> listOf(
                    Regex("""//[^\n]*|/\*[\s\S]*?\*/""") to muted,
                    Regex("""(["']).*?\1""") to teal,
                    Regex("""\b(class|fun|val|var|if|else|when|for|while|return|public|private|static|void|new|import|package|const|let|function|try|catch)\b""") to purple,
                    Regex("""\b(true|false|null|this|super)\b""") to Color.rgb(255, 190, 100),
                    Regex("""\b[0-9]+\b""") to Color.rgb(120, 190, 255)
                )
                "xml", "html" -> listOf(
                    Regex("""<!--[\s\S]*?-->""") to muted,
                    Regex("""</?[A-Za-z0-9:_-]+""") to purple,
                    Regex("""[A-Za-z_:][-A-Za-z0-9_:]*(?=\s*=)""") to teal,
                    Regex("""(["']).*?\1""") to Color.rgb(255, 190, 100)
                )
                "json" -> listOf(
                    Regex("""\"[^"]+\"(?=\s*:)""") to teal,
                    Regex(""":\s*\"[^"]*\"""") to Color.rgb(255, 190, 100),
                    Regex("""\b(true|false|null)\b""") to purple,
                    Regex("""\b[0-9]+\b""") to Color.rgb(120, 190, 255)
                )
                "md" -> listOf(
                    Regex("""^#{1,6}.*$""", RegexOption.MULTILINE) to purple,
                    Regex("""\*\*[^*]+\*\*""") to teal,
                    Regex("""`[^`]+`""") to Color.rgb(255, 190, 100)
                )
                else -> emptyList()
            }
            rules.forEach { (regex, color) ->
                regex.findAll(text).forEach { match ->
                    editable.setSpan(
                        ForegroundColorSpan(color),
                        match.range.first,
                        match.range.last + 1,
                        android.text.Spannable.SPAN_EXCLUSIVE_EXCLUSIVE
                    )
                }
            }
        } catch (_: Exception) { }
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


    private fun projectsPage() {
        pageHost.addView(title("Project Manager", "CREATE • OPEN • ORGANIZE"))
        val projectsDir = File(workspace, "projects").apply { mkdirs() }
        val active = appPrefs.getString("active_project", "default") ?: "default"
        card("ACTIVE PROJECT", active, teal)
        pageHost.addView(actionButton("Create project") {
            val input = edit("Project name")
            AlertDialog.Builder(this).setTitle("New project").setView(input)
                .setNegativeButton("Cancel", null)
                .setPositiveButton("Create") { _, _ ->
                    val name = input.text.toString().trim()
                    if (!name.matches(Regex("[A-Za-z0-9._-]{1,40}"))) {
                        toast("Use 1–40 letters, numbers, dot, dash or underscore")
                    } else {
                        val dir = File(projectsDir, name)
                        if (!dir.exists()) {
                            dir.mkdirs()
                            File(dir, "README.md").writeText("# $name\n\nCreated with ALTER CORE v1.5.\n")
                        }
                        appPrefs.edit().putString("active_project", name).apply()
                        currentFile = "projects/$name/README.md"
                        appPrefs.edit().putString("current_file", currentFile).apply()
                        logEvent("Project created/opened: $name")
                        showPage("Projects")
                    }
                }.show()
        })
        val dirs = projectsDir.listFiles()?.filter { it.isDirectory }?.sortedBy { it.name }.orEmpty()
        if (dirs.isEmpty()) pageHost.addView(label("No projects yet. Create your first project.", 13, muted, false))
        dirs.forEach { dir ->
            val selected = dir.name == active
            pageHost.addView(actionButton((if (selected) "● " else "○ ") + dir.name) {
                appPrefs.edit().putString("active_project", dir.name).apply()
                val readme = File(dir, "README.md")
                if (readme.exists()) currentFile = "projects/${dir.name}/README.md"
                appPrefs.edit().putString("current_file", currentFile).apply()
                logEvent("Active project: ${dir.name}")
                showPage("Projects")
            })
            pageHost.addView(label("${dir.walkTopDown().count { it.isFile }} files", 11, muted, false))
        }
        pageHost.addView(actionButton("Open active project files") { showPage("Files") })
    }

    private fun gitPage() {
        pageHost.addView(title("Git Center", "BRANCHES • PULL • COMMIT • PUSH"))
        val repo = selectedRepo
        if (repo == null) {
            card("NO REPOSITORY SELECTED", "Open GitHub Center and select a repository first.", muted)
            pageHost.addView(actionButton("Open GitHub Center") { showPage("GitHub") })
            return
        }
        val full = repo.optString("full_name")
        pageHost.addView(label("REPOSITORY: $full", 14, teal, true))
        pageHost.addView(label("ACTIVE BRANCH: $activeBranch", 12, purple, true))
        pageHost.addView(actionButton("Load branches") { loadBranches(repo) })
        pageHost.addView(actionButton("Pull remote file into editor") { pullRemoteFile(repo) })
        pageHost.addView(actionButton("Commit & push current editor file") { pushEditorFile(repo) })
        pageHost.addView(actionButton("View recent commits") { loadCommits(repo) })
        pageHost.addView(label("BRANCHES", 13, purple, true))
        val branches = appPrefs.getString("cached_branches", "").orEmpty()
        if (branches.isNotBlank()) {
            branches.split("\n").filter { it.isNotBlank() }.forEach { branch ->
                pageHost.addView(actionButton((if (branch == activeBranch) "● " else "○ ") + branch) {
                    activeBranch = branch
                    appPrefs.edit().putString("active_branch", branch).apply()
                    status("Branch selected: $branch")
                    showPage("Git")
                })
            }
        } else {
            pageHost.addView(label("Load branches to choose a target branch.", 12, muted, false))
        }
        pageHost.addView(label("Git operations use the GitHub API. They update remote files and commits; they are not a local .git checkout.", 11, muted, false))
    }

    private fun loadBranches(repo: JSONObject) {
        val token = tokenStore.getToken()
        if (token.isBlank()) { toast("Connect GitHub first"); return }
        val full = repo.optString("full_name")
        status("Loading branches…")
        executor.execute {
            try {
                val arr = apiArray("/repos/$full/branches?per_page=100", token)
                val names = (0 until arr.length()).mapNotNull { arr.optJSONObject(it)?.optString("name")?.takeIf { n -> n.isNotBlank() } }
                runOnUiThread {
                    appPrefs.edit().putString("cached_branches", names.joinToString("\n")).apply()
                    if (names.contains(activeBranch).not()) activeBranch = repo.optString("default_branch", "main")
                    status("Loaded ${names.size} branches")
                    showPage("Git")
                }
            } catch (e: Exception) {
                runOnUiThread { status("Branch loading failed"); toast(e.message ?: "GitHub API error") }
            }
        }
    }

    private fun pullRemoteFile(repo: JSONObject) {
        val token = tokenStore.getToken()
        if (token.isBlank()) { toast("Connect GitHub first"); return }
        val pathInput = edit("Remote file path, e.g. README.md")
        AlertDialog.Builder(this).setTitle("Pull remote file")
            .setMessage("Download one file from $activeBranch into ALTER workspace.")
            .setView(pathInput).setNegativeButton("Cancel", null)
            .setPositiveButton("Pull") { _, _ ->
                val path = pathInput.text.toString().trim()
                if (!validRepoPath(path)) { toast("Enter a safe repository path"); return@setPositiveButton }
                val full = repo.optString("full_name")
                status("Pulling $path…")
                executor.execute {
                    try {
                        val obj = api("/repos/$full/contents/$path?ref=$activeBranch", token = token)
                        val encoded = obj.optString("content").replace("\n", "")
                        val bytes = Base64.decode(encoded, Base64.DEFAULT)
                        val destination = safeWorkspaceFile(path)
                            ?: throw Exception("Unsafe destination path")
                        destination.parentFile?.mkdirs()
                        destination.writeBytes(bytes)
                        runOnUiThread {
                            currentFile = path
                            appPrefs.edit().putString("current_file", currentFile).apply()
                            status("Pulled $path")
                            toast("File downloaded into workspace")
                            showPage("Editor")
                        }
                    } catch (e: Exception) {
                        runOnUiThread { status("Pull failed"); toast(e.message ?: "GitHub API error") }
                    }
                }
            }.show()
    }

    private fun logsPage() {
        pageHost.addView(title("Event Logs", "LOCAL DIAGNOSTICS"))
        val logFile = File(filesDir, "alter-events.log")
        val content = TextView(this).apply {
            setTextColor(teal)
            textSize = 11f
            typeface = android.graphics.Typeface.MONOSPACE
            setPadding(dp(12), dp(12), dp(12), dp(12))
            setBackgroundColor(Color.rgb(8, 8, 12))
            text = if (logFile.exists()) logFile.readText().takeLast(24000) else "No events logged yet."
        }
        pageHost.addView(content, LinearLayout.LayoutParams(-1, dp(360)))
        pageHost.addView(actionButton("Refresh logs") { showPage("Logs") })
        pageHost.addView(actionButton("Clear logs") {
            logFile.writeText("")
            status("Logs cleared")
            showPage("Logs")
        })
        pageHost.addView(label("Logs are stored locally. GitHub tokens and file contents are not written to this log.", 11, muted, false))
    }

    private fun backupPage() {
        pageHost.addView(title("Backup Center", "EXPORT YOUR ALTER WORKSPACE"))
        card("LOCAL DATA", "Projects, source files and workspace content can be exported as a ZIP archive.", teal)
        pageHost.addView(actionButton("Export workspace ZIP") {
            try {
                val temp = File(cacheDir, "ALTER-workspace-backup.zip")
                ZipOutputStream(FileOutputStream(temp)).use { zip ->
                    workspace.walkTopDown().filter { it.isFile }.forEach { file ->
                        val relative = file.relativeTo(workspace).invariantSeparatorsPath
                        zip.putNextEntry(ZipEntry("workspace/$relative"))
                        file.inputStream().use { it.copyTo(zip) }
                        zip.closeEntry()
                    }
                    val prefsText = JSONObject()
                        .put("current_file", currentFile)
                        .put("active_project", appPrefs.getString("active_project", "default"))
                        .put("memory_notes", appPrefs.getString("memory_notes", ""))
                    zip.putNextEntry(ZipEntry("alter-settings.json"))
                    zip.write(prefsText.toString(2).toByteArray(StandardCharsets.UTF_8))
                    zip.closeEntry()
                }
                pendingBackupFile = temp
                val intent = Intent(Intent.ACTION_CREATE_DOCUMENT).apply {
                    addCategory(Intent.CATEGORY_OPENABLE)
                    type = "application/zip"
                    putExtra(Intent.EXTRA_TITLE, "ALTER-workspace-backup.zip")
                }
                startActivityForResult(intent, REQUEST_EXPORT_BACKUP)
            } catch (e: Exception) { toast("Backup failed: ${e.message}") }
        })
        pageHost.addView(actionButton("Import workspace backup ZIP") {
            val intent = Intent(Intent.ACTION_OPEN_DOCUMENT).apply {
                addCategory(Intent.CATEGORY_OPENABLE)
                type = "application/zip"
            }
            startActivityForResult(intent, REQUEST_IMPORT_BACKUP)
        })
        pageHost.addView(label("The ZIP contains workspace files and local project preferences. GitHub credentials are deliberately excluded. Import accepts only workspace/ files and blocks path traversal.", 12, muted, false))
    }

    @Deprecated("Use Activity Result APIs in a future version")
    override fun onActivityResult(requestCode: Int, resultCode: Int, data: Intent?) {
        super.onActivityResult(requestCode, resultCode, data)
        if (requestCode == REQUEST_EXPORT_BACKUP && resultCode == RESULT_OK) {
            val uri = data?.data ?: return
            val backup = pendingBackupFile ?: return
            try {
                contentResolver.openOutputStream(uri)?.use { out -> backup.inputStream().use { it.copyTo(out) } }
                status("Workspace backup exported")
                toast("Backup saved")
            } catch (e: Exception) { toast("Could not save backup: ${e.message}") }
        } else if (requestCode == REQUEST_IMPORT_BACKUP && resultCode == RESULT_OK) {
            val uri = data?.data ?: return
            try {
                importWorkspaceBackup(uri)
                status("Workspace backup imported")
                toast("Workspace restored")
                showPage("Files")
            } catch (e: Exception) {
                status("Backup import failed")
                toast("Import failed: ${e.message}")
            }
        }
    }

    private fun importWorkspaceBackup(uri: Uri) {
        var entries = 0
        var totalBytes = 0L
        contentResolver.openInputStream(uri)?.use { input ->
            java.util.zip.ZipInputStream(input).use { zip ->
                while (true) {
                    val entry = zip.nextEntry ?: break
                    if (++entries > 1000) throw Exception("Too many archive entries")
                    if (!entry.isDirectory && entry.name.startsWith("workspace/")) {
                        val relative = entry.name.removePrefix("workspace/")
                        val destination = safeWorkspaceFile(relative)
                            ?: throw Exception("Unsafe path in archive")
                        destination.parentFile?.mkdirs()
                        FileOutputStream(destination).use { output ->
                            val buffer = ByteArray(8192)
                            while (true) {
                                val count = zip.read(buffer)
                                if (count < 0) break
                                totalBytes += count
                                if (totalBytes > 30L * 1024L * 1024L) throw Exception("Backup exceeds 30 MB limit")
                                output.write(buffer, 0, count)
                            }
                        }
                    }
                    zip.closeEntry()
                }
            }
        } ?: throw Exception("Cannot open selected archive")
        logEvent("Workspace backup imported: $entries entries, $totalBytes bytes")
    }

    private fun buildPage() {
        pageHost.addView(title("Build Center", "GITHUB ACTIONS • RELEASE BUILDS"))
        pageHost.addView(actionButton("Refresh workflow runs") { loadWorkflowRuns() })
        pageHost.addView(actionButton("Open ALTER GitHub Actions") {
            openUrl("https://github.com/Ivan73738182/Alter/actions")
        })
        pageHost.addView(actionButton("Open repository") {
            openUrl("https://github.com/Ivan73738182/Alter")
        })
        pageHost.addView(label("Recent workflow runs", 14, purple, true))
        pageHost.addView(label("To read runs through the API, the token needs Actions: read permission. The GitHub website link works without that extra permission.", 11, muted, false))
    }

    private fun loadWorkflowRuns() {
        val token = tokenStore.getToken()
        val repo = selectedRepo
        if (token.isBlank() || repo == null) {
            toast("Connect GitHub and select a repository first")
            return
        }
        val full = repo.optString("full_name")
        status("Loading GitHub Actions…")
        executor.execute {
            try {
                val result = api("/repos/$full/actions/runs?per_page=10", token = token)
                val runs = result.optJSONArray("workflow_runs") ?: JSONArray()
                runOnUiThread {
                    pageHost.addView(label("LATEST RUNS", 14, teal, true))
                    for (i in 0 until runs.length()) {
                        val run = runs.optJSONObject(i) ?: continue
                        val name = run.optString("name", "Workflow")
                        val state = run.optString("status")
                        val conclusion = run.optString("conclusion", "running")
                        val branch = run.optString("head_branch")
                        val titleText = "$name • $state / $conclusion"
                        pageHost.addView(actionButton("$titleText  •  $branch") {
                            openUrl(run.optString("html_url"))
                        })
                    }
                    status("Loaded ${runs.length()} workflow runs")
                }
            } catch (e: Exception) {
                runOnUiThread {
                    status("Actions API unavailable")
                    toast("${e.message}. Check token Actions: read permission.")
                }
            }
        }
    }

    private fun settingsPage() {
        pageHost.addView(title("Settings", "APP • SECURITY • CONNECTIONS"))
        card("BACKGROUND SESSION", "A persistent notification is shown while the ALTER foreground service is running.", teal)
        pageHost.addView(actionButton("Restart background service") { startAlterBackgroundService(); toast("Background service requested") })
        pageHost.addView(actionButton("Open persistent memory") { showPage("Memory") })
        pageHost.addView(actionButton("Open project manager") { showPage("Projects") })
        pageHost.addView(actionButton("Open event logs") { showPage("Logs") })
        pageHost.addView(actionButton("Open backup center") { showPage("Backup") })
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

    private fun logEvent(message: String) {
        try {
            val logFile = File(filesDir, "alter-events.log")
            val stamp = SimpleDateFormat("yyyy-MM-dd HH:mm:ss", Locale.getDefault()).format(Date())
            logFile.appendText("[$stamp] $message\n")
            if (logFile.length() > 512 * 1024) {
                val lines = logFile.readLines().takeLast(1500)
                logFile.writeText(lines.joinToString("\n", postfix = "\n"))
            }
        } catch (_: Exception) { }
    }

    private fun status(message: String) {
        logEvent(message)
        runOnUiThread { statusLine.text = "●  $message" }
    }
    private fun toast(message: String) = Toast.makeText(this, message, Toast.LENGTH_LONG).show()
    private fun dp(value: Int): Int = (value * resources.displayMetrics.density).toInt()
    private fun openUrl(url: String) {
        if (url.isBlank()) return
        try { startActivity(Intent(Intent.ACTION_VIEW, Uri.parse(url))) } catch (_: Exception) { toast("Cannot open link") }
    }

    companion object { private const val REQUEST_EXPORT_BACKUP = 9031; private const val REQUEST_IMPORT_BACKUP = 9032 }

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
