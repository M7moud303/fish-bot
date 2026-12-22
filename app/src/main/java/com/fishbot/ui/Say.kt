package com.fishbot.ui

import com.fishbot.capture.*
import com.fishbot.record.*
import com.fishbot.safety.*
import com.fishbot.store.*

import android.content.Context
import android.widget.Toast as Toast

/** One place for a short sentence on screen, so every failure can be said the same way. */
object Say {
    fun show(context: Context, text: String) {
        if (text.isBlank()) return
        Toast.makeText(context, text, Toast.LENGTH_LONG).show()
    }
}
