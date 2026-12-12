package com.ivangames.alter

import android.graphics.Color
import android.graphics.Typeface
import android.os.Bundle
import android.view.Gravity
import android.view.View
import android.widget.Button
import android.widget.EditText
import android.widget.LinearLayout
import android.widget.ScrollView
import android.widget.TextView
import androidx.appcompat.app.AppCompatActivity

class MainActivity : AppCompatActivity() {
    private val bg = Color.rgb(16, 16, 20)
    private val sidebar = Color.rgb(23, 23, 31)
    private val card = Color.rgb(32, 32, 43)
    private val purple = Color.rgb(155, 112, 255)
    private val green = Color.rgb(0, 229, 176)
    private val white = Color.rgb(245, 243, 255)
    private val muted = Color.rgb(137, 137, 155)
    private lateinit var content: LinearLayout
    private lateinit var pageTitle: TextView

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        window.statusBarColor = bg
        window.navigationBarColor = bg
        window.decorView.systemUiVisibility = 0
        setContentView(createShell())
        showDashboard()
    }

    private fun createShell(): View {
        val root = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            setBackgroundColor(bg)
        }

        val navScroll = ScrollView(this).apply {
            isFillViewport = true
            setBackgroundColor(sidebar)
        }
        val nav = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(dp(12), dp(20), dp(12), dp(20))
        }
        nav.addView(label("ALTER", 24, purple, true))
        nav.addView(label("DEVELOPMENT ENVIRONMENT", 9, muted, false).apply {
            setPadding(0, dp(4), 0, dp(24))
        })

        val items = listOf(
            "⌂" to "Dashboard",
            "◎" to "GitHub Center",
            ">_" to "Terminal",
            "</>" to "Code Editor",
            "▣" to "File Manager",
            "⚙" to "Build Center",
            "☷" to "Settings"
        )
        items.forEach { (symbol, name) ->
            nav.addView(navButton("$symbol  $name") {
                when (name) {
                    "Dashboard" -> showDashboard()
                    "GitHub Center" -> showGitHub()
                    "Terminal" -> showTerminal()
                    "Code Editor" -> showEditor()
                    "File Manager" -> showFiles()
                    "Build Center" -> showBuild()
                    else -> showSettings()
                }
            })
        }
        nav.addView(label("ALTER CORE  •  v1.0", 10, muted, false).apply {
            setPadding(0, dp(24), 0, 0)
        })
        navScroll.addView(nav)
        root.addView(navScroll, LinearLayout.LayoutParams(dp(154), -1))

        val main = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(dp(18), dp(20), dp(18), dp(16))
        }
        pageTitle = label("Dashboard", 23, white, true)
        main.addView(pageTitle)
        main.addView(label("YOUR ENVIRONMENT. YOUR RULES.", 10, purple, false).apply {
            setPadding(0, dp(5), 0, dp(18))
        })

        val bodyScroll = ScrollView(this).apply { isFillViewport = true }
        content = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
        }
        bodyScroll.addView(content)
        main.addView(bodyScroll, LinearLayout.LayoutParams(-1, 0, 1f))
        root.addView(main, LinearLayout.LayoutParams(0, -1, 1f))
        return root
    }

    private fun showDashboard() {
        pageTitle.text = "Dashboard"
        content.removeAllViews()
        content.addView(sectionCard("SYSTEM STATUS", "●  ALTER CORE ONLINE", green))
        content.addView(sectionCard("WORKSPACE", "Your development workspace is ready.", white))
        content.addView(sectionCard("GITHUB", "Connect a GitHub account to manage repositories, commits and Actions.", purple))
        content.addView(sectionCard("TERMINAL", "Terminal interface is prepared. Command execution engine is not connected yet.", green))
        content.addView(sectionCard("NEXT STEP", "Open GitHub Center or Terminal from the sidebar.", white))
    }

    private fun showGitHub() {
        pageTitle.text = "GitHub Center"
        content.removeAllViews()
        content.addView(sectionCard("ACCOUNT", "Not connected", muted))
        content.addView(sectionCard("REPOSITORIES", "Your repositories will appear here after GitHub authentication is implemented.", white))
        content.addView(sectionCard("GIT CONTROL", "Planned actions: status • add • commit • pull • push • branches", purple))
        content.addView(sectionCard("ACTIONS", "Workflow runs and APK artifacts will be displayed here in a later integration step.", green))
        content.addView(note("Security: GitHub tokens must never be hardcoded into the app or committed to the repository."))
    }

    private fun showTerminal() {
        pageTitle.text = "Terminal"
        content.removeAllViews()
        content.addView(sectionCard("ALTER TERMINAL", "Terminal UI preview • execution engine not connected", green))
        val output = label("ALTER TERMINAL v1.0\\nEnvironment initialized.\\nReady for terminal engine.", 13, green, false)
        output.typeface = Typeface.MONOSPACE
        output.setPadding(dp(12), dp(16), dp(12), dp(16))
        output.setBackgroundColor(card)
        content.addView(output, matchWrap())
        val input = EditText(this).apply {
            hint = "Enter command..."
            setHintTextColor(muted)
            setTextColor(white)
            textSize = 14f
            isSingleLine = true
            setPadding(dp(12), 0, dp(12), 0)
            setBackgroundColor(card)
        }
        content.addView(input, LinearLayout.LayoutParams(-1, dp(48)).apply { topMargin = dp(12) })
        content.addView(actionButton("SEND") {
            val command = input.text.toString().trim()
            if (command.isNotEmpty()) {
                output.append("\\n\\n> $command\\nALTER: execution engine is not connected yet.")
                input.text.clear()
            }
        })
    }

    private fun showEditor() {
        pageTitle.text = "Code Editor"
        content.removeAllViews()
        content.addView(sectionCard("EDITOR", "The editor workspace will open files from your project directory.", purple))
        content.addView(sectionCard("FEATURES", "Syntax highlighting • tabs • search • save • Git change indicators", white))
        content.addView(note("The current build provides the ALTER CORE navigation shell. File editing is the next implementation stage."))
    }

    private fun showFiles() {
        pageTitle.text = "File Manager"
        content.removeAllViews()
        content.addView(sectionCard("PROJECT FILES", "A project file browser will be connected to Android's permitted app storage.", purple))
        content.addView(sectionCard("OPERATIONS", "Browse • create • rename • copy • move • delete", white))
    }

    private fun showBuild() {
        pageTitle.text = "Build Center"
        content.removeAllViews()
        content.addView(sectionCard("GITHUB ACTIONS", "Build status and workflow logs will be loaded after GitHub API integration.", green))
        content.addView(sectionCard("ARTIFACTS", "Download APK build artifacts from completed workflow runs.", white))
        content.addView(note("Your existing GitHub Actions workflow remains responsible for building the APK in the cloud."))
    }

    private fun showSettings() {
        pageTitle.text = "Settings"
        content.removeAllViews()
        content.addView(sectionCard("APPEARANCE", "Cyber Purple • Dark interface • Sidebar navigation", purple))
        content.addView(sectionCard("ABOUT", "ALTER Core v1.0\\nPackage: com.ivangames.alter", white))
        content.addView(sectionCard("SECURITY", "Credentials must be stored securely. Never place signing passwords or access tokens in source code.", green))
    }

    private fun sectionCard(title: String, description: String, accent: Int): View {
        val box = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(dp(15), dp(14), dp(15), dp(14))
            setBackgroundColor(card)
        }
        box.addView(label(title, 11, accent, true))
        box.addView(label(description, 14, white, false).apply {
            setPadding(0, dp(9), 0, 0)
        })
        val params = matchWrap().apply { bottomMargin = dp(12) }
        return box.also { it.layoutParams = params }
    }

    private fun note(text: String): View =
        label(text, 12, muted, false).apply {
            setPadding(dp(4), dp(8), dp(4), dp(8))
        }

    private fun navButton(text: String, click: () -> Unit): View =
        Button(this).apply {
            this.text = text
            textSize = 11f
            isAllCaps = false
            gravity = Gravity.START or Gravity.CENTER_VERTICAL
            setTextColor(white)
            backgroundTintList = android.content.res.ColorStateList.valueOf(sidebar)
            setPadding(dp(5), 0, 0, 0)
            setOnClickListener { click() }
        }

    private fun actionButton(text: String, click: () -> Unit): View =
        Button(this).apply {
            this.text = text
            isAllCaps = false
            setTextColor(white)
            backgroundTintList = android.content.res.ColorStateList.valueOf(purple)
            setOnClickListener { click() }
        }

    private fun label(text: String, size: Int, color: Int, bold: Boolean): TextView =
        TextView(this).apply {
            this.text = text
            textSize = size.toFloat()
            setTextColor(color)
            if (bold) setTypeface(typeface, Typeface.BOLD)
        }

    private fun matchWrap() = LinearLayout.LayoutParams(-1, -2)
    private fun dp(value: Int): Int = (value * resources.displayMetrics.density).toInt()
}
