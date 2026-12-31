package com.fishbot.ui

import com.fishbot.R
import com.fishbot.capture.*
import com.fishbot.record.*
import com.fishbot.safety.*
import com.fishbot.store.*

import android.app.Activity
import android.app.AlertDialog
import android.content.Intent
import android.graphics.Typeface
import android.os.Bundle
import android.view.Gravity
import android.view.ViewGroup
import android.widget.Button
import android.widget.ImageView
import android.widget.LinearLayout
import android.widget.ScrollView
import android.widget.TextView
import com.iosfeel.IosTypography
import com.iosfeel.IosTypography.Style
import org.json.JSONObject
import java.io.File

/**
 * Where everything the bot has stored can be walked: accounts, then the events of one account,
 * then one event's own image, steps and history. Browsing only; nothing here changes a run.
 */
class BrowsePage(private val host: PageHost, private val args: Intent?) :
    android.widget.FrameLayout(host.activity), DeckPage {


    /**
     * The rows this page last loaded, for the one place a callback has to answer a name question
     * synchronously. A store read there runs the store's migration pass on the main thread on the
     * first use after install.
     */
    private var rowsInHand: List<com.fishbot.store.EventRow> = emptyList()

    /** Whether rowsInHand has been read once, and whether a read is in flight. */
    private var rowsLoaded = false
    private var rowsLoading = false

    /**
     * Whether the read that set [rowsLoaded] failed.
     *
     * Three states, not two: a fresh install has no rows, a page that has not read them says so, and a read that
     * threw is neither. Collapsing the throw into an empty list told him he had taught nothing while his rows were
     * on disk, and [rowsLoaded] being true meant the page never asked again while it was open - so he re-taught rows
     * that were still there. CaptureService already treats the same call as one that fails and stops the run with
     * «المسارات المتعلمة مش مقروءة».
     */
    private var rowsFailed = false

    /** The account the last rows read was for, so a page without one in hand can still load. */
    private var rowsAccountId: String = ""

    /**
     * Reads the rows on a worker, then rebuilds the page once.
     *
     * Both pages that list rows used to read the store while the page was being built, on the UI
     * thread: EventRows.list opens with the store's migration pass and then reads every row file and
     * its failure streak, so the first paint after install paid all of it. A page that has not read
     * them yet says so and comes back when the read lands.
     */
    private fun ensureRows(accountId: String, then: () -> Unit) {
        // A page that draws the picture list runs before the mode catalogue and has no account in
        // hand: the active one is what it would have read anyway.
        val id = accountId.ifBlank {
            runCatching { com.fishbot.store.AccountStore.active(context) }.getOrDefault("")
        }
        rowsAccountId = id
        if (rowsLoaded || rowsLoading) return
        rowsLoading = true
        Thread {
            // The Result, not its value: a read that throws is "I could not read it", which is not "he has none".
            val read = runCatching { com.fishbot.store.EventRows.list(context, id) }
            post {
                rowsLoading = false
                // Loaded either way, so a failing read does not retry in a loop while the page is open.
                rowsLoaded = true
                rowsFailed = read.isFailure
                rowsInHand = read.getOrDefault(emptyList())
                then()
            }
        }.start()
    }

    private lateinit var root: LinearLayout
    private var backCircle: android.view.View? = null
    /**
     * The page this one covers: the surface blurs it. It is set after the page is built, when the
     * deck knows which page sits underneath, so the surface is told about it here.
     */
    var blurSource: android.view.View? = null
        set(value) {
            field = value
            surface?.source = value
            surface?.post { surface?.refresh(host.activity) }
        }

    /**
     * Whether this page brings its own surface, its own field and its own way back.
     *
     * True in a window of its own, where the page is the whole screen. False on the door over home,
     * where the shell already provides all three: the glass is the door's surface, home is what stands
     * behind it, and the shell's button is the way back. A page that brought its own would paint its
     * no-capture field over the door's glass - standing on its own surface instead of on home, which is
     * the whole point of opening it on the door - and hang a second chevron in the same corner as the
     * shell's.
     */
    var ownSurface: Boolean = true

    private var surface: com.fishbot.ui.BlurPageSurface? = null
    private var contentScroll: android.view.View? = null

    /**
     * Nothing in this page scrolls sideways, so every horizontal drag across it is the deck's, at
     * any scroll position. If the tree ever grows a sideways strip, this is where it says so.
     */
    override fun ownsHorizontalGesture(): Boolean = false
    // The four things that make up "a start is in flight" are not fields of this view: see the PENDING_*
    // fields in the companion.

    /** Set while the page is on its way out, so one back press is one page move. */
    private var closing = false

    /** The row's own stamp when this page last drew it, so a return can tell a changed row from a still one. */
    private var shownRowStamp = -1L

    /** How many teaches had saved when this page last drew, so a save is what redraws it. */
    private var shownSaves = AutoRecord.teachSaves

    // The deck owns the horizontal gesture on this page: it is one of its slots now, so the drag
    // that brings the page in is the same drag that takes it back out. A detector here would be a
    // second owner of the same finger.

    /** Removes this page's back callback when the page goes away. */
    private var backUnregister: (() -> Unit)? = null

    /**
     * Where the window wants this page's name drawn, when the window wears a band.
     *
     * «دا طبقه علي الاربع صفحات»: the name belongs on the frosted bar with the way back, not in the
     * list where it scrolls away under the thumb. The page hands the words over and adds nothing of
     * its own, because a page that drew both put two names on one screen - which is how this window
     * came to look like a different app from the rest.
     */
    var bandTitle: ((String) -> Unit)? = null

    /** The list the page scrolls in, so the window's band can photograph and follow it. */
    fun scrollView(): android.view.View? = contentScroll

    /**
     * Draws the page again when the window comes back, if what it shows has changed.
     *
     * A teach ends out in the game, with this page behind it: the save lands while the page is stopped
     * and the confirmation is a toast over the game. Nothing redrew the page on the way back, so the
     * row he had just taught still read «مفيش مسار لسه — علّمه مرة واحدة», with the button that starts a
     * teach and no «شغّل المسار» at all - and pressing that button again taught the path a second time
     * over the one he had just made.
     *
     * The row's own updatedAt is what every save writes, so a return with nothing taught leaves the
     * page exactly where he left it instead of rebuilding it under his thumb and losing the scroll.
     */
    fun refreshOnReturn() {
        if (!::root.isInitialized) return
        // A save since the last draw redraws this page whatever level it is on. The gate below only ever
        // covered the row page, and the tree - the page that stays open through a teach - is the one he
        // comes back to reading «مفيش مسار لسه» with the button still saying «علّم».
        if (AutoRecord.teachSaves != shownSaves) {
            shownSaves = AutoRecord.teachSaves
            render()
            return
        }
        if ((args?.getStringExtra(EXTRA_LEVEL) ?: LEVEL_TREE) != LEVEL_ROW) return
        val rowId = args?.getStringExtra(EXTRA_MODE).orEmpty()
        if (rowId.isBlank()) return
        val accountId = args?.getStringExtra(EXTRA_ACCOUNT) ?: AccountStore.active(context)
        val stamp = runCatching {
            EventRows.get(context, rowId, accountId)?.updatedAt ?: -1L
        }.getOrDefault(-1L)
        if (stamp != shownRowStamp) render()
    }

    fun attach() {
        backUnregister = Back.install(host.activity) { closePage() }
        val scroll = ScrollView(context)
        root = LinearLayout(context).apply {
            orientation = LinearLayout.VERTICAL
            // Under the fog when the window wears one: the page's first line starts inside the
            // band, so the ramp has the page under it and the fog can be seen. The scroll's own
            // inset already covers the status bar, so the band's height is taken off it rather than
            // added to it.
            // EdgeToEdge has already padded this page by the status strip plus its own 12dp, so
            // the inset is not taken off here - it was, and the strip ended up counted twice.
            val top = if (bandTitle != null) {
                (dp(com.fishbot.ui.PageBands.CONTENT_TOP_DP -
                    com.fishbot.ui.EdgeToEdge.CONTENT_TOP_DP)).coerceAtLeast(dp(28))
            } else dp(28)
            // The list has to scroll clear of the foot fog: the fog's own height, the navigation
            // inset it sits on, and 12dp of air. A permanent fog over the last row is the same
            // mistake as content starting inside the title band.
            // The fog's own height plus the inset it sits on plus 12dp of air: the last row can
            // always be scrolled clear of the edge and read.
            val navInset = rootWindowInsets?.systemWindowInsets?.bottom ?: 0
            setPadding(
                dp(16), top, dp(16),
                com.fishbot.ui.PageBands.footEdgePx(context, navInset) + navInset + dp(12)
            )
        }
        scroll.addView(root)
        addView(scroll, android.widget.FrameLayout.LayoutParams(
            android.view.ViewGroup.LayoutParams.MATCH_PARENT,
            android.view.ViewGroup.LayoutParams.MATCH_PARENT
        ))
        // No page transition: the deck is the transition.
        // The field and its glows go on after the page is set: the glows are a view inside the page
        // container, and a page that installs them before it sets its own content lands on top of them.
        // On the door this would replace home's own content background with the app field, and the
        // page would be standing on the field rather than on home.
        if (ownSurface) AppBackdrop.install(host.activity)
        // No fog at the top when the window wears the band: the band is the top edge now, and two
        // darknesses over the same pixels read as a black bar.
        // One fog per edge: the window already adds the 88dp foot band, so the extra edge fog here
        // was a second slab over the same pixels - which is what read as half the screen.
        EdgeToEdge.setup(host.activity, scroll, topBand = bandTitle == null, bottomBand = false)
        Surface.applyTo(context, root)
        // The page's own surface: a real blur of the page behind it, under everything else.
        contentScroll = scroll
        // The page's own surface, only where the page is the whole screen. On the door the shell's
        // glass is already under everything, and a second one here would cover it.
        if (ownSurface) {
            val surface = com.fishbot.ui.BlurPageSurface(context).apply { source = blurSource }
            this.surface = surface
            addView(surface, 0, LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT
            ))
            surface.post { surface.refresh(host.activity) }
            scroll.viewTreeObserver.addOnScrollChangedListener { surface.refresh(host.activity) }
            // And its own way back: the door hangs one on the same corner.
            installBackCircle(scroll)
        }
        // No horizontal swipe: a window is pulled down, and the pull lives on the window
        // (SheetDrag), not on the page. This detector was never fed by anything anyway.
        render()
    }

    /**
     * This page's own build, timed: the number on the page is the last real build, and this is the
     * one that renders what he sees on the tree.
     */
    private fun render() {
        val buildAt = System.nanoTime()
        renderBody()
        PageTrace.built(levelOf(), (System.nanoTime() - buildAt) / 1_000_000L)
    }

    /** The level this page was asked for, which is the name its build is timed and said under. */
    private fun levelOf(): String = args?.getStringExtra(EXTRA_LEVEL) ?: LEVEL_TREE

    private fun renderBody() {
        root.removeAllViews()
        // The level asked for, as asked for. There is no accounts page any more: the browse page opens
        // straight on the events of the one account, and the level that used to be redirected here was
        // a constant nothing could reach a screen with.
        val level = args?.getStringExtra(EXTRA_LEVEL) ?: LEVEL_TREE
        // One way back per page: the top level goes home, every deeper page names the level above it.
        // The bubble floats over the bottom of the screen, so a page never ends under it.
        // The column starts below the floating back circle, so the first line of the page is
        // never under it.
        // The column's top comes from the same number attach() uses, so the two cannot drift apart:
        // where the fog wants the first row, less the 12dp EdgeToEdge has already added, and never
        // so high that the first line runs under the way back.
        val topPad = dp(com.fishbot.ui.PageBands.CONTENT_TOP_DP -
            com.fishbot.ui.EdgeToEdge.CONTENT_TOP_DP).coerceAtLeast(dp(28))
        root.setPadding(dp(16), topPad, dp(16), if (level == LEVEL_MODE) dp(150) else dp(40))
        // A visible way back on the page itself. The pull on the window's chrome is the other way,
        // and a gesture is never the
        // only route out of a page.
        // A small pill at the top, the same shape and size as the one on settings - not a bar
        // across the page.
        // The way back floats over the page in its own glass circle (see installBackCircle), so
        // nothing is added to the column here.
        when (level) {
            LEVEL_ACCOUNT -> renderAccount(args?.getStringExtra(EXTRA_ACCOUNT) ?: AccountStore.active(context))
            LEVEL_TREE -> renderTree()
            LEVEL_ROW -> renderRow(
                args?.getStringExtra(EXTRA_ACCOUNT) ?: AccountStore.active(context),
                args?.getStringExtra(EXTRA_MODE) ?: ""
            )
            LEVEL_MODES -> renderModes(args?.getStringExtra(EXTRA_ACCOUNT) ?: AccountStore.active(context))
            LEVEL_MODE -> renderMode(
                args?.getStringExtra(EXTRA_ACCOUNT) ?: AccountStore.active(context),
                args?.getStringExtra(EXTRA_MODE) ?: ""
            )
            LEVEL_EVENT -> renderEvent(
                args?.getStringExtra(EXTRA_ACCOUNT) ?: AccountStore.active(context),
                args?.getStringExtra(EXTRA_EVENT) ?: ""
            )
            else -> renderAccounts()
        }
        figureSweep(root)
    }

    // ---------------------------------------------------------------- level 1: accounts

    private fun renderAccounts() {
        root.addView(title("الحسابات"))
        root.addView(sub("كل حساب بيفتح أحداثه وتقدمه لوحده"))
        // A real grid: equal cells, a fixed number of columns, and as many rows as the accounts
        // need. One horizontal row with a weight per account is what squeezed twenty accounts into
        // thin overlapping bars.
        val count = AccountStore.count(context)
        val columns = 3
        val gap = dp(12)
        val cellWidth = ((resources.displayMetrics.widthPixels - dp(32) - gap * (columns - 1)) / columns)
            .coerceAtLeast(dp(72))
        val grid = LinearLayout(context).apply { orientation = LinearLayout.VERTICAL }
        root.addView(grid, LinearLayout.LayoutParams(
            ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT
        ).apply { topMargin = dp(Rows.GAP_DP) })

        var row: LinearLayout? = null
        for (number in 1..count) {
            val column = (number - 1) % columns
            if (column == 0) {
                row = LinearLayout(context).apply { orientation = LinearLayout.HORIZONTAL }
                grid.addView(row, LinearLayout.LayoutParams(
                    ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT
                ).apply { if (number > 1) topMargin = gap })
            }
            val tile = accountTile("acc$number")
            val params = LinearLayout.LayoutParams(cellWidth, dp(132))
            if (column > 0) params.marginStart = gap
            row?.addView(tile, params)
        }
        val add = Button(context)
        add.text = "+ إضافة حساب"
        IosTypography.apply(add, Style.BODY)
        add.setTextColor(context.getColor(dev.glasskit.R.color.accent_light))
        // A chip is a pill.
        add.background = Surface.pill(context)
        add.layoutParams = LinearLayout.LayoutParams(
            ViewGroup.LayoutParams.MATCH_PARENT, dp(46)
        ).apply { topMargin = dp(Rows.GAP_DP) }
        add.setOnClickListener {
            if (AccountStore.count(context) >= 20) {
                toast("الحد الأقصى 20 حساب — امسح واحد الأول")
            } else {
                AccountStore.add(context)
                render()
            }
        }
        root.addView(add)
    }

    private fun accountTile(accountId: String): android.widget.FrameLayout {
        val tile = android.widget.FrameLayout(context).apply {
            background = Surface.row(context)
            isClickable = true
        }
        val column = LinearLayout(context).apply {
            orientation = LinearLayout.VERTICAL
            gravity = Gravity.CENTER
            // Room at the top for the account's menu, so the two circles never touch.
            setPadding(dp(6), dp(34), dp(6), dp(10))
        }
        tile.addView(column, android.widget.FrameLayout.LayoutParams(
            ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT
        ))
        val identity = AccountStore.identityFile(context, accountId)
        if (identity.isFile) {
            val badge = ImageView(context)
            // Sampled to the badge it is drawn in: an identity picture is a full screen capture.
            com.fishbot.capture.FrameStore.decodePath(identity.absolutePath, dp(44))?.let { badge.setImageBitmap(it) }
            column.addView(badge, LinearLayout.LayoutParams(dp(44), dp(44)))
        } else {
            // No identity taught yet: the number in a glass circle, never a system icon.
            val number = TextView(context)
            number.text = accountId.removePrefix("acc")
            number.setTextColor(context.getColor(dev.glasskit.R.color.secondary))
            IosTypography.apply(number, Style.TITLE)
            number.setTypeface(number.typeface, Typeface.BOLD)
            number.gravity = Gravity.CENTER
            number.background = Surface.disc(context, false)
            column.addView(number, LinearLayout.LayoutParams(dp(44), dp(44)))
        }

        val label = TextView(context)
        label.text = AccountStore.label(context, accountId)
        label.setTextColor(context.getColor(dev.glasskit.R.color.label))
        IosTypography.apply(label, Style.CAPTION)
        label.setTypeface(label.typeface, Typeface.BOLD)
        label.gravity = Gravity.CENTER
        column.addView(label)

        val events = eventsOf(accountId)
        val info = TextView(context)
        // A tile that has not read its folder yet says nothing rather than «0 حدث».
        info.text = if (events == null) "…" else Counts.events(events.size)
        info.setTextColor(context.getColor(dev.glasskit.R.color.secondary))
        IosTypography.apply(info, Style.CAPTION)
        info.gravity = Gravity.CENTER
        column.addView(info)

        tile.setOnClickListener { open(LEVEL_ACCOUNT, accountId, null) }

        // The account's own menu: rename, pick its icon, or remove it. Small and in the corner, so
        // the tile itself stays one big target for opening the account.
        val menu = TextView(context).apply {
            text = "⋯"
            IosTypography.apply(this, Style.BODY)
            setTextColor(context.getColor(dev.glasskit.R.color.label))
            gravity = Gravity.CENTER
            background = Surface.disc(context, false)
            isClickable = true
            contentDescription = "خيارات الحساب"
        }
        menu.setOnClickListener { accountMenu(accountId) }
        // Inside the tile, on the same inset as everything else: nothing floats over the gap.
        // Its own corner, small, with a clear gap from the number below it.
        tile.addView(menu, android.widget.FrameLayout.LayoutParams(dp(30), dp(30)).apply {
            gravity = Gravity.TOP or Gravity.START
            marginStart = dp(8)
            topMargin = dp(8)
        })
        return tile
    }

    /** Rename, choose the icon, or delete — the only place an account can be changed. */
    private fun accountMenu(accountId: String) {
        GlassDialog.menu(
            context,
            AccountStore.label(context, accountId),
            listOf("إعادة تسمية", "اختيار صورة الحساب", "حذف الحساب")
        ) { which ->
            when (which) {
                0 -> renameAccount(accountId)
                1 -> pickIdentity(accountId)
                else -> confirmDelete(accountId)
            }
        }
    }

    private fun renameAccount(accountId: String) {
        GlassDialog.prompt(
            context,
            "اسم الحساب",
            AccountStore.label(context, accountId)
        ) { name ->
            AccountStore.setLabel(context, accountId, name)
            render()
        }
    }

    private fun pickIdentity(accountId: String) {
        pendingIdentityAccount = accountId
        val intent = Intent(Intent.ACTION_GET_CONTENT).apply { type = "image/*" }
        try {
            host.startForResult(intent, REQUEST_IDENTITY)
        } catch (e: Exception) {
            toast("مفيش تطبيق صور متاح")
        }
    }

    private fun confirmDelete(accountId: String) {
        val label = AccountStore.label(context, accountId)
        GlassDialog.confirm(
            context,
            "حذف $label؟",
            "هيتشال معاه كل أحداثه وصوره وتقدمه. مش هينفع ترجع بعد كده.",
            "احذف"
        ) {
            AccountStore.remove(context, accountId)
            toast("$label اتشال")
            render()
        }
    }

    /**
     * Starts a teach and says where to go - or says why it did not start.
     *
     * The page used to say «افتح اللعبة…» whatever had happened. With the accessibility service off the
     * recorder returns in silence, so he opened the game, pressed the whole path, and came back to
     * nothing: the line telling him to go was the app's only word about a session that never began.
     *
     * Three answers, and they are different problems: a session already running, a session that
     * started, and a service that is off. Only the middle one gets the instruction.
     */
    /**
     * The bubble's own stop word, read from the one resource the row that ends a teach is built from.
     *
     * Six sentences told him to «اقف من الفقاعة» and the bubble has no such row. The first correction
     * pointed them at «إيقاف مؤقت», and that was wrong: pause only stops the capture for a while and the
     * recorder stays armed, so a teach told to pause never ends and never saves. The row that ends it is
     * «خلصت — اقفل الالتقاط» (BubbleService.kt:649 -> stopService -> onDestroy -> AutoRecord.stopAndSave),
     * and its string is the one every sentence takes its words from now.
     */
    private val stopWord: String get() = context.getString(R.string.bubble_stop)

    /**
     * The same answer as [stopWord], plus where it is: the bubble when it is actually on the screen,
     * the notification when it is not.
     *
     * The word was fixed and the place was not. Five sentences kept saying «من الفقاعة» while the
     * bubble's switch was off, which is the state a fresh install is in - so the sentence named a
     * control he does not have, and the one he does have carries a different word.
     */
    private val stopPhrase: String
        get() = TeachWords.stopPhrase(
            com.fishbot.capture.BubbleControl.onScreen(context),
            stopWord,
            context.getString(R.string.notice_stop_action)
        )

    /**
     * One teach press, and the four ways it can end, read from the facts rather than inferred.
     *
     * A start with no capture running arms the consent request and bounces home with
     * EXTRA_START_CAPTURE, so the recorder is still inactive when this returns - and the old code read
     * that as a closed accessibility service, said so, and opened the settings screen over a consent
     * dialog that was on its way. It happens on every second teach: a teach ends by stopping the capture,
     * and capture stays off until the badge starts it.
     */
    private fun teach(where: String, start: () -> Unit) {
        // The gates first, exactly as a run's own start asks them on this page: a gate that refuses has
        // its own sentence and opens its own screen, and the consent this press was about to arm is one
        // the system is never asked for. Without this the page said «وافق على إذن الالتقاط» over that
        // refusal, about a dialog that does not exist - and the request it left armed was still there
        // for the next consent he answered.
        if (!host.startAllowed()) return
        val wasRunning = EventRecorder.active
        start()
        when (
            TeachStartVerdict.of(
                wasRunning = wasRunning,
                active = EventRecorder.active,
                awaitingConsent = AutoRecord.awaitingConsent,
                serviceUp = FishAccessibilityService.instance != null,
                startRefused = AutoRecord.startRefused,
                runLive = AutoRecord.startRefusedLive
            )
        ) {
            TeachStartVerdict.Verdict.STARTED -> toast(where)
            TeachStartVerdict.Verdict.RUNNING ->
                Say.refuse(context, "فيه تعليم شغال بالفعل — $stopPhrase الأول")
            // A run is live, so this press started nothing and the run it interrupted is the thing to
            // fix. stopPhrase is the same word the rest of the page uses for where its stop is.
            TeachStartVerdict.Verdict.RUN_LIVE ->
                Say.refuse(context, "فيه تشغيل شغال دلوقتي — $stopPhrase الأول وبعدين علّم")
            // The bounce already carries the request, and the gate it meets has its own sentence. Opening
            // anything here is what put the settings screen over the consent dialog.
            TeachStartVerdict.Verdict.WAITING_FOR_CONSENT ->
                Say.show(context, "وافق على إذن الالتقاط والتسجيل يبدأ")
            TeachStartVerdict.Verdict.NO_SERVICE -> {
                Say.refuse(context, "التعليم مبدأش — خدمة Accessibility مقفولة. شغّلها وارجع")
                (context as? Activity)?.askForAccessibility()
            }
            // The service is up and the recorder still refused: on his phone that is a teach needing
            // pictures on Android 8, 9 or 10, where the screenshot this service records from does not
            // exist. The accessibility sentence would send him to fix something that is not wrong, and
            // "recording" would be a lie about a session that records nothing.
            TeachStartVerdict.Verdict.REFUSED ->
                Say.refuse(context, "مش هيتسجل — الصور محتاجة أندرويد ١١ أو أحدث")
        }
    }

    private fun toast(text: String) {
        android.widget.Toast.makeText(context, text, android.widget.Toast.LENGTH_SHORT).show()
    }

    fun onResult(requestCode: Int, resultCode: Int, data: Intent?) {
        // The host's own onActivityResult calls this method; nothing to chain to here.
        if (requestCode == REQUEST_PROJECTION) {
            val mode = pendingMode
            pendingMode = null
            if (resultCode != android.app.Activity.RESULT_OK || data == null || mode == null) {
                // Cleared with the consent: a cancelled row start left the flag set, so the next
                // granted start - a mode - was taken as a row start and asked ModeRun for a row
                // that is really a mode id. The mode never started and the session sat idle.
                pendingIsRow = false
                // And the target AutoRecord armed when the row was picked. It was left set here, and
                // one stale target answers hasTarget() = true, so the next start the game triggers was
                // not read as automatic, the bubble header and the recording toast named the row he
                // had cancelled, and a tap in that session was attributed to the abandoned teach's
                // step. The save path clears it; this path had nothing.
                com.fishbot.record.AutoRecord.cancelModeRecord()
                toast("من غير إذن التقاط الشاشة مفيش مسار بيتشغل")
                return
            }
            val i = Intent(context, CaptureService::class.java)
            i.putExtra("code", resultCode)
            i.putExtra("data", data)
            // Started for this run alone: it stops itself when the run ends.
            i.putExtra("forMode", true)
            // Armed BEFORE the service starts, not after: the first frame can arrive before the arming,
            // and a session that finds no request runs with the autopilot off and presses nothing - the
            // silent press this path was fixed for. Read once and cleared here: the flag was set when he
            // started a row by hand and cleared nowhere, so the next start of any kind - a mode, not a
            // row - was taken as a row start.
            val forRow = pendingIsRow
            pendingIsRow = false
            if (forRow) ModeRun.requestRow(mode) else ModeRun.request(mode)
            if (runCatching { context.startForegroundService(i) }.isFailure) {
                // Nothing is running, so nothing may stay armed: a request left here was picked up by the
                // next session of any kind - even one the game started by itself - which then played the
                // row he had just given up on and did not stop when it finished.
                ModeRun.cancel()
                toast("النظام رفض تشغيل التقاط الشاشة")
                return
            }
            host.closePage()
            return
        }
        if (requestCode == REQUEST_IDENTITY_CAPTURE) {
            val account = pendingIdentityTeach
            if (resultCode != android.app.Activity.RESULT_OK || data == null || account == null) {
                pendingIdentityTeach = null
                toast("من غير إذن التقاط الشاشة مش هينفع أعلّم الحساب")
                return
            }
            val i = Intent(context, CaptureService::class.java)
            i.putExtra("code", resultCode)
            i.putExtra("data", data)
            // Started for this teach alone: it stops itself when the teach ends. Its own extra, because
            // nothing in a mode run consumes the aim for a teach: the teach ends on one press, in the
            // accessibility service, and that is where the session has to end too.
            i.putExtra("forMode", true)
            i.putExtra("forIdentity", true)
            if (runCatching { context.startForegroundService(i) }.isFailure) {
                pendingIdentityTeach = null
                toast("النظام رفض تشغيل التقاط الشاشة")
                return
            }
            waitForIdentityCapture(account, 0)
            return
        }
        if (requestCode != REQUEST_IDENTITY || resultCode != android.app.Activity.RESULT_OK) return
        val account = pendingIdentityAccount ?: return
        val uri = data?.data ?: return
        try {
            val bitmap = decodePicked(uri)
            if (bitmap == null) {
                toast("الصورة مش مقروءة")
                return
            }
            val side = minOf(bitmap.width, bitmap.height)
            val square = android.graphics.Bitmap.createBitmap(
                bitmap,
                (bitmap.width - side) / 2,
                (bitmap.height - side) / 2,
                side,
                side
            )
            // The square is a copy unless the picture was already square, and the picker's picture is
            // tens of megabytes: both intermediates go as soon as the 256 the identity is stored at is
            // made. The old code kept all three until the collector got to them.
            if (square !== bitmap) bitmap.recycle()
            val scaled = android.graphics.Bitmap.createScaledBitmap(square, 256, 256, true)
            if (scaled !== square) square.recycle()
            val out = java.io.ByteArrayOutputStream()
            scaled.compress(android.graphics.Bitmap.CompressFormat.PNG, 100, out)
            scaled.recycle()
            if (AccountStore.saveIdentity(context, account, out)) {
                toast("الصورة اتحفظت للعرض بس — الحساب بيتعرف لما تعلّمه من الشاشة")
            } else {
                toast("مش قادر أحفظ الصورة")
            }
            render()
        } catch (e: Exception) {
            toast("الصورة مش مقروءة")
        }
    }

    // ---------------------------------------------------------------- level 2: one account

    /**
     * The picture he picked, decoded small enough to work on.
     *
     * The picker decoded whatever he chose at full size: a phone photo is 4000x3000, which is 48 MB of
     * ARGB in one allocation, and a newer one is several times that - on the thread that draws the page,
     * and twice more for the square and the scaled copy. The app already reads its own frames this way
     * (Frames.kt:176 asks for the bounds, then decodes at a sample); the picker did not, so the one
     * decode of a picture the app did not write was the one that could not fit. What comes out is the
     * smallest power-of-two sample that still leaves more than [IDENTITY_PICK_PX] on the short side,
     * which is several times what the 256 the identity is stored at needs.
     */
    private fun decodePicked(uri: android.net.Uri): android.graphics.Bitmap? {
        val bounds = android.graphics.BitmapFactory.Options().apply { inJustDecodeBounds = true }
        runCatching {
            context.contentResolver.openInputStream(uri)?.use {
                android.graphics.BitmapFactory.decodeStream(it, null, bounds)
            }
        }
        if (bounds.outWidth <= 0 || bounds.outHeight <= 0) return null
        var sample = 1
        while (minOf(bounds.outWidth, bounds.outHeight) / (sample * 2) >= IDENTITY_PICK_PX) sample *= 2
        val opts = android.graphics.BitmapFactory.Options().apply { inSampleSize = sample }
        return runCatching {
            context.contentResolver.openInputStream(uri)?.use {
                android.graphics.BitmapFactory.decodeStream(it, null, opts)
            }
        }.getOrNull()
    }

    private fun renderAccount(accountId: String) {
        root.addView(title(AccountStore.label(context, accountId)))
        val identity = when {
            AccountStore.identityFromScreen(context, accountId) -> "الحساب بيتعرف من الشاشة"
            AccountStore.hasIdentity(context, accountId) ->
                "الصورة دي للعرض بس — الحساب مش بيتعرف منها. علّمه من الشاشة"
            else -> "الحساب مش متعلّم — علّمه من الشاشة"
        }
        root.addView(sub(identity))
        root.addView(identityTeachButton(accountId))

        val taught = ModeCatalogue.load(context, accountId).count { it.pathTaught }
        root.addView(modeEntryRow(accountId, taught))

        val events = eventsOf(accountId)
        // Nothing read yet is not nothing there: the header carries no count and the line says the
        // read is happening, instead of telling him his events are gone.
        if (events == null) {
            root.addView(sectionHeader("الأحداث"))
            root.addView(sub(com.fishbot.ui.Rows.loadingText("الأحداث")))
            return
        }
        root.addView(sectionHeader("الأحداث (${events.size})"))
        if (events.isEmpty()) {
            root.addView(sub("مفيش أحداث متعلّمة في الحساب ده لسه — سجّل حدث من الصفحة الرئيسية"))
            return
        }
        for (event in events) {
            root.addView(eventRow(accountId, event))
        }
    }

    /**
     * The one way to teach this account: it starts whatever is missing itself. He should never have
     * to know that the accessibility service and screen capture are two separate things that both
     * have to be on, so the button names the missing one and takes him to it.
     */
    private fun identityTeachButton(accountId: String): Button {
        val taught = AccountStore.identityFromScreen(context, accountId)
        return Button(context).apply {
            text = if (taught) "علّم الحساب تاني من الشاشة" else "علّم الحساب من الشاشة"
            IosTypography.apply(this, Style.HEADLINE)
            setTypeface(typeface, android.graphics.Typeface.BOLD)
            // «مفيش لون خالص»: the one gold thing is the 303 card and its mark. An action button is
            // not the mark, so this is the same neutral every other button wears.
            setTextColor(context.getColor(dev.glasskit.R.color.label))
            background = Surface.button(context)
            minWidth = 0
            minHeight = 0
            layoutParams = LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, dp(52)
            ).apply { topMargin = dp(Rows.GAP_DP) }
            stateListAnimator = null
            setOnClickListener { startIdentityTeach(accountId) }
        }
    }

    private fun startIdentityTeach(accountId: String) {
        if (FishAccessibilityService.instance == null) {
            toast("خدمة Accessibility مقفولة — هفتحلك الإعدادات، شغّلها وارجع")
            runCatching {
                context.startActivity(Intent(android.provider.Settings.ACTION_ACCESSIBILITY_SETTINGS))
            }
            return
        }
        if (CaptureService.running) {
            beginIdentityTap(accountId)
            return
        }
        pendingIdentityTeach = accountId
        val mpm = context.getSystemService(android.content.Context.MEDIA_PROJECTION_SERVICE) as android.media.projection.MediaProjectionManager
        host.startForResult(mpm.createScreenCaptureIntent(), REQUEST_IDENTITY_CAPTURE)
    }

    private fun beginIdentityTap(accountId: String) {
        val service = FishAccessibilityService.instance ?: return
        // The two refusals every other teach door makes, and this one made neither - it armed the
        // session straight from the press.
        //
        // A run is live: the bot is pressing in the game, and the first press it makes is what ends
        // this teach. onTap refuses a press during a live run before it is ever a tap, so the session
        // finishes with nothing to cut, saves nothing, and says nothing but a log line - while the run
        // pays for every frame it looks at, because the frame path only skips the frames of another app
        // when no recorder is active. And a teach is live: startIdentity drops its taps and clears its
        // ring, so the session he was recording is wiped by a press on a different page.
        if (com.fishbot.safety.TapGate.runActive) {
            Say.refuse(context, "فيه تشغيل شغال دلوقتي — $stopPhrase الأول وبعدين علّم الحساب")
            return
        }
        if (com.fishbot.record.EventRecorder.active) {
            Say.refuse(context, "فيه تعليم شغال دلوقتي — اقفله بـ$stopPhrase الأول، وبعدين علّم الحساب")
            return
        }
        if (!service.startTapCapture()) {
            toast("التعليم من الشاشة محتاج أندرويد 13 أو أحدث")
            return
        }
        // And the last session's failure goes with the session that failed, as it does at every other
        // door into a teach: this session is not the one that ended with that sentence. Below the
        // capture check, not above it: a phone that cannot start the capture at all started no session
        // either, and a refused press does not clear the line it refused under.
        TeachDiag.clear()
        EventRecorder.startIdentity(accountId)
        toast("دوس على اسم الحساب أو الآي دي في اللعبة — هيتعلم من الشاشة")
    }

    /** The capture comes up a moment after the permission, so the teach waits for it. */
    private fun waitForIdentityCapture(accountId: String, attempt: Int) {
        if (pendingIdentityTeach != accountId) return
        if (CaptureService.running) {
            pendingIdentityTeach = null
            beginIdentityTap(accountId)
            return
        }
        if (attempt >= 16) {
            pendingIdentityTeach = null
            toast("التقاط الشاشة ما اشتغلش — جرّب تاني")
            return
        }
        android.os.Handler(context.mainLooper).postDelayed({ waitForIdentityCapture(accountId, attempt + 1) }, 250)
    }

    /** The way into the mode catalogue, showing how many modes have a path today. */
    private fun modeEntryRow(accountId: String, taught: Int): LinearLayout {
        val row = LinearLayout(context).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            background = Surface.row(context)
            setPadding(dp(16), dp(8), dp(16), dp(8))
            isClickable = true
        }
        row.layoutParams = LinearLayout.LayoutParams(
            ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT
        ).apply { topMargin = dp(Rows.GAP_DP) }
        val column = LinearLayout(context).apply { orientation = LinearLayout.VERTICAL }
        column.layoutParams = LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f)
        val name = TextView(context)
        name.text = "أوضاع اللعبة"
        name.setTextColor(context.getColor(dev.glasskit.R.color.label))
        IosTypography.apply(name, Style.BODY)
        column.addView(name)
        val detail = TextView(context)
        detail.text = "$taught من ${ModeCatalogue.modes(context).size} وضع ليهم مسار"
        detail.setTextColor(context.getColor(dev.glasskit.R.color.secondary))
        IosTypography.apply(detail, Style.CAPTION)
        column.addView(detail)
        row.addView(column)
        row.setOnClickListener { open(LEVEL_MODES, accountId, null) }
        return row
    }

    // ---------------------------------------------------------------- what the bot can see

    /**
     * «قائمة اللي البوت شايفه»: the pictures the bot recognises, not the screen's words.
     *
     * One card per event - its entry picture and its name - and under it one row per step, with the
     * step's own picture and its number. Everything here is read from the row files: a step already
     * carries its picture, and the entry is the first step that has one. Nothing is written.
     */
    /**
     * The last screen the bot did not recognise, when the note about it is still fresh.
     *
     * The note is written on every unknown screen and was read by nothing - a file on his phone for
     * nobody. This is the page that shows what the bot sees, so it is where it belongs: the next time he
     * says the bot did not know what to do, the screen is already here. A note older than a week is not
     * shown at all - that is the reader's own rule, and a screen from a run he does not remember under
     * today's row name is the kind of wrong the app has been removing all night.
     */
    private fun unknownScreenCard(): LinearLayout? {
        val note = runCatching { com.fishbot.record.UnknownScreen.latest(context) }.getOrNull() ?: return null
        val picture = runCatching { com.fishbot.record.UnknownScreen.picture(context) }.getOrNull()
        val card = LinearLayout(context).apply {
            orientation = LinearLayout.VERTICAL
            background = Surface.card(context)
            setPadding(dp(16), dp(8), dp(16), dp(8))
            layoutParams = LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT
            ).apply { topMargin = dp(Rows.GAP_DP) }
        }
        card.addView(TextView(context).apply {
            text = "آخر شاشة البوت ما عرفهاش"
            IosTypography.apply(this, Style.CAPTION)
            setTextColor(context.getColor(dev.glasskit.R.color.secondary))
        })
        val name = note.optString("eventName").ifBlank { note.optString("event") }
        val words = note.optJSONArray("words")?.let { array ->
            (0 until array.length()).mapNotNull { array.optString(it).takeIf(String::isNotBlank) }
        } ?: emptyList()
        card.addView(TextView(context).apply {
            text = (if (name.isBlank()) "من غير اسم حدث" else name) +
                (if (words.isEmpty()) "" else " · " + words.joinToString(" · ").take(120))
            IosTypography.apply(this, Style.CAPTION)
            setTextColor(context.getColor(dev.glasskit.R.color.label))
            setPadding(0, dp(4), 0, 0)
        })
        val shown = picture?.let { file ->
            // Drawn full width, so the width is what it is sampled to: a screen capture decoded at its
            // own 1080 px to fill the page's width is the same picture twice as wide as the screen.
            runCatching {
                com.fishbot.capture.FrameStore.decodePath(file.absolutePath, resources.displayMetrics.widthPixels)
            }.getOrNull()
        }
        if (shown != null) {
            card.addView(android.widget.ImageView(context).apply {
                setImageBitmap(shown)
                scaleType = android.widget.ImageView.ScaleType.FIT_CENTER
                layoutParams = LinearLayout.LayoutParams(
                    ViewGroup.LayoutParams.MATCH_PARENT, dp(180)
                ).apply { topMargin = dp(8) }
            })
        }
        return card
    }

    /**
     * What the last discovery pass found on the hub: a count, and a picture of each row the app could not name.
     *
     * It names nothing. The app has no name for these rows - that is the whole point of the pass - and a card that
     * guessed one would be the exact wrong this app spends its care on. Each picture carries the tab it came from,
     * because that is the one thing known about it.
     */
    private fun hubSweepCard(): LinearLayout? {
        val sweep = runCatching { com.fishbot.store.HubSweepStore.latest(context) }.getOrNull() ?: return null
        val line = sweep.optString("line").takeIf(String::isNotBlank) ?: return null
        val card = LinearLayout(context).apply {
            orientation = LinearLayout.VERTICAL
            background = Surface.card(context)
            setPadding(dp(16), dp(8), dp(16), dp(8))
            layoutParams = LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT
            ).apply { topMargin = dp(Rows.GAP_DP) }
        }
        card.addView(TextView(context).apply {
            text = "آخر مرة بصيت على الهب"
            IosTypography.apply(this, Style.CAPTION)
            setTextColor(context.getColor(dev.glasskit.R.color.secondary))
        })
        card.addView(TextView(context).apply {
            text = line
            IosTypography.apply(this, Style.CAPTION)
            setTextColor(context.getColor(dev.glasskit.R.color.label))
            setPadding(0, dp(4), 0, 0)
        })
        val list = sweep.optJSONArray("list")
        val shown = sweep.optInt("shown", 0)
        val fresh = sweep.optInt("fresh", 0)
        val unclear = sweep.optInt("unclear", 0)
        var drawn = 0
        if (list != null) {
            for (i in 0 until list.length()) {
                val entry = list.optJSONObject(i) ?: continue
                val name = entry.optString("picture").takeIf(String::isNotBlank) ?: continue
                val file = runCatching { com.fishbot.store.HubSweepStore.picture(context, name) }.getOrNull() ?: continue
                val picture = runCatching {
                    // dp(70) tall and full width: sampled to the width it is drawn at, not to the capture's own.
                    com.fishbot.capture.FrameStore.decodePath(file.absolutePath, resources.displayMetrics.widthPixels)
                }.getOrNull() ?: continue
                card.addView(TextView(context).apply {
                    text = "تاب ${entry.optInt("tab", 0)}" +
                        // [Marks.UNSURE]: the sweep could not tell which row this is - not a run that played and
                        // could not be confirmed, which is the row's own word.
                        (if (entry.optString("verdict") == "unclear") " · " + com.fishbot.record.Marks.UNSURE else "") +
                        // The dot the hub itself draws on a row nothing here can name, said as what was
                        // seen and not as what it means: «النقطة عليه» is the wording this dot carried.
                        // This line called it «جديد/غير مقروء» - two meanings
                        // joined by a slash, on the one card whose own rule is that it names nothing,
                        // from a read that is one bit (RedDot.present). He can look at the row and see
                        // a dot; nobody can see «غير مقروء».
                        (if (entry.optBoolean("dotted", false)) " · النقطة عليه" else "")
                    IosTypography.apply(this, Style.CAPTION)
                    setTextColor(context.getColor(dev.glasskit.R.color.secondary))
                    setPadding(0, dp(6), 0, 0)
                })
                card.addView(android.widget.ImageView(context).apply {
                    setImageBitmap(picture)
                    scaleType = android.widget.ImageView.ScaleType.FIT_CENTER
                    layoutParams = LinearLayout.LayoutParams(
                        ViewGroup.LayoutParams.MATCH_PARENT, dp(70)
                    ).apply { topMargin = dp(4) }
                })
                drawn++
            }
        }
        if (fresh > shown && shown > 0) {
            card.addView(TextView(context).apply {
                text = "وغيرهم ${fresh - shown}"
                IosTypography.apply(this, Style.CAPTION)
                setTextColor(context.getColor(dev.glasskit.R.color.secondary))
                setPadding(0, dp(6), 0, 0)
            })
        }
        // Keyed off the counts, not off the pictures drawn. A row can be found and its crop fail to cut, and a pass
        // that reported «2 صف هنا، 2 جديد» over «مفيش صف غريب في المرة دي» says two opposite things on one card.
        if (fresh == 0 && unclear == 0) {
            card.addView(TextView(context).apply {
                text = "مفيش صف غريب في المرة دي"
                IosTypography.apply(this, Style.CAPTION)
                setTextColor(context.getColor(dev.glasskit.R.color.secondary))
                setPadding(0, dp(4), 0, 0)
            })
        }
        return card
    }

    private fun renderPictureList() {
        // The pinned name sits on the window's bar; this is the room under it, so the first card
        // starts below the fog's ramp rather than inside it.
        root.addView(android.view.View(context), LinearLayout.LayoutParams(
            ViewGroup.LayoutParams.MATCH_PARENT, dp(96)
        ))
        root.addView(
            sub("الصور اللي البوت بيتعرف بيها. اللعبة دي مالهاش نص على الشاشة، فالمطابقة بالصور وبس.")
        )
        unknownScreenCard()?.let { root.addView(it) }
        hubSweepCard()?.let { root.addView(it) }
        if (!rowsLoaded) {
            ensureRows(rowsAccountId) { render() }
            root.addView(sub(com.fishbot.ui.Rows.loadingText("الصور")))
            return
        }
        val rows = rowsInHand
        if (rowsFailed) {
            root.addView(sub(ROWS_FAILED_LINE))
            return
        }
        if (rows.isEmpty()) {
            root.addView(sub("مفيش أحداث متعلمة لسه"))
            return
        }
        for (row in rows) {
            val card = LinearLayout(context).apply {
                orientation = LinearLayout.VERTICAL
                background = Surface.row(context)
                setPadding(dp(16), dp(8), dp(16), dp(8))
            }
            card.layoutParams = LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT
            ).apply { topMargin = dp(8) }
            val entry = row.path.firstOrNull { !it.image.isNullOrBlank() }?.image
                ?: row.play.firstOrNull { !it.image.isNullOrBlank() }?.image
            val head = LinearLayout(context).apply {
                orientation = LinearLayout.HORIZONTAL
                gravity = android.view.Gravity.CENTER_VERTICAL
            }
            head.addView(pictureView(entry, 44))
            val name = TextView(context)
            name.text = row.name
            name.setTextColor(context.getColor(dev.glasskit.R.color.label))
            IosTypography.apply(name, Style.BODY)
            head.addView(name, LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f).apply {
                marginStart = dp(10)
            })
            card.addView(head)
            row.path.filter { !it.image.isNullOrBlank() }.forEachIndexed { i, step ->
                val line = LinearLayout(context).apply {
                    orientation = LinearLayout.HORIZONTAL
                    gravity = android.view.Gravity.CENTER_VERTICAL
                }
                line.layoutParams = LinearLayout.LayoutParams(
                    ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT
                ).apply { topMargin = dp(6) }
                line.addView(pictureView(step.image, 30))
                val label = TextView(context)
                label.text = "خطوة ${i + 1}"
                label.setTextColor(context.getColor(dev.glasskit.R.color.secondary))
                IosTypography.apply(label, Style.CAPTION)
                line.addView(label, LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f).apply {
                    marginStart = dp(10)
                })
                card.addView(line)
            }
            root.addView(card)
        }
    }

    /** One picture from the row files, or a plain box when it cannot be read. */
    private fun pictureView(path: String?, sizeDp: Int): android.view.View {
        // Sampled down to the square it is drawn in. These are whole-screen captures, and an ImageView
        // filling 30dp from a 1080x1200 bitmap keeps 5MB to show a 120px square: a step list of ten with
        // three pictures each held a hundred and fifty megabytes of bitmaps, built on the main thread,
        // which is the shape that ends at the app's own «الذاكرة ضاقت» line. FrameStore.decodePath and
        // FrameStore.decode are the tree's one sampler for exactly this - their own doc names the 46dp
        // thumbnail - and this call was the one that still decoded at full size.
        val want = dp(sizeDp)
        val bmp = runCatching {
            path?.let { p ->
                if (p.startsWith("content:")) {
                    com.fishbot.capture.FrameStore.decode(
                        context,
                        com.fishbot.capture.Frame(android.net.Uri.parse(p), "", 0L),
                        want
                    )
                } else {
                    com.fishbot.capture.FrameStore.decodePath(p, want)
                }
            }
        }.getOrNull()
        return if (bmp != null) {
            android.widget.ImageView(context).apply {
                setImageBitmap(bmp)
                scaleType = android.widget.ImageView.ScaleType.CENTER_CROP
                layoutParams = LinearLayout.LayoutParams(dp(sizeDp), dp(sizeDp))
            }
        } else {
            android.view.View(context).apply {
                setBackgroundColor(0xFF2A2A2E.toInt())
                layoutParams = LinearLayout.LayoutParams(dp(sizeDp), dp(sizeDp))
            }
        }
    }

    private fun renderTree() {
        // «احنا قلنا كتابه و جايبه كل التفاصيل»: the written detail is the page - the text it reads,
        // the status and its counts, the honest line about a game with no text on screen. The
        // pictures are one section at the end, not the page.
        // The name is on the bar, and the explanation is a line of the page's own.
        //
        // It used to be a heading and a line floating as one unit over a haze, with a 96dp spacer
        // holding their room. With the name on the bar the unit was left with only the line, and it
        // still floated over the content the page draws underneath it - «ما يراه البوت» and the
        // paragraph came out on top of each other in the top third. Nothing floats now: the name is
        // the band's, and the sentence is the first thing in the page like every other caption.
        // The band is drawn over the content, not behind it, so content that sits inside its dense
        // core is invisible, not faded. The list starts below the band's full height, which is what
        // 303 had and what he read without complaint.
        root.addView(android.view.View(context), LinearLayout.LayoutParams(
            ViewGroup.LayoutParams.MATCH_PARENT,
            (com.fishbot.ui.PageBands.CONTENT_CLEAR_DP * resources.displayMetrics.density).toInt()
        ))
        title("ما يراه البوت")
        // His own words, from the mockup: «هذه قراءة فقط: لا تسجيل ولا تمس. افتح اللعبة، ثم المركز
        // الشخصي، ثم ارجع إلى هنا وتحقق من ظهور النص». Not reworded, not shortened, and not
        // reconciled with the «مفيش نص خالص» line further down - he wrote both and both are his.
        root.addView(TextView(context).apply {
            text = "هذه قراءة فقط: لا تسجيل ولا تمس. افتح اللعبة، ثم المركز الشخصي، " +
                "ثم ارجع إلى هنا وتحقق من ظهور النص"
            setTextColor(context.getColor(dev.glasskit.R.color.secondary))
            gravity = android.view.Gravity.CENTER
            // Its own size, not the name's: 18sp is the title's and is not a default to inherit.
            IosTypography.apply(this, IosTypography.Style.CAPTION)
            IosTypography.apply(this, Style.CAPTION)
            // The title's side padding, so a long line cannot reach the chevron.
            setPadding(dp(76), dp(6), dp(76), 0)
        }, LinearLayout.LayoutParams(
            ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT
        ))
        // The instruction that used to sit here - go to the game, then the profile, then come back
        // and check that text appears - is gone: there is no text to check for, and the line under
        // «النص» says so. Asking him to look for something that cannot appear is worse than saying
        // nothing at all.
        val snap = TreeSnapshot
        val age = if (snap.takenAt == 0L) "لسه مفيش قراءة" else {
            val seconds = ((System.currentTimeMillis() - snap.takenAt) / 1000).coerceAtLeast(0)
            "اتقرأ قبل ${seconds}ث من ${snap.packageName}"
        }
        // The log that used to be its own page, «اللي البوت شايفه», lives here now: he said the two
        // are the same thing («الي البوت شايفه هيا نفسها ما يراه البوت»), so it is one page. The log
        // sits at the top under the title, the status block follows it, then the text.
        val reads = runCatching {
            com.fishbot.record.RunLedger.read(context, 40)
        }.getOrElse { emptyList() }
        root.addView(sectionHeader("اللي قراه و امتى"))
        if (reads.isEmpty()) {
            root.addView(sub("مفيش قراءات لسه — البوت لسه ما قريش حاجة في الجلسة دي"))
        } else {
            for (line in reads.asReversed()) root.addView(readRow(line))
        }
        root.addView(sectionHeader("الحالة"))
        val frames = UiFrames.summary()
        if (frames.isNotEmpty()) root.addView(sub(frames))
        // The build time is back, on the condition its own note set: render() times the build that
        // draws this screen now, and PageTrace keeps it per page, so the number here is this page's and
        // not home's. It is the build before this one - the body draws before it is timed - and the
        // first render of a page says nothing rather than a zero.
        // The same name render() timed the build under, from the same argument, so the number read here is
        // this page's own even though `level` is a local of the body.
        val built = PageTrace.buildLine(levelOf())
        if (built.isNotEmpty()) root.addView(sub(built))
        root.addView(sub(age))
        root.addView(
            sub(
                "العقد: ${snap.visited} • فيها نص: ${snap.nodes.size} • " +
                    "قابلة للدوس: ${snap.clickableCount}"
            )
        )
        // «لمسات» is every touch the service was handed, and «اتسجل منها» the ones a live recorder
        // took. The first was added for exactly this: touchStarts alone made a session where the
        // recorder came up after he started touching read like a phone that delivered no touch at
        // all - and this line, the one he actually reads, was still built from touchStarts while the
        // new count lived in RecordDiag.summary(), which nothing displays.
        root.addView(
            sub(
                "لمسات: ${RecordDiag.touchesSeen} • اتسجل منها: ${RecordDiag.touchStarts} • " +
                    "ضغطات: ${RecordDiag.clicks} • فروق شاشة: ${RecordDiag.diffsAccepted}"
            )
        )
        // The identity teach, on the page the run's own refusal names: «علّم الحساب من «اللي البوت شايفه
        // على الشاشة»». The control that does it was only ever built on the account level, and that
        // level has had no door since c4c0986f - so on a fresh install the first frame refused with a
        // sentence pointing at a page that had no way to act on it. Same button, same code path.
        val account = AccountStore.active(context)
        root.addView(sectionHeader("تعليم الحساب"))
        root.addView(
            sub(
                if (AccountStore.identityFromScreen(context, account)) "الحساب بيتعرف من الشاشة"
                else "الحساب مش بيتعرف من الشاشة لسه — علّمه من هنا: دوسة على اسم الحساب في اللعبة"
            )
        )
        root.addView(identityTeachButton(account))
        // «اللعبة اللي قدامي»: the shipped profile can only name the builds it knew about, and a package
        // learned wrongly once stays forever - learning refuses to overwrite, so this row is the only
        // way to correct one. It says what is in front, adopts it, and can take it back.
        //
        // The package is read from the service's own last foreground package, not from ForegroundApp:
        // that one records our own package too - deliberately, so the bubble can hide over our pages -
        // and while this page is open it is com.fishbot, which is exactly why the row never appeared.
        // When the service is not bound there is nothing to read, and the row says so instead of hiding.
        root.addView(sectionHeader("اللعبة اللي قدامي"))
        val front = com.fishbot.capture.FishAccessibilityService.instance?.lastForegroundPackage.orEmpty()
        val learned = runCatching { com.fishbot.record.AutoRecord.learnedGamePackage(context) }.getOrDefault("")
        val games = runCatching { com.fishbot.record.AutoRecord.gamePackages(context) }.getOrDefault(emptyList())
        if (front.isBlank() || front == context.packageName) {
            root.addView(sub("لسه مفيش لعبة اتقرأت — افتح اللعبة مرة وارجع للصفحة دي"))
            // The one press that takes him to where the read happens, folded into the line that asks
            // for it. It used to stand on its own as «افتح اللعبة», a full button beside the row's
            // «شغل الحدث» and home's «ابدأ» - three controls that all read as "run the bot", and this
            // one ran nothing at all. The run opens the game by itself, so nothing is lost here.
            root.addView(button("افتح اللعبة للقراءة") {
                com.fishbot.record.AutoRecord.openGame(context)
            })
        } else {
            root.addView(sub(front))
            val accepted = runCatching { com.fishbot.capture.isTheGame(front, games) }.getOrDefault(true)
            if (accepted) {
                root.addView(sub("معروفة كلعبة"))
            } else {
                root.addView(sub("دي مش معروفة كلعبة — البوت مش هيقبل يضغط جواها"))
                // A launcher, a messenger, anything the system owns: never adopted, and the refusal is
                // logged with the package so the page explains itself instead of silently ignoring him.
                // A learned value is never replaced, so one tap here on the wrong app puts the whole app
                // back to refusing every press inside the real game.
                if (com.fishbot.record.AutoRecord.looksLikeNotTheGame(context, front)) {
                    root.addView(sub("دي مش لعبة — مش هعتمدها. افتح اللعبة نفسها وارجع للصفحة دي"))
                } else if (adoptConfirm != front) {
                    // And the adopt is two taps that name the package: this button exists for the build the
                    // profile does not name, so it must stay usable - but a tap by reflex must not make a
                    // messenger the game for good.
                    root.addView(button("اعتمدها كلعبة") {
                        adoptConfirm = front
                        toast("هتعتمد $front كلعبة — البوت هيدوس جواها بس. دوس تاني لو متأكد")
                        render()
                    })
                } else {
                    root.addView(button("متأكد — اعتمد $front") {
                        adoptConfirm = ""
                        com.fishbot.record.AutoRecord.setGamePackage(context, front)
                        com.fishbot.safety.SafetyLog.write(context, "game package adopted from the page: $front")
                        toast("اعتمدت $front — البوت هيقبل الضغط جوه اللعبة دي")
                        render()
                    })
                }
            }
        }
        // A package adopted by mistake is accepted for good otherwise: isTheGame answers true inside it,
        // so a run he started keeps pressing into whatever is in front instead of stopping and saying
        // the game is not there. The remove writes the same key the adopt does.
        if (learned.isNotBlank()) {
            root.addView(sub("المتعلم على الجهاز: $learned"))
            root.addView(button("امسح اللي اتعلم") {
                com.fishbot.record.AutoRecord.clearGamePackage(context)
                toast("اتشال — البوت هيرجع للي البروفايل بيقوله")
                render()
            })
        }
        // «اقرأ تاني» was a button that read nothing. The tree is walked by the accessibility service
        // on the screen in front, and while this page is in front the screen in front is this app - so
        // a read asked for here would read the page itself, never the game. The press could only show
        // a toast telling him to go away and come back, which is a control promising what it cannot do.
        // The line says when the read happens and the age below says how old the one he is looking at
        // is; the button, when the game's package is in hand, takes him to where the read happens.
        root.addView(
            sub("القراءة بتحصل وهو على شاشة اللعبة — اللي تحت آخر قراءة، وعمرها مكتوب معاها")
        )
        root.addView(sectionHeader("النص (${snap.nodes.size})"))
        if (snap.nodes.isEmpty()) {
            root.addView(
                sub("مفيش نص خالص — اللعبة بترسم شاشتها بنفسها، فالحساب بيتعرف بالصورة اللي هتعلمها")
            )
            return
        }
        for (node in snap.nodes) {
            val row = LinearLayout(context).apply {
                orientation = LinearLayout.VERTICAL
                background = Surface.row(context)
                setPadding(dp(16), dp(8), dp(16), dp(8))
            }
            row.layoutParams = LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT
            ).apply { topMargin = dp(6) }
            val text = TextView(context)
            text.text = node.text
            text.setTextColor(context.getColor(dev.glasskit.R.color.label))
            IosTypography.apply(text, Style.CAPTION)
            row.addView(text)
            val detail = TextView(context)
            detail.text = node.bounds + "  •  " + node.kind + if (node.clickable) "  •  بيتداس" else ""
            detail.setTextColor(context.getColor(dev.glasskit.R.color.secondary))
            IosTypography.apply(detail, Style.CAPTION)
            row.addView(detail)
            root.addView(row)
        }
    }

    /**
     * One line from the read ledger: the time, the event, the step and how it ended, on the slab
     * every row on this page wears. A tap opens everything else the line carries - the score, the
     * runner-up, the template size, where on the screen it was - which is the shape he asked for.
     */
    private fun readRow(line: String): LinearLayout {
        val fields = Regex("(\\w+)=([^=]*?)(?= \\w+=|$)").findAll(line)
            .associate { it.groupValues[1] to it.groupValues[2].trim() }
        val clock = fields["t"]?.toLongOrNull()?.let { ms ->
            java.text.SimpleDateFormat("HH:mm:ss", java.util.Locale.US).format(java.util.Date(ms))
        } ?: "--:--:--"
        val what = buildString {
            fields["event"]?.let { append(it) }
            fields["step"]?.takeIf { it.isNotBlank() }?.let { append(" · ").append(it) }
            fields["outcome"]?.let { append(" · ").append(it) }
        }.ifBlank { line }
        val detail = buildString {
            fun row(label: String, value: String?) {
                if (value.isNullOrBlank() || value == "-") return
                append(label).append(": ").append(value).append("\n")
            }
            row("الوقت", clock)
            row("الحدث", fields["event"])
            row("الخطوة", fields["step"])
            row("المحاولة", fields["attempt"])
            row("النتيجة", fields["outcome"])
            row("الفريمات", fields["frames"])
            row("الطريقة", fields["how"])
            row("المكان", fields["at"])
            row("التطابق", fields["score"])
            row("أقرب منافس", fields["second"])
            row("النسبة", fields["ratio"])
            row("حجم القالب", fields["size"])
            row("الحد", fields["threshold"])
            // Milliseconds in the file, seconds in front of him: every other duration he reads goes through
            // StepTime, so «12000 مللي ثانية» sat on this row beside a page saying «12 ثانية». A value that is not a
            // number - the line's own `-` for a press whose window never opened - is shown as it is, rather than as a
            // zero that would read as a measured wait.
            row("الانتظار", fields["waited"]?.let { raw ->
                raw.toLongOrNull()?.let { StepTime.waited(it) + " ثانية" } ?: raw
            })
        }.ifBlank { line }
        val box = LinearLayout(context).apply {
            orientation = LinearLayout.VERTICAL
            background = Surface.row(context)
            setPadding(dp(16), dp(8), dp(16), dp(8))
            isClickable = true
            setOnClickListener {
                android.app.AlertDialog.Builder(context)
                    .setTitle("تفاصيل القراءة")
                    .setMessage(detail)
                    .setPositiveButton("تمام", null)
                    .show()
            }
        }
        box.layoutParams = LinearLayout.LayoutParams(
            ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT
        ).apply { topMargin = dp(6) }
        val head = TextView(context)
        head.text = "$clock  $what"
        head.setTextColor(context.getColor(dev.glasskit.R.color.label))
        IosTypography.apply(head, Style.CAPTION)
        box.addView(head)
        return box
    }

    // ---------------------------------------------------------------- the mode catalogue

    private fun renderModes(accountId: String) {
        root.addView(title("الأحداث والأوضاع"))
        // «وبيتقفل لو مش موجود في الموسم» described the model the queue dropped: a row that is not on
        // the screen today was said to be closed by a season, and the app has no idea about seasons.
        // What is true is that a row stays exactly as he taught it until he removes it himself.
        root.addView(sub("كل صف بيتعلم مرة، وبيفضل زي ما هو لحد ما تشيله بإيدك."))

        // The events window is the primary container: its rows are taught as he finds them, and
        // nothing is seeded. An empty list is the honest state of a fresh install - and "not read yet"
        // is a different state, so it says so instead of drawing an empty list he might act on.
        if (!rowsLoaded) {
            ensureRows(accountId) { render() }
            // «الصفوف» was the same list under a second name: the object is the events.
            root.addView(sub(com.fishbot.ui.Rows.loadingText("الأحداث")))
            return
        }
        // Kept for the dialog callbacks on this page: they answer a name question synchronously, and a
        // store read there would run a migration pass on the main thread on first use after install.
        val rows = rowsInHand
        if (rowsFailed) {
            // Before the header, not after it: a count nobody measured is not zero, so the header would have claimed
            // «نافذة الأحداث (0)» above the line that says the rows could not be read. No «علّم صف جديد» either -
            // the press is not the fix, the read is.
            root.addView(sectionHeader("نافذة الأحداث"))
            root.addView(sub(ROWS_FAILED_LINE))
            return
        }
        root.addView(sectionHeader("نافذة الأحداث (${rows.size})"))
        if (rows.isEmpty()) {
            root.addView(sub("مفيش صفوف متعلّمة لسه"))
        } else {
            for (row in rows) root.addView(rowCard(accountId, row))
        }
        root.addView(button("علّم صف جديد") { askRowName(accountId) })

        val entries = ModeCatalogue.load(context, accountId)
        // The base is one extra row above the game's own list, not a mode of its own.
        root.addView(sectionHeader("الأوضاع الثابتة (${ModeCatalogue.modes(context).size})"))
        for (entry in entries) {
            root.addView(modeRow(accountId, entry))
        }
    }

    /** One row of the events window, exactly as he named it off the screen. */
    private fun rowCard(accountId: String, row: EventRow): LinearLayout {
        val card = LinearLayout(context).apply {
            orientation = LinearLayout.VERTICAL
            background = Surface.row(context)
            setPadding(dp(16), dp(8), dp(16), dp(8))
            isClickable = true
        }
        card.layoutParams = LinearLayout.LayoutParams(
            ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT
        ).apply { topMargin = dp(8) }
        val name = TextView(context)
        name.text = row.name
        name.setTextColor(context.getColor(dev.glasskit.R.color.label))
        IosTypography.apply(name, Style.BODY)
        card.addView(name)
        val state = TextView(context)
        // The bench first. A benched row is taught and switched on, so it used to read the most confident line on
        // the page - «مسار متعلم (9 خطوات) • جوه الحدث شغال» - about the one row the runner refuses to start.
        //
        // The remedy it named was a re-teach, from before the bench had a one-press answer. The press is
        // «اعتمده», inside the row: the same page's own event view says «موقوف — اعتمده تحت عشان يرجع يشتغل»,
        // and these are the words RunRefusal gives him when he tries to run or tick the row. One state,
        // one sentence - the older copy here sent him to teach a row that only needs its streak cleared.
        state.text = when {
            row.benched -> "موقوف — اعتمده قبل ما تشغّله"
            !row.pathTaught -> "مفيش مسار لسه"
            row.playTaught && row.autoPlay ->
                "مسار متعلم (${Steps.of(row.path.size)}) • جوه الحدث شغال"
            row.playTaught -> "مسار متعلم (${Steps.of(row.path.size)}) • المسار بيوصلك وبس"
            else -> "مسار متعلم (${Steps.of(row.path.size)})"
        }
        state.setTextColor(
            context.getColor(
                when {
                    row.benched -> dev.glasskit.R.color.amber
                    row.pathTaught -> dev.glasskit.R.color.accent_light
                    else -> dev.glasskit.R.color.secondary
                }
            )
        )
        IosTypography.apply(state, Style.CAPTION)
        card.addView(state)
        // The hub line is gone with its reader: EventRow.hub is written only by EventRows.setHub and
        // clearHub, and nothing in the app calls either - so row.hub is always null and this line could
        // never be drawn. The detail page dropped its own hub section for the same reason. Wiring setHub
        // from the teach, which is what knows the game's window and tab, is a design decision and not a
        // line of this card.
        if (row.fragileCount > 0) {
            val fragile = TextView(context)
            // What a fragile step actually costs him, not what it sounds like. The picture is found: the
            // runner refuses it the fast path (MatchThreshold:297) and waits for a second agreement or a
            // third look before it presses, which is a second or two per press for the life of the row.
            // «ممكن ما تتطابقش» promised a picture that may not be found, which is a different fault.
            fragile.text = "⚠ ${Steps.of(row.fragileCount)} هشة — البوت بيبص تاني قبل ما يدوس، ثانية زيادة كل دوسة"
            fragile.setTextColor(context.getColor(dev.glasskit.R.color.orange))
            IosTypography.apply(fragile, Style.CAPTION)
            card.addView(fragile)
        }
        // A step with no picture is not «هشة»: there is nothing to match and nothing to recut, and the
        // only fix is a teach - the words the play side already uses.
        if (row.draftCount > 0) {
            val drafts = TextView(context)
            drafts.text = "⚠ ${Steps.of(row.draftCount)} من غير صورة — علّمها تاني"
            drafts.setTextColor(context.getColor(dev.glasskit.R.color.orange))
            IosTypography.apply(drafts, Style.CAPTION)
            card.addView(drafts)
        }
        card.setOnClickListener { openRow(accountId, row.id) }
        return card
    }

    private fun askRowName(accountId: String) {
        val input = android.widget.EditText(context).apply {
            hint = "اسم الحدث"
            setTextColor(context.getColor(dev.glasskit.R.color.label))
            setHintTextColor(context.getColor(dev.glasskit.R.color.secondary))
            background = Surface.row(context)
            setPadding(dp(16), dp(8), dp(16), dp(8))
            layoutDirection = android.view.View.LAYOUT_DIRECTION_RTL
        }
        GlassDialog.custom(
            host.activity,
            "اسم الحدث",
            // The same answer home's dialog gives, because it is the same dialog and one of the two was
            // stale: this one said «اكتب الاسم اللي شايفه في نافذة الأحداث بالحرف. مفيش ترجمة ومفيش
            // تخمين» - the name is matched against the game's text - while the bot finds an event by the
            // picture he teaches (nothing in the app matches a row by name; RowNames only refuses a
            // duplicate). So a man who typed it by hand believed the recognition hung on his spelling.
            message = "اكتب اسم الحدث. الاسم ليك وبيفرّق الأحداث عن بعض، " +
                "والبوت بيلاقي الحدث من الصورة اللي هتعلّمها، مش من الاسم.",
            content = input,
            positiveLabel = "تمام"
        ) {
            val name = input.text?.toString()?.trim().orEmpty()
            // The hint is not a value: a name equal to the field's own hint was never typed by him.
            if (name.isBlank() || name == input.hint?.toString()) {
                toast("الاسم فاضي — مش هعمل حدث من غير اسم")
                false
            } else {
                // A name that already belongs to a row opens that row: two rows with one name are two
                // rows he cannot tell apart in his own list, which is the only place the name is read.
                // The list this page already loaded, not a fresh store read: see rowsInHand.
                val existing = rowsInHand.firstOrNull { RowNames.same(it.name, name) }
                if (existing != null) {
                    toast("فيه صف بالاسم ده بالفعل — فتحته بدل ما أعمل واحد جديد")
                    openRow(accountId, existing.id)
                    true
                } else if (com.fishbot.safety.TapGate.runActive) {
                    // A run is live: refuse before the row exists. This door wrote the row and opened it
                    // with no guard at all, while home's own «سجّل حدث جديد» has refused a live run and a
                    // running teach since it was written - so on the tree page a press during a run left an
                    // empty row in the store the run is reading, and the name was then taken.
                    Say.refuse(context, "فيه تشغيل شغال دلوقتي — $stopPhrase الأول وبعدين اعمل الحدث")
                    false
                } else if (com.fishbot.record.EventRecorder.active) {
                    Say.refuse(context, "فيه تعليم شغال دلوقتي — اقفله بـ$stopPhrase الأول، وبعدين اعمل الحدث")
                    false
                } else {
                    // Milliseconds, not seconds: two rows made in the same second shared one id.
                    val id = "row-" + System.currentTimeMillis()
                    EventRows.rename(context, id, name, accountId)
                    openRow(accountId, id)
                    true
                }
            }
        }
    }

    fun detach() {
        // A teach that outlives its page keeps recording his taps over the game and leaves the
        // accessibility service in teach mode, so the next run is a recording he never asked for.
        if (com.fishbot.record.EventRecorder.active && com.fishbot.record.AutoRecord.hasTarget()) {
            com.fishbot.record.AutoRecord.stopAndSave(context)
        }
        backUnregister?.invoke()
        backUnregister = null
    }

    private fun openRow(accountId: String, rowId: String) {
        // The host decides where a level opens: a deck page inside the deck, a window on its own.
        NavTrace.begin("تصفح/$LEVEL_ROW", NavTrace.Source.TAP, PageTransition.ENTER_MS, "theme nav_enter", slide = true)
        host.openLevel(LEVEL_ROW, accountId, rowId)
    }

    private fun renderRow(accountId: String, rowId: String) {
        val row = EventRows.get(context, rowId, accountId)
        if (row == null) {
            root.addView(title("الحدث مش موجود"))
            return
        }
        // What this page is showing, so a return from the game can tell whether the row moved.
        shownRowStamp = row.updatedAt
        root.addView(title(row.name))
        root.addView(sub("حدث من قائمة الأحداث، بالاسم اللي اتقرأ من الشاشة"))

        root.addView(sectionHeader("المسار: أيقونة الصندوق ← الصف ← متابعة"))
        root.addView(
            sub(
                if (row.pathTaught) "متعلّم — ${Steps.of(row.path.size)}. بيوصلك للحدث وبس"
                else "مفيش مسار لسه — علّمه مرة واحدة"
            )
        )
        if (row.pathTaught) root.addView(anchorNotes(row.pathNotes))
        root.addView(button(if (row.pathTaught) "علّم المسار من جديد" else "علّم المسار") {
            teach(
                TeachWords.hint(
                    // The same answer the refusals on this page use: the bubble is on his screen, not
                    // merely switched on. The hint is the only instruction he has while the game is in
                    // front, so it is the one that must not name a control that is not there.
                    hasBubble = com.fishbot.capture.BubbleControl.onScreen(context),
                    bubbleStop = stopWord,
                    noticeAction = context.getString(R.string.notice_stop_action),
                    opensGame = true
                )
            ) {
                AutoRecord.startRowRecord(
                    context, rowId, row.name, EventRows.KIND_PATH, page = HomeActivity.TREE_TAG
                )
            }
        })
        if (row.pathTaught) {
            root.addView(button("اختار المسار ده") { runRow(rowId) })
            // Asked before it is done, like the row delete on this page and on home: one tap here wiped
            // the path he taught by playing it, and the only way back is to play it again. The row and
            // the steps inside the event are untouched, so the sentence says which of the two goes.
            root.addView(button("امسح المسار") {
                GlassDialog.confirm(
                    context,
                    "امسح مسار «${row.name}»؟",
                    "هيتشال المسار اللي علّمته — الخطوات جوه الحدث مش هتتأثر. مفيش زرار رجوع دلوقتي.",
                    "امسح"
                ) {
                    EventRows.clear(context, rowId, EventRows.KIND_PATH, accountId)
                    toast("المسار اتشال")
                    render()
                }
            })
        }

        root.addView(sectionHeader("جوه الحدث"))
        root.addView(sub(playState(row)))
        if (row.playTaught) root.addView(anchorNotes(row.playNotes))
        root.addView(button(if (row.playTaught) "علّم خطوات جوه الحدث من جديد" else "علّم خطوات جوه الحدث") {
            teach("افتح الحدث ودوس اللي بتحبه، وبعدين $stopPhrase") {
                AutoRecord.startRowRecord(
                    context, rowId, row.name, EventRows.KIND_PLAY, page = HomeActivity.TREE_TAG
                )
            }
        })

        root.addView(
            autoPlaySwitch(
                label = "التشغيل جوه الحدث",
                line = if (!row.playTaught) playState(row)
                else if (row.autoPlay) "شغال — البوت بيلعب جوه الحدث بدالك"
                else "المسار بيوصلك وبس",
                on = row.autoPlay,
                taught = row.playTaught,
                missing = "علّم خطوات جوه الحدث الأول",
                onToast = "التشغيل جوه الحدث اتفعّل — ده الجزء اللي بيلعب اللعبة بدالك",
                offToast = "التشغيل جوه الحدث اتقفل — المسار بيوصلك وبس"
            ) { wanted -> EventRows.setAutoPlay(context, rowId, wanted, accountId) }
        )

        // Two presses, like the row's own delete on home. «امسح» there removed a taught event on the
        // first touch and was fixed with an arm and a second press; this door to the same delete never
        // got it, so one tap here took the path he taught by playing it, its play steps and its
        // pictures, with nothing to bring them back - and the account delete on this same page already
        // states its cost in a dialog before it does anything.
        root.addView(button("امسح الصف") {
            GlassDialog.confirm(
                context,
                "امسح «${row.name}»؟",
                "هيتشال معاه مساره وخطواته وصوره. مش هينفع ترجع بعد كده.",
                "امسح"
            ) {
                EventRows.remove(context, rowId, accountId)
                open(LEVEL_MODES, accountId, null)
            }
        })
    }

    /**
     * What the play side is, in one line, for the two places on this page that ask.
     *
     * A row can carry four play steps and still have taught none the bot can see: a session that
     * saved its taps and no frames. Both lines called that «مفيش خطوات متعلمة» - the state of a row
     * with nothing in it - so he was told to teach steps he had already taught, with no hint that
     * the pictures were the missing half.
     */
    private fun playState(row: EventRow): String = when {
        row.play.isEmpty() -> "مفيش خطوات متعلمة جوه الحدث لسه"
        !row.playTaught -> "${Steps.of(row.play.size)} من غير صور — علّمها تاني"
        else -> "${Steps.of(row.play.size)} متعلمة"
    }

    /**
     * Says which row the one run button plays, and starts nothing.
     *
     * This asked for capture consent and started the service itself, so this page was a second place a
     * run began - the same words «شغّل المسار» on two pages and a card on home, which is what he read as
     * «كل واحد بيشتغل بكيفه». The press selects; the button on home starts and stops.
     */
    private fun runRow(rowId: String) {
        // A row that cannot run says which, and nothing is picked - asked of the object that owns the rule,
        // the way home's own row press, home's tick box and the event page's pill all ask it. This door had
        // no check at all, so the same press that refuses on home with «الحدث موقوف — اعتمده قبل ما تشغّله»
        // picked a benched row here: the button on home then named it, the run dropped it as benched and
        // played nothing, and the sentence that belonged at the press arrived as a stop instead. A row with
        // no pictures went the same way, one step further into the run.
        EventRows.get(context, rowId)?.let { row ->
            com.fishbot.ui.RunRefusal.of(
                row.path.size, row.pathTaught, row.play.size, row.playTaught, row.benched
            )?.let { refusal ->
                com.fishbot.ui.Say.refuse(context, refusal)
                return
            }
        }
        if (CaptureService.running) {
            // A running session is redirected, not restarted: a control of the run he started.
            ModeRun.requestRow(rowId)
            toast("رايح ${EventRows.get(context, rowId)?.name ?: ""}")
            host.closePage()
            return
        }
        com.fishbot.store.BotConfigLoader.setRunEvent(context, rowId)
        // One selection at a time, the way home's own pick does it. A picked row wins over the ticks
        // (pickFor's singleRow), so a tick left standing here is drawn gold and ignored by the run -
        // and the events page's pick clears them while this one did not, so the same press left two
        // different states behind depending on the page it was made on.
        com.fishbot.store.RunPick.clear(context)
        toast("«${EventRows.get(context, rowId)?.name ?: ""}» اتحدد — دوس شغّل من الرئيسية")
        host.closePage()
    }

    private fun modeRow(accountId: String, entry: ModeEntry): LinearLayout {
        val row = LinearLayout(context).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            background = Surface.row(context)
            setPadding(dp(16), dp(8), dp(16), dp(8))
            isClickable = true
        }
        row.layoutParams = LinearLayout.LayoutParams(
            ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT
        ).apply { topMargin = dp(8) }
        val column = LinearLayout(context).apply { orientation = LinearLayout.VERTICAL }
        column.layoutParams = LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f)
        val name = TextView(context)
        name.text = entry.mode.title
        name.setTextColor(context.getColor(dev.glasskit.R.color.label))
        IosTypography.apply(name, Style.BODY)
        column.addView(name)
        // The second line says what the mode asks of him before he teaches it: whether other people see him here,
        // and whether it needs a party. ModeCatalogue has answered both per mode all along - visibilityNote is tested
        // and had no caller outside the catalogue - and the row showed the English subtitle instead, so twenty-one
        // modes read as interchangeable. The note wins the slot; the subtitle is only there when there is no note,
        // because one caption under a name is a caption and two are a paragraph.
        val note = listOf(entry.visibilityNote, entry.mode.partyNote)
            .filter { it.isNotBlank() }
            .joinToString(" · ")
        if (note.isNotBlank()) {
            val noteLine = TextView(context)
            noteLine.text = note
            noteLine.setTextColor(context.getColor(dev.glasskit.R.color.secondary))
            IosTypography.apply(noteLine, Style.CAPTION)
            column.addView(noteLine)
        } else if (entry.mode.hasArabic) {
            val subLine = TextView(context)
            subLine.text = entry.mode.sub
            subLine.setTextColor(context.getColor(dev.glasskit.R.color.secondary))
            IosTypography.apply(subLine, Style.CAPTION)
            column.addView(subLine)
        }
        val state = TextView(context)
        state.text = when {
            !entry.pathTaught -> "مفيش مسار لسه"
            entry.playTaught && entry.autoPlay ->
                "مسار متعلم (${Steps.of(entry.path.size)}) • ${entry.pathSource} • جوه الوضع شغال"
            entry.playTaught ->
                "مسار متعلم (${Steps.of(entry.path.size)}) • ${entry.pathSource} • المسار بيوصلك وبس"
            else -> "مسار متعلم (${Steps.of(entry.path.size)}) • ${entry.pathSource}"
        }
        state.setTextColor(
            context.getColor(
                if (entry.pathTaught) dev.glasskit.R.color.accent_light
                else dev.glasskit.R.color.secondary
            )
        )
        IosTypography.apply(state, Style.CAPTION)
        column.addView(state)
        // A mode the profile marks as his to start is one the autopilot never takes, however available
        // it looks - and the state line above says «جوه الوضع شغال» about it, which is the one thing
        // that is not true for that mode. The word lives in the catalogue (ModeGate.MANUAL) and until
        // now had no reader on any page, so the mode simply never ran and nothing said why.
        if (entry.mode.cadence == com.fishbot.record.ModeGate.MANUAL) {
            val manual = TextView(context)
            manual.text = "بيدك — البوت مش بيبدأه لوحده"
            manual.setTextColor(context.getColor(dev.glasskit.R.color.secondary))
            IosTypography.apply(manual, Style.CAPTION)
            column.addView(manual)
        }
        if (entry.fragileCount > 0) {
            val fragile = TextView(context)
            fragile.text = "⚠ ${Steps.of(entry.fragileCount)} هشة — البوت بيبص تاني قبل ما يدوس، ثانية زيادة كل دوسة"
            fragile.setTextColor(context.getColor(dev.glasskit.R.color.orange))
            IosTypography.apply(fragile, Style.CAPTION)
            column.addView(fragile)
        }
        if (entry.draftCount > 0) {
            val drafts = TextView(context)
            drafts.text = "⚠ ${Steps.of(entry.draftCount)} من غير صورة — علّمها تاني"
            drafts.setTextColor(context.getColor(dev.glasskit.R.color.orange))
            IosTypography.apply(drafts, Style.CAPTION)
            column.addView(drafts)
        }
        row.addView(column)
        row.setOnClickListener { openMode(accountId, entry.mode.id) }
        return row
    }

    private fun renderMode(accountId: String, modeId: String) {
        val entry = ModeCatalogue.entry(context, modeId, accountId)
        if (entry == null) {
            root.addView(title("الوضع مش موجود"))
            return
        }
        root.addView(title(entry.mode.title))
        if (entry.mode.hasArabic) root.addView(sub(entry.mode.sub))

        root.addView(sectionHeader("المسار من شاشة البيت"))
        root.addView(
            sub(
                if (entry.pathTaught) "متعلّم — ${Steps.of(entry.path.size)}. بيوصلك للوضع وبس"
                else "مفيش مسار لسه — علّمه مرة واحدة"
            )
        )
        run {
            val source = TextView(context)
            source.text = entry.pathSource
            source.setTextColor(
                context.getColor(
                    if (entry.hasOwnPath) dev.glasskit.R.color.accent_light
                    else dev.glasskit.R.color.secondary
                )
            )
            IosTypography.apply(source, Style.CAPTION)
            source.setPadding(0, dp(4), 0, 0)
            root.addView(source)
        }
        root.addView(
            button(if (entry.pathTaught) "علّم المسار من جديد" else "علّم المسار") {
                teach("افتح اللعبة ودوس لحد ما توصل ${entry.mode.title}، وبعدين $stopPhrase") {
                    AutoRecord.startModeRecord(
                        context, modeId, ModeCatalogue.KIND_PATH, page = HomeActivity.TREE_TAG
                    )
                }
            }
        )
        if (entry.pathTaught) {
            root.addView(button("اختار الوضع ده") { runMode(accountId, modeId) })
            root.addView(button("امسح المسار") {
                GlassDialog.confirm(
                    context,
                    "امسح مسار «${entry.mode.title}»؟",
                    "هيتشال المسار اللي بيوصلك للوضع ده، وهتعلّمه تاني باللعب. مش هينفع ترجع بعد كده.",
                    "امسح"
                ) {
                    ModeCatalogue.clear(context, modeId, ModeCatalogue.KIND_PATH, accountId)
                    render()
                }
            })
        }

        root.addView(sectionHeader("جوه الوضع"))
        root.addView(
            sub(
                if (entry.playTaught) "${Steps.of(entry.play.size)} متعلمة"
                else "مفيش خطوات متعلمة جوه الوضع"
            )
        )
        root.addView(button(if (entry.playTaught) "علّم خطوات جوه الوضع من جديد" else "علّم خطوات جوه الوضع") {
            teach("افتح ${entry.mode.title} ودوس اللي بتحبه، وبعدين $stopPhrase") {
                AutoRecord.startModeRecord(
                    context, modeId, ModeCatalogue.KIND_PLAY, page = HomeActivity.TREE_TAG
                )
            }
        })
        if (entry.playTaught) {
            root.addView(anchorNotes(entry.playNotes))
            root.addView(button("امسح خطوات جوه الوضع") {
                GlassDialog.confirm(
                    context,
                    "امسح خطوات «${entry.mode.title}» جوه الوضع؟",
                    "هتتشال الخطوات اللي علّمتها جوه الوضع. مش هينفع ترجع بعد كده.",
                    "امسح"
                ) {
                    ModeCatalogue.clear(context, modeId, ModeCatalogue.KIND_PLAY, accountId)
                    render()
                }
            })
        }

        // The farms this mode plays in turn, in his order. A mode with none plays its own steps, which is every mode
        // on his phone today, and says so rather than showing an empty section. A farm whose row is not on the phone
        // is named here: the run skips it, and a skip he cannot see is a mode that quietly plays less than he asked.
        if (entry.farms.isNotEmpty()) {
            root.addView(sectionHeader("المزارع"))
            for ((i, farm) in entry.farms.withIndex()) {
                val farmRow = com.fishbot.store.EventRows.get(context, farm.rowId, accountId)
                root.addView(
                    sub(
                        if (farmRow == null) {
                            "${i + 1}. صف مش موجود على الموبايل — هيتعدى لحد ما يرجع"
                        } else {
                            "${i + 1}. ${farmRow.name} — حتى ${farm.ceiling} لفة"
                        }
                    )
                )
            }
            // Which farm it is on right now, in the loop's own words - the same string the banner shows, so the
            // page and the run cannot name two different farms.
            if (com.fishbot.record.ModeRun.running == modeId && com.fishbot.record.ModeRun.status.isNotBlank()) {
                root.addView(sub("شغال دلوقتي: ${com.fishbot.record.ModeRun.status}"))
            }
        }
        root.addView(
            autoPlaySwitch(
                label = "التشغيل جوه الوضع",
                line = if (!entry.playTaught) "محتاج خطوات متعلمة الأول"
                else if (entry.autoPlay) "شغال — البوت بيلعب جوه الوضع بدالك"
                // Not «المسار بيوصلك وبس»: the switch is off and the inside still plays when he presses شغّل,
                // so the words said the opposite of what happens on every mode he owns.
                // And the mode that repeats says so. The switch is about the app walking in on its own; the
                // runs rule is a different fact, and CaptureService enters the farm whenever the mode has one,
                // without asking autoPlay - so on a dungeon one press plays up to the ceiling on its own, and
                // nothing else on this page mentioned it.
                else if (entry.runs != null)
                    "مش هيمشي لوحده — شغّل بيلعب اللي جوّه وبيكرّره لحد ${entry.runs.ceilingUsed()} لفة"
                else "مش هيمشي لوحده — أول ما تدوس شغّل بيلعب اللي جوّه",
                on = entry.autoPlay,
                taught = entry.playTaught,
                missing = "علّم خطوات جوه الوضع الأول",
                onToast = "التشغيل جوه الوضع اتفعّل — ده الجزء اللي بيلعب اللعبة بدالك",
                offToast = if (entry.runs != null)
                    "التشغيل جوه الوضع اتقفل — مش هيمشي لوحده، وشغّل بيدك بيلعب اللي جوّه " +
                        "وبيكرّره لحد ${entry.runs.ceilingUsed()} لفة"
                else "التشغيل جوه الوضع اتقفل — مش هيمشي لوحده، وشغّل بيدك بيلعب اللي جوّه"
            ) { wanted -> ModeCatalogue.setAutoPlay(context, modeId, wanted, accountId) }
        )
    }

    /**
     * The «التشغيل جوه ...» switch, one builder for the row page and the mode page.
     *
     * The two blocks were copies of each other: same row material, same 62x31 switch, same «علّم ... الأول»
     * refusal, same render after the write - and only the words and the store differed. Copies drift: one of them
     * gaining the taught check or losing the render is a switch that lies on one page and not the other, and the
     * audit's own note for this pair is «one switch». The store stays two, because a row's switch and a mode's are
     * written into different files; what must not be two is the control.
     */
    private fun autoPlaySwitch(
        label: String,
        line: String,
        on: Boolean,
        taught: Boolean,
        missing: String,
        onToast: String,
        offToast: String,
        write: (Boolean) -> Unit
    ): LinearLayout {
        val switchRow = LinearLayout(context).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            background = Surface.row(context)
            setPadding(dp(16), dp(8), dp(16), dp(8))
        }
        switchRow.layoutParams = LinearLayout.LayoutParams(
            ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT
        ).apply { topMargin = dp(Rows.GAP_DP) }
        val column = LinearLayout(context).apply { orientation = LinearLayout.VERTICAL }
        column.layoutParams = LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f)
        val title = TextView(context)
        title.text = label
        title.setTextColor(context.getColor(dev.glasskit.R.color.label))
        IosTypography.apply(title, Style.BODY)
        column.addView(title)
        val warning = TextView(context)
        warning.text = line
        warning.setTextColor(
            context.getColor(if (on) dev.glasskit.R.color.orange else dev.glasskit.R.color.secondary)
        )
        IosTypography.apply(warning, Style.CAPTION)
        column.addView(warning)
        switchRow.addView(column)
        val sw = dev.glasskit.GlassSwitch(context)
        sw.layoutParams = LinearLayout.LayoutParams(dp(62), dp(31)).apply { marginStart = dp(12) }
        sw.isEnabled = taught
        sw.setCheckedQuietly(on)
        sw.onCheckedChange { wanted ->
            if (wanted && !taught) {
                sw.setCheckedQuietly(false)
                toast(missing)
            } else {
                write(wanted)
                toast(if (wanted) onToast else offToast)
                render()
            }
        }
        switchRow.addView(sw)
        return switchRow
    }

    /**
     * Says which mode the one run button plays, and starts nothing.
     *
     * The mode request is armed for the next session, which is what the service reads when it starts -
     * the same arming this path did a line before it started the service itself. The start is the
     * button on home.
     */
    private fun runMode(accountId: String, modeId: String) {
        if (CaptureService.running) {
            // In memory only, because the session that is up is the one that consumes it. Stored as well,
            // nothing ever cleared it - the session took the request and the stored copy stayed - so the
            // next session found a pick still armed and played a mode he never asked for then. A pick
            // made while nothing runs is the other case, and that one is stored.
            ModeRun.request(modeId)
            toast("رايح ${ModeCatalogue.entry(context, modeId)?.mode?.name ?: ""}")
            host.closePage()
            return
        }
        // Stored, not armed in memory: an arm nothing consumed outlived the pick and the next session
        // played the mode he never started.
        com.fishbot.store.BotConfigLoader.setRunMode(context, modeId)
        // Last pick wins, and it is symmetric: a mode picked after a row clears the row, the way a row
        // picked after a mode clears the mode. He has one selection in his head at a time, and two
        // stored choices where one silently wins is the defect this round is about. The clearing at the
        // session's start stays as the net.
        com.fishbot.store.BotConfigLoader.setRunEvent(context, "")
        // And the ticks with it. A mode run walks the tree and never reads them, so a tick left
        // standing is a gold box this run ignores and the start after it plays - the same two stored
        // choices as the row pick, cleared the same way. Not in the branch above: that one arms a mode
        // for the session that is up and stores nothing, so the next session's ticks are not its to touch.
        com.fishbot.store.RunPick.clear(context)
        toast("«${ModeCatalogue.entry(context, modeId)?.mode?.name ?: ""}» اتحدد — دوس شغّل من الرئيسية")
        host.closePage()
    }

    /** The package a second tap would adopt, so the adopt is confirmed rather than a reflex. */
    private var adoptConfirm = ""

    private fun eventRow(accountId: String, event: JSONObject): LinearLayout {
        val row = LinearLayout(context).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            background = Surface.row(context)
            setPadding(dp(16), dp(8), dp(16), dp(8))
            isClickable = true
        }
        row.layoutParams = LinearLayout.LayoutParams(
            ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT
        ).apply { topMargin = dp(8) }

        val thumb = ImageView(context)
        val entry = event.optString("entry")
        if (entry.isNotBlank()) {
            com.fishbot.capture.FrameStore.decodePath(entry, dp(46))?.let { thumb.setImageBitmap(it) }
        }
        row.addView(thumb, LinearLayout.LayoutParams(dp(46), dp(46)))

        val column = LinearLayout(context).apply { orientation = LinearLayout.VERTICAL }
        column.layoutParams = LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f)
        column.setPadding(dp(10), 0, 0, 0)
        val name = TextView(context)
        val review = event.optString("state") == EventStore.REVIEW
        name.text = event.optString("name", event.optString("id")) + if (review) "  • محل نظر" else ""
        name.setTextColor(context.getColor(if (review) dev.glasskit.R.color.orange else dev.glasskit.R.color.label))
        IosTypography.apply(name, Style.BODY)
        column.addView(name)

        val steps = event.optJSONArray("steps")?.length() ?: 0
        val stats = event.optJSONObject("stats")
        val detail = TextView(context)
        detail.text = Steps.of(steps) + if (stats != null) "  •  نجح ${stats.optInt("ok")}/${stats.optInt("runs")}" else ""
        detail.setTextColor(context.getColor(dev.glasskit.R.color.secondary))
        IosTypography.apply(detail, Style.CAPTION)
        column.addView(detail)
        row.addView(column)

        row.setOnClickListener { open(LEVEL_EVENT, accountId, event.optString("id")) }
        return row
    }

    // ---------------------------------------------------------------- level 3: one event

    /**
     * The row's review, read from its own attempts: one sentence, or nothing when the ledger has
     * nothing to say about this event.
     *
     * Read only. RowReview proposes; nothing here writes a threshold or a picture.
     */
    /**
     * One review line and, when the policy proposed a number, the line that carries it.
     *
     * The proposal was computed and thrown away: [com.fishbot.record.RowReview] named the number and
     * the page printed the sentence about it, so a drifting step could only be repaired by re-teaching
     * it. The proposal travels here so the button under the sentence writes exactly the number the
     * sentence names.
     */
    private data class ReviewLine(
        val text: String,
        val change: com.fishbot.record.RowReview.StepLine?
    )

    private fun reviewLine(
        accountId: String,
        eventId: String,
        event: org.json.JSONObject
    ): ReviewLine? = runCatching {
        val file = com.fishbot.record.RunLedger.file(context)
        if (!file.isFile) return null
        val ledger = file.readText()
        val steps = ArrayList<String>()
        val current = HashMap<String, Double>()
        val budget = HashMap<String, Long>()
        val array = event.optJSONArray("steps")
        if (array != null) {
            for (i in 0 until array.length()) {
                val o = array.optJSONObject(i) ?: continue
                val id = o.optString("id")
                if (id.isBlank()) continue
                steps.add(id)
                val ref = o.optString("ref")
                val taught = if (ref.isNotBlank()) {
                    com.fishbot.store.StepLibrary.get(context, ref)?.threshold ?: 0.0
                } else {
                    // The same expression the runner and the row reader use. Read raw with a 0.0
                    // default, a step with no threshold key was played at the taught bar and described
                    // to the review as 0.0, so the review answered «الحد الحالي مش معروف» about a
                    // number the run had - and for a step stored below the bar it argued from a number
                    // the run never used.
                    com.fishbot.record.MatchThreshold.taught(o.optDouble("threshold", com.fishbot.record.MatchThreshold.STEP))
                }
                current[id] = taught
                // And the wait the run actually gives this step, from the same numbers readStep resolves:
                // it is half the late-timeout floor, and a step that never hit has no other half.
                // The pause is one of those numbers now: WaitBudget's window is measured on the tap base, so a
                // learned wait of 27s on a 14s step with a 6s pause is in force - and read without the pause this
                // clamped it back to 21s, so the review's floor was 12.6s where the run's own history uses 16.2s and
                // it called timeouts late that the run had not waited out.
                budget[id] = com.fishbot.learn.WaitBudget.effectiveFor(
                    o.optLong("timeoutMs", 15000L),
                    o.optLong("waitMs", 0L),
                    o.optLong("timeoutOverrideMs", 0L),
                    o.optInt("waitedMs", 0)
                )
            }
        }
        val review = com.fishbot.record.RowReview.of(
            ledger = ledger,
            event = eventId,
            steps = steps,
            // The label the ledger actually stores (RunLedger writes acct= from
            // AccountStore.activeLabel), not null: passing null meant the review could never narrow,
            // so a row played on two accounts was reviewed as one row's history.
            account = AccountStore.label(context, accountId),
            current = { id -> current[id] ?: 0.0 },
            budget = { id -> budget[id] ?: 0L }
        )
        if (review.attempts == 0) return null
        val change = review.changes.firstOrNull()
        if (change == null) {
            ReviewLine("قراءة السجل: ${Counts.attempts(review.attempts)} — مفيش حاجة تتغير", null)
        } else {
            ReviewLine(
                change.sentence + (if (change.evidence.isNotBlank()) " · ${change.evidence}" else ""),
                change
            )
        }
    }.getOrNull()

    /**
     * Writes the proposed threshold where that step's number actually lives.
     *
     * An inline step keeps its number in the row's own file; a step that borrows its picture keeps it
     * in the library entry it names, and that entry is shared by every row using it - so the id that
     * is written is the ref's, not the row's step id.
     */
    private fun applyThreshold(
        eventId: String,
        event: org.json.JSONObject,
        proposal: com.fishbot.learn.ThresholdPolicy.Proposal
    ) {
        var ref = ""
        val array = event.optJSONArray("steps")
        if (array != null) {
            for (i in 0 until array.length()) {
                val step = array.optJSONObject(i) ?: continue
                if (step.optString("id") != proposal.stepId) continue
                ref = step.optString("ref")
                break
            }
        }
        val ok = if (ref.isNotBlank()) {
            com.fishbot.store.StepLibrary.setThreshold(context, ref, proposal.to)
        } else {
            // Where this event actually lives, not only its window copy: the sentence above reads
            // the file this resolves to, so a number written anywhere else is a press that says
            // «الحد بقى» and leaves the sentence and the button exactly as they were.
            com.fishbot.store.EventStore.setThreshold(context, eventId, proposal.stepId, proposal.to)
        }
        toast(
            if (ok) "الحد بقى ${com.fishbot.learn.ThresholdPolicy.pct(proposal.to)}"
            else "مقدرتش أكتب الحد — الخطوة مش في الحدث"
        )
        // Re-read, so the sentence he is looking at is the one the new number produces.
        render()
    }

    private fun renderEvent(accountId: String, eventId: String) {
        // A read that has not landed is not a missing event. This page is opened fresh from the bar's
        // «الحدث» word every time, so its first frame is always before the read - and it said «الحدث مش
        // موجود», the sentence for a row that is gone, until the name replaced it a moment later. The
        // list made the same split for the same reason.
        val events = eventsOf(accountId)
        if (events == null) {
            root.addView(title(com.fishbot.ui.Rows.loadingText("الحدث")))
            return
        }
        val event = events.firstOrNull { it.optString("id") == eventId }
        if (event == null) {
            root.addView(title("الحدث مش موجود"))
            return
        }
        root.addView(title(event.optString("name", eventId)))
        val review = event.optString("state") == EventStore.REVIEW
        // A benched row is out of automatic runs until its streak is cleared, and the bench is not the
        // review flag: a row can be both, and the bench is the one that keeps it from playing. The page
        // used to read only the flag, so a benched row said «متعلّم وجاهز» while the queue refused it.
        val benched = EventStore.isBenched(context, eventId)
        root.addView(sub(eventStatusLine(benched, review)))
        // What the row's own ledger says, in one sentence with its numbers. The app wrote the evidence
        // and never read it back, so «محل نظر» was a label with no explanation and the answer was
        // always a re-teach of a step the numbers already described.
        reviewLine(accountId, eventId, event)?.let { line ->
            root.addView(sub(line.text))
            // The number the sentence names, on the control that writes it. Only raising: the policy
            // has no verdict that lowers a bar, and a control for it would be a rule nothing supports.
            val proposal = line.change?.proposal
            if (proposal != null) {
                root.addView(
                    button("ارفع الحد لـ${com.fishbot.learn.ThresholdPolicy.pct(proposal.to)}") {
                        applyThreshold(eventId, event, proposal)
                    }
                )
            }
        }

        val entry = event.optString("entry")
        if (entry.isNotBlank()) {
            root.addView(sectionHeader("صورة الحدث على شاشة الأحداث"))
            val image = ImageView(context)
            com.fishbot.capture.FrameStore.decodePath(entry, dp(120))?.let { image.setImageBitmap(it) }
            root.addView(image, LinearLayout.LayoutParams(dp(120), dp(120)).apply { topMargin = dp(8) })
        }

        val steps = event.optJSONArray("steps")
        root.addView(sectionHeader("الخطوات (${steps?.length() ?: 0})"))
        if (steps != null) {
            for (i in 0 until steps.length()) {
                val step = steps.optJSONObject(i) ?: continue
                val row = LinearLayout(context).apply {
                    orientation = LinearLayout.HORIZONTAL
                    gravity = Gravity.CENTER_VERTICAL
                    background = Surface.row(context)
                    setPadding(dp(16), dp(8), dp(16), dp(8))
                }
                row.layoutParams = LinearLayout.LayoutParams(
                    ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT
                ).apply { topMargin = dp(8) }
                val thumb = ImageView(context)
                val path = step.optString("image")
                if (path.isNotBlank()) {
                    com.fishbot.capture.FrameStore.decodePath(path, dp(52))?.let { thumb.setImageBitmap(it) }
                }
                row.addView(thumb, LinearLayout.LayoutParams(dp(52), dp(52)))
                val text = TextView(context)
                text.text = "خطوة ${i + 1} • ${step.optString("action", "tap")}" +
                    if (step.optBoolean("repeat")) " • مكررة" else ""
                text.setTextColor(context.getColor(dev.glasskit.R.color.label))
                IosTypography.apply(text, Style.CAPTION)
                text.setPadding(dp(10), 0, 0, 0)
                row.addView(text)
                root.addView(row)
            }
        }

        val stats = event.optJSONObject("stats")
        root.addView(sectionHeader("النتايج"))
        root.addView(sub(
            if (stats == null) "لسه متشغّلش"
            // Through the app's own rule for an Arabic count: «شغّل 2 مرة» is not Arabic, and this
            // is the row's own page - the one he opens to decide whether to re-teach it.
            else "شغّل ${Counts.times(stats.optInt("runs"))} • نجح ${stats.optInt("ok")} • " +
                "فشل ${stats.optInt("failed")}"
        ))

        if (review || benched) {
            val done = Button(context)
            done.text = "تم — اعتمده"
            done.setTextColor(context.getColor(dev.glasskit.R.color.accent_light))
            done.background = Surface.pill(context)
            done.layoutParams = LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, dp(46)
            ).apply { topMargin = dp(Rows.GAP_DP) }
            done.setOnClickListener {
                // clearBench, not markOk: markOk cleared the flag and the reason but left the failure
                // streak, and the streak is what isBenched reads - so the button said «جاهز» and the
                // queue went on refusing the row. One call that clears the flag, the reason and the
                // streak together, which is the whole of what accepting a row means.
                EventStore.clearBench(context, eventId)
                render()
            }
            root.addView(done)
        }
    }

    // ---------------------------------------------------------------- helpers

    /** Every event file this account has, read straight from its own folder. */
    private fun openMode(accountId: String, modeId: String) {
        NavTrace.begin("تصفح/$LEVEL_MODE", NavTrace.Source.TAP, PageTransition.ENTER_MS, "theme nav_enter", slide = true)
        host.openLevel(LEVEL_MODE, accountId, modeId)
    }

    private fun button(text: String, action: () -> Unit): Button = Button(context).apply {
        this.text = text
        IosTypography.apply(this, Style.CAPTION)
        // One button system: the text is the label colour, not an accent of its own.
        setTextColor(context.getColor(dev.glasskit.R.color.label))
        // The app's one button, not this page's own slab: Surface.button is the shape every page uses,
        // and its numbers live in Surface.ButtonSpec so a second page cannot build a different one.
        background = Surface.button(context)
        minWidth = 0
        minHeight = 0
        setPadding(dp(Surface.ButtonSpec.SIDE_DP), 0, dp(Surface.ButtonSpec.SIDE_DP), 0)
        layoutParams = LinearLayout.LayoutParams(
            ViewGroup.LayoutParams.WRAP_CONTENT, dp(Surface.ButtonSpec.HEIGHT_DP)
        ).apply {
            topMargin = dp(8)
            gravity = android.view.Gravity.CENTER_HORIZONTAL
        }
        setOnClickListener { action() }
    }

    /** The events read for one account, and the folder state they were read at. */
    private class EventList(val stamp: Long, val events: List<JSONObject>)

    private val eventLists = HashMap<String, EventList>()
    private val eventReads = HashSet<String>()

    /**
     * The account's events, read off the main thread.
     *
     * Reading them here - list the folder, read every file, parse every file - happened inside the
     * page's build, which is the tap that opens the door. The first read returns whatever is already
     * cached and starts a worker; when it lands the page renders again. The window rises for 280ms
     * while that happens, so the rows are there before the page is readable.
     *
     * The cache is keyed on the folder's own state, not on a call site remembering to invalidate it:
     * the store writes with an atomic rename, so an added, changed or removed event moves the
     * folder's timestamp or its count. A missed invalidation would show a stale row, and that is the
     * one thing this must not do.
     */
    private fun eventsOf(accountId: String): List<JSONObject>? {
        val dirs = eventDirs(accountId)
        val stamp = dirs.sumOf { it.lastModified() * 31L + (it.list()?.size ?: 0) }
        val cached = eventLists[accountId]
        if (cached != null && cached.stamp == stamp) return cached.events
        if (eventReads.add(accountId)) {
            Thread {
                val read = readEvents(dirs)
                eventReads.remove(accountId)
                eventLists[accountId] = EventList(stamp, read)
                post { if (isAttachedToWindow) render() }
            }.apply { name = "events-read"; isDaemon = true }.start()
        }
        // Null, not an empty list, when this folder has never been read: an empty list is a claim that
        // the account has no events, and the first frame of the page made it before the read that
        // would know had finished - «الأحداث (0)» and «مفيش أحداث متعلّمة في الحساب ده لسه» over his
        // rows, a moment before they appeared. A stale list is still returned as it is: a change
        // should not flash a loading line over a list he is reading.
        return cached?.events
    }

    /** Runs the page's own build again, for a test that needs two of them. */
    fun buildForTest() = render()

    /** How many folder reads have run, for the test that they are off the main thread and cached. */
    @Volatile
    var readCountForTest: Int = 0
        private set

    /** The thread the last folder read ran on: the point of the worker is that it is not the main one. */
    @Volatile
    var lastReadThreadForTest: String = ""
        private set

    /**
     * The folders this page's events come from, in the order the store itself resolves a row.
     *
     * The page read accounts/<id>/events/ and nothing in this build writes there: the recorder's own save() has no
     * caller, and the writer that replaced it writes the row under window/. So on a new install the section said
     * «الأحداث (0)» on a phone with taught events, and teaching put the row where this page never looked.
     *
     * The same four places EventStore resolves, in the same order: the shared rows, this account's rows, the
     * catalogue, and the old folder last as a fallback - an event taught on an older build is still a row, and it
     * must not vanish because it lives where rows used to.
     */
    private fun eventDirs(accountId: String): List<File> = listOf(
        com.fishbot.store.SharedStore.windowDir(context),
        File(com.fishbot.store.AccountStore.dir(context, accountId), "window"),
        com.fishbot.store.GlobalEvents.dir(context),
        AccountStore.eventsDir(context, accountId)
    )

    /**
     * The folders' read: every file, parsed, newest name last, broken files skipped.
     *
     * A row's document is the row file, and its steps are in `play` (or `path` on a row taught only one way), while
     * everything this page reads counts `steps` - so a taught row was listed with a step count of zero. The count is
     * filled from the row's own array rather than left to a second shape of document.
     *
     * Deduped by id, first folder wins: a row that lives in the shared window and also in the old folder is one row,
     * and the live copy is the one the store reads.
     */
    private fun readEvents(dirs: List<File>): List<JSONObject> {
        lastReadThreadForTest = Thread.currentThread().name
        readCountForTest++
        val byId = LinkedHashMap<String, JSONObject>()
        for (dir in dirs) {
            dir.listFiles()?.sortedBy { it.name }?.forEach { file: File ->
                if (!file.isFile || !file.name.endsWith(".json")) return@forEach
                val o = try {
                    JSONObject(file.readText())
                } catch (e: Exception) {
                    // skip a broken file; the rest still show
                    return@forEach
                }
                val id = o.optString("id").ifBlank { file.nameWithoutExtension }
                if (byId.containsKey(id)) return@forEach
                if (o.optJSONArray("steps") == null) {
                    (o.optJSONArray("play") ?: o.optJSONArray("path"))?.let { o.put("steps", it) }
                }
                byId[id] = o
            }
        }
        return byId.values.toList()
    }

    /** The way back, in the app's own row material: a chevron and a word, on every level. */
    /** The one shared back control, on this page's own scroller. */
    /**
     * A heading and its line, floating as one unit over a light haze - the gallery's treatment,
     * on this page's own words.
     */
    private fun installFloatingHeading(heading: android.view.View, line: android.view.View) {
        val d = resources.displayMetrics.density
        val haze = com.fishbot.ui.HazePatch(context).apply { source = contentScroll }
        val unit = android.widget.FrameLayout(context)
        unit.addView(haze, LayoutParams(
            ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT
        ))
        val column = LinearLayout(context).apply {
            orientation = LinearLayout.VERTICAL
            // The circle floats over this corner, so the text is inset past it on both sides: the
            // line can never run underneath it, whatever the longest string turns out to be.
            setPadding(dp(76), 0, dp(76), 0)
            addView(heading)
            addView(line)
        }
        unit.addView(column, LayoutParams(
            ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT
        ).apply { gravity = android.view.Gravity.CENTER })
        addView(unit, LayoutParams(
            ViewGroup.LayoutParams.MATCH_PARENT, dp(96)
        ).apply {
            // The circle owns the top row; the heading starts under it with a small gap.
            gravity = android.view.Gravity.TOP
            topMargin = (58 * d).toInt()
        })
        unit.post { haze.refresh(host.activity) }
    }

    /** The way back, so the window can seat it above its own fog. */
    fun backControl(): android.view.View? = backCircle

    private fun installBackCircle(scroll: android.widget.ScrollView) {
        if (backCircle != null) return
        // The same button every other page wears, not this page's own glass circle. The circle's
        // fill was 12% white, which on a dark page is a disc you can barely see - the chevron read
        // as disabled next to the identical button on the events and gallery pages.
        val back = com.fishbot.ui.FloatingBack.button(context) { closePage() }
        addView(back)
        backCircle = back
    }

    /** Every live number on this page sits in tabular figures, as it does on every other page. */
    private fun figureSweep(v: android.view.View) {
        if (v is TextView && v.text.any { it.isDigit() }) {
            v.fontFeatureSettings = "tnum"
        }
        if (v is ViewGroup) for (i in 0 until v.childCount) figureSweep(v.getChildAt(i))
    }

    /** One step back: the page slides out and the one below is left untouched. */
    private fun closePage(
        source: NavTrace.Source = NavTrace.Source.SYSTEM_BACK
    ) {
        if (closing || host.activity.isFinishing) return
        closing = true
        // One move only. In the deck this is the deck's own settle - the same call the swipe makes,
        // with the same spring and the same timing. In a window there is nothing to override: the
        // window has no animation of its own (Theme.FishBot.Pushed), so the page is gone when the
        // window finishes rather than sliding out over a black frame.
        if (!host.inDeck) {
            // The drop is the page sliding down inside its window - and only a window close has
            // one: on the door the page is a view that is taken out, home never leaves, and the
            // step would be left open with the log calling this exit a page that did not appear.
            if (host.closesWindow) {
                NavTrace.begin("رجوع", source, PageTransition.DROP_MS, "page drop", slide = true)
            }
            host.closePage()
            return
        }
        // In the deck the move is the deck's settle, so the budget is the deck's own back move.
        NavTrace.begin("رجوع", source, PageDeck.backMs(), "deck back")
        host.closePage()
    }

    @Suppress("DEPRECATION")
    fun back() {
        closePage()
    }

    private fun open(level: String, accountId: String?, eventId: String?) {
        NavTrace.begin("تصفح/$level", NavTrace.Source.TAP, PageTransition.ENTER_MS, "theme nav_enter", slide = true)
        host.openLevel(level, accountId, eventId)
    }

    /**
     * The page's name, drawn by the window when the window wears a band.
     *
     * Every one of these is a level's name, including the tree's «ما يراه البوت», which was a
     * heading floating over a haze and is now the name on the bar: one name per screen, and the
     * explanation line under it stays where it was.
     */
    private fun title(text: String): TextView = TextView(context).apply {
        val sink = bandTitle
        if (sink != null) {
            sink(text)
            // The band carries the name; this stands in its place and takes no room.
            visibility = android.view.View.GONE
            layoutParams = LinearLayout.LayoutParams(0, 0)
        }
        this.text = text
        setTextColor(context.getColor(dev.glasskit.R.color.label))
        IosTypography.apply(this, Style.LARGE_TITLE)
        setTypeface(typeface, Typeface.BOLD)
    }

    private fun sub(text: String): TextView = TextView(context).apply {
        this.text = text
        setTextColor(context.getColor(dev.glasskit.R.color.secondary))
        IosTypography.apply(this, Style.CAPTION)
        setPadding(0, dp(4), 0, 0)
    }

    private fun sectionHeader(text: String): TextView = TextView(context).apply {
        this.text = text
        // «مفيش لون خالص»: a heading is not the 303 mark, so it wears the neutral label colour.
        setTextColor(context.getColor(dev.glasskit.R.color.label))
        IosTypography.apply(this, Style.CAPTION)
        setTypeface(typeface, Typeface.BOLD)
        setPadding(0, dp(18), 0, dp(2))
    }

    /** Which part of each press the anchor came from, and which steps are fragile before a run. */
    private fun anchorNotes(notes: List<StepNote>): LinearLayout {
        val column = LinearLayout(context).apply { orientation = LinearLayout.VERTICAL }
        column.layoutParams = LinearLayout.LayoutParams(
            ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT
        ).apply { topMargin = dp(6) }
        for ((i, note) in notes.withIndex()) {
            val line = TextView(context)
            line.text = "${i + 1}. " + (note.note.ifBlank {
                if (note.fragile) "خطوة هشة" else "الجزء الثابت من الصورة"
            })
            line.setTextColor(
                context.getColor(
                    if (note.fragile) dev.glasskit.R.color.orange else dev.glasskit.R.color.secondary
                )
            )
            IosTypography.apply(line, Style.CAPTION)
            column.addView(line)
        }
        return column
    }

    private fun dp(value: Int): Int = (value * resources.displayMetrics.density).toInt()

    companion object {
        /**
         * A start that is still waiting for the system's consent prompt, or for the picture the identity
         * picker returns.
         *
         * The prompt is an activity of the system's, and this page is rebuilt behind it whenever its window is
         * recreated - a turn of the phone, a theme change. These four lived on the view instance, so the answer
         * came back to a page that had armed nothing: the run branch read a null mode and took its "no consent"
         * path over a consent he had just granted, and the identity branches lost the account they were for. A
         * start outlives the view that asked for it, which is why AutoRecord's own awaitingConsent is a static
         * too.
         */
        @Volatile private var pendingMode: String? = null
        @Volatile private var pendingIsRow = false
        @Volatile private var pendingIdentityAccount: String? = null
        @Volatile private var pendingIdentityTeach: String? = null

        const val EXTRA_LEVEL = "level"
        const val EXTRA_ACCOUNT = "account"
        const val EXTRA_EVENT = "event"
        const val LEVEL_ACCOUNT = "account"
        const val LEVEL_EVENT = "event"
        const val LEVEL_MODES = "modes"
        const val LEVEL_TREE = "tree"
        const val LEVEL_ROW = "row"
        const val LEVEL_MODE = "mode"
        const val EXTRA_MODE = "mode"
        private const val REQUEST_IDENTITY = 41

        /**
         * The identity teach's own capture, on a code of its own.
         *
         * It shared 42 with REQUEST_PROJECTION, and onResult asks the projection branch first - so every
         * identity capture landed there: it took the "no consent" path (pendingMode is null for a teach),
         * cleared the row flag, cancelled the mode target and said «من غير إذن التقاط الشاشة مفيش مسار
         * بيتشغل» about a consent he had just granted, and the teach never started. With a row still armed
         * from an earlier cancelled prompt it was worse: that stale row started a run on the identity
         * teach's consent.
         */
        private const val REQUEST_IDENTITY_CAPTURE = 43

        /** The short side a picked identity picture is decoded to: the identity itself is stored at 256. */
        private const val IDENTITY_PICK_PX = 512
        private const val REQUEST_PROJECTION = 42
    }
}

/**
 * The line the event page puts under the event's name.
 *
 * The page read only the review flag, so a row that was benched - out of every automatic run until
 * its failure streak is cleared - still said «متعلّم وجاهز» while the queue refused it. The bench is
 * its own state, and it is the one that stops the row from playing, so it is the one the line names.
 * Pure on its two flags so the four cases can be run without a screen.
 */
internal fun eventStatusLine(benched: Boolean, review: Boolean): String = when {
    benched && review -> "موقوف ومحل نظر — اعتمده تحت عشان يرجع يشتغل"
    benched -> "موقوف — اعتمده تحت عشان يرجع يشتغل"
    review -> "محل نظر — راجعه قبل ما تعتمد عليه"
    else -> "متعلّم وجاهز"
}

/**
 * Said when the rows could not be read, which is not the same state as having none.
 *
 * A fresh install has no rows and says so; a read that threw says this, and the page offers nothing to press
 * because the press is not the fix - the read is.
 */
private const val ROWS_FAILED_LINE = "الصفوف مش مقروءة — القراءة فشلت. اقفل الصفحة وافتحها تاني"
