package com.ivangames.alter

import android.os.Bundle
import android.widget.Button
import android.widget.EditText
import android.widget.TextView
import androidx.appcompat.app.AppCompatActivity

class MainActivity : AppCompatActivity() {

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setContentView(R.layout.activity_main)

        val output = findViewById<TextView>(R.id.terminalOutput)
        val input = findViewById<EditText>(R.id.commandInput)
        val button = findViewById<Button>(R.id.runButton)

        button.setOnClickListener {
            val command = input.text.toString().trim()

            if (command.isNotEmpty()) {
                output.append("\n\n> $command")
                output.append("\nALTER: Terminal interface ready.")
                input.text.clear()
            }
        }
    }
}
