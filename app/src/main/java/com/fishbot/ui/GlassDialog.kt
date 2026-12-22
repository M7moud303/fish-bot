package com.fishbot.ui

import com.fishbot.capture.*
import com.fishbot.record.*
import com.fishbot.safety.*
import com.fishbot.store.*

import android.app.Dialog
import android.content.Context
import android.graphics.Color
import android.graphics.Typeface
import android.graphics.drawable.ColorDrawable
import android.text.InputType
import android.view.Gravity
import android.view.ViewGroup
import android.view.WindowManager
import android.widget.Button
import android.widget.EditText
import android.widget.LinearLayout
import android.widget.TextView

/**
 * Dialogs that look like the app: the same dark glass panel, the same gold title, the same pill and
 * chip buttons and the same rounded corners, instead of the system dialog that looked pasted on.
 *
 * Three shapes cover everything the app asks: a menu of choices, a one-line text prompt, and a
 * confirm that says what it costs before it does it.
 */
object GlassDialog {

    private fun dp(context: Context, value: Int): Int =
        (value * context.resources.displayMetrics.density).toInt()

    private fun title(context: Context, text: String): TextView = TextView(context).apply {
        this.text = text
        setTextColor(context.getColor(dev.glasskit.R.color.label))
        textSize = 19f
        setTypeface(typeface, Typeface.BOLD)
        gravity = Gravity.START or Gravity.CENTER_VERTICAL
        layoutDirection = LinearLayout.LAYOUT_DIRECTION_RTL
    }

    private fun body(context: Context, text: String): TextView = TextView(context).apply {
        this.text = text
        setTextColor(context.getColor(dev.glasskit.R.color.secondary))
        textSize = 13f
        setLineSpacing(dp(context, 3).toFloat(), 1f)
        layoutDirection = LinearLayout.LAYOUT_DIRECTION_RTL
    }

    private fun card(context: Context): LinearLayout = LinearLayout(context).apply {
        orientation = LinearLayout.VERTICAL
        layoutDirection = LinearLayout.LAYOUT_DIRECTION_RTL
        setBackgroundResource(dev.glasskit.R.drawable.bg_dialog)
        setPadding(dp(context, 20), dp(context, 20), dp(context, 20), dp(context, 16))
    }

    private fun button(context: Context, text: String, primary: Boolean): Button = Button(context).apply {
        this.text = text
        textSize = 14f
        isAllCaps = false
        setTextColor(
            context.getColor(
                if (primary) dev.glasskit.R.color.accent_light else dev.glasskit.R.color.secondary
            )
        )
        setBackgroundResource(
            if (primary) dev.glasskit.R.drawable.bg_pill else dev.glasskit.R.drawable.bg_chip
        )
        minWidth = 0
        minHeight = 0
        stateListAnimator = null
    }

    /**
     * A plain Dialog with a transparent window, so the only thing on screen is our own glass panel.
     * An AlertDialog would bring the system's own panel and its own theme with it, which is exactly
     * the pasted-on look he circled.
     */
    private fun show(context: Context, content: LinearLayout): Dialog {
        val dialog = Dialog(context)
        dialog.requestWindowFeature(android.view.Window.FEATURE_NO_TITLE)
        dialog.setContentView(content)
        dialog.window?.apply {
            setBackgroundDrawable(ColorDrawable(Color.TRANSPARENT))
            addFlags(WindowManager.LayoutParams.FLAG_DIM_BEHIND)
            setDimAmount(0.62f)
            setLayout(
                (context.resources.displayMetrics.widthPixels * 0.88f).toInt(),
                WindowManager.LayoutParams.WRAP_CONTENT
            )
        }
        dialog.show()
        return dialog
    }

    private fun row(context: Context, vararg views: Button): LinearLayout =
        LinearLayout(context).apply {
            orientation = LinearLayout.HORIZONTAL
            layoutDirection = LinearLayout.LAYOUT_DIRECTION_RTL
            gravity = Gravity.END
            for (view in views) {
                val params = LinearLayout.LayoutParams(0, dp(context, 46), 1f)
                params.marginStart = dp(context, 8)
                addView(view, params)
            }
        }

    /** A list of choices. Returns when the dialog is dismissed. */
    fun menu(context: Context, heading: String, items: List<String>, onPick: (Int) -> Unit) {
        val content = card(context)
        content.addView(title(context, heading))
        lateinit var dialog: Dialog
        items.forEachIndexed { index, label ->
            val row = Button(context).apply {
                text = label
                textSize = 14f
                isAllCaps = false
                gravity = Gravity.START or Gravity.CENTER_VERTICAL
                layoutDirection = LinearLayout.LAYOUT_DIRECTION_RTL
                setTextColor(context.getColor(dev.glasskit.R.color.label))
                setBackgroundResource(dev.glasskit.R.drawable.bg_row_soft)
                minHeight = 0
                stateListAnimator = null
                setPadding(dp(context, 14), 0, dp(context, 14), 0)
            }
            content.addView(row, LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, dp(context, 50)
            ).apply { topMargin = dp(context, 8) })
            row.setOnClickListener {
                dialog.dismiss()
                onPick(index)
            }
        }
        val cancel = button(context, "إلغاء", false)
        content.addView(row(context, cancel), LinearLayout.LayoutParams(
            ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT
        ).apply { topMargin = dp(context, 14) })
        dialog = show(context, content)
        cancel.setOnClickListener { dialog.dismiss() }
    }

    /** A single line of text, pre-filled, with the keyboard up. */
    fun prompt(context: Context, heading: String, initial: String, onSave: (String) -> Unit) {
        val content = card(context)
        content.addView(title(context, heading))
        val input = EditText(context).apply {
            setText(initial)
            setSelection(text.length)
            textSize = 15f
            setTextColor(context.getColor(dev.glasskit.R.color.label))
            setHintTextColor(context.getColor(dev.glasskit.R.color.secondary))
            inputType = InputType.TYPE_CLASS_TEXT
            setBackgroundResource(dev.glasskit.R.drawable.bg_row)
            setPadding(dp(context, 14), dp(context, 12), dp(context, 14), dp(context, 12))
            layoutDirection = LinearLayout.LAYOUT_DIRECTION_RTL
        }
        content.addView(input, LinearLayout.LayoutParams(
            ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT
        ).apply { topMargin = dp(context, 14) })
        val save = button(context, "احفظ", true)
        val cancel = button(context, "إلغاء", false)
        content.addView(row(context, cancel, save), LinearLayout.LayoutParams(
            ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT
        ).apply { topMargin = dp(context, 16) })
        val dialog = show(context, content)
        save.setOnClickListener {
            dialog.dismiss()
            onSave(input.text.toString())
        }
        cancel.setOnClickListener { dialog.dismiss() }
        input.requestFocus()
    }

    /** A confirm that states the cost first. */
    fun confirm(
        context: Context,
        heading: String,
        message: String,
        confirmLabel: String,
        onConfirm: () -> Unit
    ) {
        val content = card(context)
        content.addView(title(context, heading))
        content.addView(body(context, message), LinearLayout.LayoutParams(
            ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT
        ).apply { topMargin = dp(context, 10) })
        val ok = button(context, confirmLabel, true)
        val cancel = button(context, "إلغاء", false)
        content.addView(row(context, cancel, ok), LinearLayout.LayoutParams(
            ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT
        ).apply { topMargin = dp(context, 18) })
        val dialog = show(context, content)
        ok.setOnClickListener {
            dialog.dismiss()
            onConfirm()
        }
        cancel.setOnClickListener { dialog.dismiss() }
    }
}
