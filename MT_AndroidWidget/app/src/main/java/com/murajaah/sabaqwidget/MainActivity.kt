package com.murajaah.sabaqwidget

import android.app.Activity
import android.os.Bundle
import android.content.Intent
import android.net.Uri
import android.text.InputType
import android.widget.*
import androidx.glance.appwidget.updateAll
import kotlinx.coroutines.MainScope
import kotlinx.coroutines.launch
import kotlinx.coroutines.cancel

class MainActivity:Activity() {
    private val scope=MainScope()
    override fun onCreate(savedInstanceState:Bundle?) {
        super.onCreate(savedInstanceState)
        val content=LinearLayout(this).apply { orientation=LinearLayout.VERTICAL; setPadding(32,32,32,32) }
        val info=TextView(this).apply { text="Sabaq Widget\nEnter the private read-only widget token configured on your tracker server, then add the widget from your home screen. The token is not your login PIN." }
        val token=EditText(this).apply { hint="64-character widget token"; inputType=InputType.TYPE_CLASS_TEXT or InputType.TYPE_TEXT_VARIATION_PASSWORD; importantForAutofill=android.view.View.IMPORTANT_FOR_AUTOFILL_NO }
        val messages=TextView(this)
        fun btn(label:String,action:()->Unit)=Button(this).apply { text=label;setOnClickListener { action() } }
        content.addView(info);content.addView(token);content.addView(messages)
        content.addView(btn("Save and refresh") {
            try {
                Settings.save(this,token.text.toString().trim());token.text.clear()
                messages.text="Configured. Add the Sabaq Widget to your home screen."
                scope.launch { SabaqWidget().updateAll(this@MainActivity) }
                RefreshWorker.schedule(this);RefreshWorker.refresh(this)
            } catch (_:Exception) { messages.text="Enter a valid 64-character hexadecimal token." }
        })
        content.addView(btn("Open Murajaah Tracker") { startActivity(Intent(Intent.ACTION_VIEW,Uri.parse(Settings.TRACKER))) })
        content.addView(btn("Clear token and cache") {
            Settings.clear(this);RefreshWorker.cancel(this)
            scope.launch { SabaqWidget().updateAll(this@MainActivity) }
            messages.text="Widget data cleared."
        })
        setContentView(ScrollView(this).apply { addView(content) })
    }
    override fun onDestroy() { scope.cancel();super.onDestroy() }
}

// Explicit non-exported activity lets the widget open the browser directly.
class OpenTrackerActivity:Activity() {
    override fun onCreate(savedInstanceState:Bundle?) {
        super.onCreate(savedInstanceState)
        try { startActivity(Intent(Intent.ACTION_VIEW,Uri.parse(Settings.TRACKER))) }
        catch (_:android.content.ActivityNotFoundException) { Toast.makeText(this,"No browser available",Toast.LENGTH_SHORT).show() }
        finally { finish() }
    }
}
