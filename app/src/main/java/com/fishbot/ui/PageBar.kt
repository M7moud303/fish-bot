package com.fishbot.ui

import android.content.Context
import android.graphics.Typeface
import android.view.Gravity
import android.view.View
import android.widget.LinearLayout
import android.widget.TextView

/**
 * The one bar that ties the pages to each other.
 *
 * «لا انا عايزه ٥ صفحات تابعين لبغض»: the five pages stay exactly as they are, and this is the way
 * between them - one press to any of them from any of them, without going back to home first. It is
 * a strip of five words and the run control, standing in the door's own layer at the bottom of the
 * screen, and it is built in the shell ([HomeActivity.openOverHome]) so a page cannot be added
 * without it.
 *
 * The pages themselves are not touched: the shell hands them a shorter box (the door's backdrop
 * carries this bar's height as a bottom margin), so a page's own bottom control - the gallery's bar,
 * the event's gold pill - simply stands above this one instead of under it.
 *
 * The run control is the same judgement home's big button carries ([Gates.startButton]), at button
 * scale: its word is the state, and a press does what that word says. A gate that is shut is named
 * in the word itself («الخدمة», «الظهور», «إشعارات», «الطاقة», «الأمان») rather than promised away,
 * and the press opens the one screen that fixes it - which is the one exception he was told about.
 */
class PageBar(
    host: com.fishbot.ui.HomeActivity,
    private val current: Slot?,
    /** Home's own verdict, read fresh on every refresh so the word cannot drift from the button. */
    private val verdict: () -> Gates.StartButton,
    private val onRun: () -> Unit,
    private val onPick: (Slot) -> Unit
) : LinearLayout(host) {

    enum class Slot(val label: String) {
        HOME("الرئيسية"),
        TREE("الشجرة"),
        ROW("الحدث"),
        GALLERY("الصور"),
        LOG("السجل")
    }

    private val d = host.resources.displayMetrics.density
    private fun dp(v: Int) = (v * d).toInt()

    /** The run control: a circle wearing the state's word and the state's colour. */
    private val run = TextView(host).apply {
        gravity = Gravity.CENTER
        // The app's own caption size, not a 10sp written here: the bar was the last surface with two hand-set sizes,
        // and the circle it sits in is 44dp - a caption line fits it with room to spare.
        com.iosfeel.IosTypography.apply(this, com.iosfeel.IosTypography.Style.CAPTION)
        setTypeface(typeface, Typeface.BOLD)
        maxLines = 1
        ellipsize = android.text.TextUtils.TruncateAt.END
        background = FloatingBack.background(host)
        isClickable = true
        setOnClickListener { onRun() }
    }

    private val words = LinkedHashMap<Slot, TextView>()

    /** The system's strip at the bottom edge, as the window reports it. */
    private var insetBottom = navInset(host)

    /**
     * Told when the inset the bar measures against changes, so the door can give the page the same
     * number: the page's own bottom control is lifted by exactly this much, and two numbers here would
     * leave one of them standing in the gesture area.
     */
    var onHeight: ((Int) -> Unit)? = null

    /** The page this bar stands on, for the press that is already here. */
    fun slot(): Slot? = current

    init {
        orientation = HORIZONTAL
        gravity = Gravity.CENTER_VERTICAL
        background = FloatingBack.panel(host, RADIUS_DP)
        setPadding(dp(PageInset.DP), dp(4), dp(PageInset.DP), dp(4) + insetBottom)
        addView(run, LayoutParams(dp(RUN_DP), dp(RUN_DP)).apply { marginEnd = dp(6) })
        for (slot in Slot.values()) {
            val word = TextView(host).apply {
                text = slot.label
                gravity = Gravity.CENTER
                com.iosfeel.IosTypography.apply(this, com.iosfeel.IosTypography.Style.CAPTION)
                maxLines = 1
                ellipsize = android.text.TextUtils.TruncateAt.END
                isClickable = true
                setOnClickListener { onPick(slot) }
            }
            words[slot] = word
            // A page that does not exist yet is not a door: «الحدث» opens the last row he was in,
            // and before he has ever opened one there is nothing behind the word to open.
            if (slot == Slot.ROW && lastRow(host) == null) word.visibility = View.GONE
            addView(word, LayoutParams(0, LayoutParams.MATCH_PARENT, 1f))
        }
        refresh()
    }

    /**
     * The strip the bar stands clear of, read from the window rather than from a resource.
     *
     * `navigation_bar_height` is not a promise: under gesture navigation, in landscape, or on a build
     * whose strip is a different height, it answers 0 or the wrong number and the bar sits inside the
     * gesture area with the run control as the lowest thing on it - the press he tries first. The
     * window knows, so the window is asked.
     */
    override fun onApplyWindowInsets(insets: android.view.WindowInsets): android.view.WindowInsets {
        val bottom = if (android.os.Build.VERSION.SDK_INT >= android.os.Build.VERSION_CODES.R) {
            val bars = insets.getInsets(android.view.WindowInsets.Type.systemBars()).bottom
            val ime = insets.getInsets(android.view.WindowInsets.Type.ime()).bottom
            maxOf(bars, ime)
        } else {
            @Suppress("DEPRECATION")
            insets.systemWindowInsetBottom
        }
        if (bottom != insetBottom) {
            insetBottom = bottom
            setPadding(dp(PageInset.DP), dp(4), dp(PageInset.DP), dp(4) + bottom)
            post { onHeight?.invoke(currentHeightPx()) }
        }
        return insets
    }

    /** The bar's height as it stands, insets and all - the number the page's box is shortened by. */
    fun currentHeightPx(): Int = ((HEIGHT_DP + 8) * d).toInt() + insetBottom

    /**
     * The words and the run control, read again.
     *
     * Called when the bar is built and from home's own status pass, so a run that starts or stops
     * from any page turns this word over at the same moment home's button does.
     */
    fun refresh() {
        val now = verdict()
        run.text = wordOf(now)
        run.setTextColor(colourOf(now))
        for ((slot, word) in words) {
            val here = slot == current
            word.setTextColor(if (here) 0xFFFFFFFF.toInt() else 0x8CFFFFFF.toInt())
            word.setTypeface(word.typeface, if (here) Typeface.BOLD else Typeface.NORMAL)
        }
    }

    private fun wordOf(button: Gates.StartButton): String = when (button.opens) {
        Gates.Opens.STOP -> "إيقاف"
        Gates.Opens.TEACH -> "علّم"
        Gates.Opens.SERVICE -> "الخدمة"
        Gates.Opens.OVERLAY -> "الظهور"
        Gates.Opens.NOTIFICATIONS -> "إشعارات"
        Gates.Opens.BATTERY -> "الطاقة"
        Gates.Opens.SAFETY -> "الأمان"
        // The autopilot is a switch on this same page, not a system screen: the bar says it is the one
        // thing standing between him and a run.
        Gates.Opens.AUTOPILOT -> "الأوتوبايليت"
        // The account page, where the account is taught from the screen.
        Gates.Opens.ACCOUNT -> "الحساب"
        // The capture he paused by hand: a run started on it sees no frame at all, and the switch that undoes it is
        // on this page.
        Gates.Opens.PAUSED -> "الالتقاط"
        Gates.Opens.START -> "شغّل"
    }

    private fun colourOf(button: Gates.StartButton): Int = when (button.opens) {
        Gates.Opens.STOP -> Surface.stateColor(context, Surface.State.RUNNING)
        Gates.Opens.START, Gates.Opens.TEACH -> Surface.GOLD
        // Everything the press has to fix first is a stop, and the app's stop is its red.
        else -> Surface.stateColor(context, Surface.State.FAILURE)
    }

    companion object {
        /** The bar's own height, without the system's navigation strip under it. */
        const val HEIGHT_DP = 60
        const val RADIUS_DP = 26f
        const val RUN_DP = 44

        /**
         * How tall the bar is in pixels, insets and all.
         *
         * Public because the door has to leave this much room for it: the page is handed a shorter
         * box, which is what keeps every page's own bottom control standing above the bar instead
         * of under it, with nothing inside the page changed.
         */
        fun heightPx(context: Context): Int {
            val d = context.resources.displayMetrics.density
            return ((HEIGHT_DP + 8) * d).toInt() + navInset(context)
        }

        /** The system's own strip at the bottom edge, whatever mode it is in. */
        fun navInset(context: Context): Int {
            val id = context.resources.getIdentifier("navigation_bar_height", "dimen", "android")
            return if (id > 0) runCatching { context.resources.getDimensionPixelSize(id) }.getOrDefault(0) else 0
        }

        /**
         * The last row he was inside, which is what «الحدث» opens, or null when it is gone.
         *
         * The id is remembered when he opens a row and nothing removes it when the row is deleted, so
         * the word outlived the row it opened: a press on it landed on a page whose whole content is
         * «الحدث مش موجود», and there was no press that took the word away. Asked here, where the
         * word is drawn, rather than at every place a row can be deleted - the same rule, one home.
         */
        fun lastRow(context: Context): String? =
            context.getSharedPreferences("fishbot", Context.MODE_PRIVATE)
                .getString(key(context), null)
                ?.takeIf { it.isNotBlank() && com.fishbot.store.EventRows.exists(context, it) }

        fun rememberRow(context: Context, rowId: String) {
            context.getSharedPreferences("fishbot", Context.MODE_PRIVATE).edit()
                .putString(key(context), rowId).apply()
        }

        /**
         * The key, per account.
         *
         * The rows are per account and this id was not, so after a switch the word opened the other
         * account's row and landed on the same «الحدث مش موجود» the delete left behind. Same shape and
         * same answer as the ticks and the pick.
         */
        private fun key(context: Context): String =
            KEY_LAST_ROW + "_" + com.fishbot.store.AccountStore.active(context)

        private const val KEY_LAST_ROW = "last_row_id"
    }
}
