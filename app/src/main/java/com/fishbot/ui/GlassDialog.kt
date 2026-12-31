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
import android.widget.FrameLayout
import android.widget.ImageView
import android.widget.LinearLayout
import android.widget.ScrollView
import android.widget.TextView
import com.iosfeel.IosTypography
import com.iosfeel.IosTypography.Style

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
        IosTypography.apply(this, Style.TITLE)
        setTypeface(typeface, Typeface.BOLD)
        gravity = Gravity.START or Gravity.CENTER_VERTICAL
        layoutDirection = LinearLayout.LAYOUT_DIRECTION_RTL
    }

    private fun body(context: Context, text: String): TextView = TextView(context).apply {
        this.text = text
        setTextColor(context.getColor(dev.glasskit.R.color.secondary))
        IosTypography.apply(this, Style.CAPTION)
        setLineSpacing(dp(context, 3).toFloat(), 1f)
        layoutDirection = LinearLayout.LAYOUT_DIRECTION_RTL
    }

    private fun card(context: Context): LinearLayout = LinearLayout(context).apply {
        orientation = LinearLayout.VERTICAL
        layoutDirection = LinearLayout.LAYOUT_DIRECTION_RTL
        // The same card as every page: the same dark translucency, the same hairline edge. A dialog
        // is not a different material - it opens over the app's own field and reads as one of ours.
        background = Surface.panel(context)
        setPadding(dp(context, 20), dp(context, 20), dp(context, 20), dp(context, 16))
    }

    private fun button(context: Context, text: String, primary: Boolean): Button = Button(context).apply {
        this.text = text
        IosTypography.apply(this, Style.BODY)
        isAllCaps = false
        // One button system: the same text colour on every button. The primary action is told
        // apart by its weight in the dialog, not by a second material.
        setTextColor(context.getColor(dev.glasskit.R.color.label))
        background = Surface.button(context)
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
        val screen = context.resources.displayMetrics.widthPixels
        // The page behind, blurred and dimmed: a translucent card over live rows is what he could not
        // tell apart, so the layer under the card is the page itself with nothing readable left in it.
        val blurred = DialogField.blurred(context)
        val root = FrameLayout(context).apply {
            if (blurred != null) {
                addView(
                    ImageView(context).apply {
                        setImageBitmap(blurred)
                        scaleType = ImageView.ScaleType.FIT_XY
                        contentDescription = null
                    },
                    FrameLayout.LayoutParams(
                        ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT
                    )
                )
            } else {
                // No page to blur yet: a heavy scrim, so the rows behind still cannot be read.
                setBackgroundColor(0xE6000000.toInt())
            }
            addView(
                content,
                FrameLayout.LayoutParams(
                    (screen * 0.88f).toInt(), ViewGroup.LayoutParams.WRAP_CONTENT
                ).apply { gravity = Gravity.CENTER }
            )
        }
        dialog.setContentView(root)
        dialog.window?.apply {
            setBackgroundDrawable(ColorDrawable(Color.TRANSPARENT))
            setLayout(
                WindowManager.LayoutParams.MATCH_PARENT,
                WindowManager.LayoutParams.MATCH_PARENT
            )
        }
        // A delete or a pick that finishes after the page closed threw BadToken here. A dialog on a
        // dead activity is never what he wants, so it is simply not shown.
        val host = context as? android.app.Activity
        if (host != null && (host.isFinishing || host.isDestroyed)) return dialog
        runCatching { dialog.show() }
        // The card arrives from 0.96 with a fade, the spec's entry, instead of popping.
        Motion.scaleIn(content)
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

    /**
     * A list of choices. Returns when the dialog is dismissed.
     *
     * [focusIndex] is the item to bring into view when the list is longer than its window: the hour he is on now,
     * instead of a scroll hunt. -1 leaves the list at the top, and a list short enough to fit does not scroll at all.
     */
    fun menu(
        context: Context,
        heading: String,
        items: List<String>,
        focusIndex: Int = -1,
        onPick: (Int) -> Unit
    ) {
        val content = card(context)
        content.addView(title(context, heading))
        lateinit var dialog: Dialog
        val list = LinearLayout(context).apply {
            orientation = LinearLayout.VERTICAL
            layoutDirection = LinearLayout.LAYOUT_DIRECTION_RTL
        }
        items.forEachIndexed { index, label ->
            val row = Button(context).apply {
                text = label
                IosTypography.apply(this, Style.BODY)
                isAllCaps = false
                gravity = Gravity.START or Gravity.CENTER_VERTICAL
                layoutDirection = LinearLayout.LAYOUT_DIRECTION_RTL
                setTextColor(context.getColor(dev.glasskit.R.color.label))
                background = Surface.row(context)
                minHeight = 0
                stateListAnimator = null
                setPadding(dp(context, 14), 0, dp(context, 14), 0)
            }
            list.addView(row, LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, dp(context, 50)
            ).apply { topMargin = dp(context, 8) })
            row.setOnClickListener {
                dialog.dismiss()
                onPick(index)
            }
        }
        // The list scrolls inside a ceiling, the heading and «إلغاء» stay outside it. Centred in a card with no
        // ceiling, 24 hours was a card taller than the phone: the tree clipped both ends, so the heading, the first
        // hours and the way out were all off screen with nothing to scroll. A menu of three is unchanged by this.
        val listHeight = dp(context, 58) * items.size
        val ceiling = (context.resources.displayMetrics.heightPixels * 0.6f).toInt()
        val scroll = ScrollView(context).apply {
            isVerticalScrollBarEnabled = true
            addView(list, ViewGroup.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT
            ))
        }
        content.addView(scroll, LinearLayout.LayoutParams(
            ViewGroup.LayoutParams.MATCH_PARENT,
            if (listHeight <= ceiling) ViewGroup.LayoutParams.WRAP_CONTENT else ceiling
        ))
        val cancel = button(context, "إلغاء", false)
        content.addView(row(context, cancel), LinearLayout.LayoutParams(
            ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT
        ).apply { topMargin = dp(context, 14) })
        dialog = show(context, content)
        cancel.setOnClickListener { dialog.dismiss() }
        if (listHeight > ceiling && items.isNotEmpty()) {
            // After the first layout, not before: the row's position is only known once the card has measured.
            val focus = if (focusIndex in items.indices) focusIndex else -1
            if (focus >= 0) {
                scroll.post {
                    val target = list.getChildAt(focus) ?: return@post
                    // One row of context above the ticked one, so the list reads as a list and not as a jump.
                    scroll.scrollTo(0, (target.top - dp(context, 58)).coerceAtLeast(0))
                }
            }
        }
    }

    /** A single line of text, pre-filled, with the keyboard up. */
    fun prompt(context: Context, heading: String, initial: String, onSave: (String) -> Unit) {
        val content = card(context)
        content.addView(title(context, heading))
        val input = EditText(context).apply {
            setText(initial)
            setSelection(text.length)
            IosTypography.apply(this, Style.BODY)
            setTextColor(context.getColor(dev.glasskit.R.color.label))
            setHintTextColor(context.getColor(dev.glasskit.R.color.secondary))
            inputType = InputType.TYPE_CLASS_TEXT
            background = Surface.row(context)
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

    /**
     * The same card, with the page's own view inside it: a list, a field, a log. The positive action
     * returns whether it is done - false keeps the dialog open, so validation still runs exactly as
     * it did and nothing about saving changes.
     */
    fun custom(
        context: Context,
        heading: String,
        message: String? = null,
        content: android.view.View? = null,
        positiveLabel: String? = null,
        neutralLabel: String? = null,
        onNeutral: (() -> Unit)? = null,
        onPositive: (Dialog) -> Boolean = { true }
    ): Dialog {
        val card = card(context)
        card.addView(title(context, heading))
        if (message != null) {
            card.addView(body(context, message), LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT
            ).apply { topMargin = dp(context, 10) })
        }
        if (content != null) {
            if (content.parent != null) (content.parent as? ViewGroup)?.removeView(content)
            card.addView(content, LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT
            ).apply { topMargin = dp(context, 12) })
        }
        lateinit var dialog: Dialog
        val cancel = button(context, "إلغاء", false)
        val buttons = ArrayList<Button>()
        val neutral = neutralLabel?.let { label ->
            button(context, label, false).apply { setOnClickListener { dialog.dismiss(); onNeutral?.invoke() } }
        }
        if (neutral != null) buttons.add(neutral)
        buttons.add(cancel)
        val positive = positiveLabel?.let { label ->
            button(context, label, true).apply { setOnClickListener { if (onPositive(dialog)) dialog.dismiss() } }
        }
        if (positive != null) buttons.add(positive)
        card.addView(row(context, *buttons.toTypedArray()), LinearLayout.LayoutParams(
            ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT
        ).apply { topMargin = dp(context, 16) })
        dialog = show(context, card)
        cancel.setOnClickListener { dialog.dismiss() }
        return dialog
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
