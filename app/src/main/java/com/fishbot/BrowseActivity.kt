package com.fishbot

import android.app.Activity
import android.app.AlertDialog
import android.content.Intent
import android.graphics.BitmapFactory
import android.graphics.Typeface
import android.os.Bundle
import android.view.Gravity
import android.view.ViewGroup
import android.widget.Button
import android.widget.ImageView
import android.widget.LinearLayout
import android.widget.ScrollView
import android.widget.TextView
import org.json.JSONObject
import java.io.File

/**
 * Where everything the bot has stored can be walked: accounts, then the events of one account,
 * then one event's own image, steps and history. Browsing only; nothing here changes a run.
 */
class BrowseActivity : Activity() {

    private lateinit var root: LinearLayout
    private var pendingIdentityAccount: String? = null

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        val scroll = ScrollView(this)
        scroll.setBackgroundColor(getColor(dev.glasskit.R.color.bg))
        root = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(dp(16), dp(28), dp(16), dp(40))
        }
        scroll.addView(root)
        setContentView(scroll)
        render()
    }

    private fun render() {
        root.removeAllViews()
        val level = intent.getStringExtra(EXTRA_LEVEL) ?: LEVEL_ACCOUNTS
        when (level) {
            LEVEL_ACCOUNT -> renderAccount(intent.getStringExtra(EXTRA_ACCOUNT) ?: AccountStore.active(this))
            LEVEL_EVENT -> renderEvent(
                intent.getStringExtra(EXTRA_ACCOUNT) ?: AccountStore.active(this),
                intent.getStringExtra(EXTRA_EVENT) ?: ""
            )
            else -> renderAccounts()
        }
    }

    // ---------------------------------------------------------------- level 1: accounts

    private fun renderAccounts() {
        root.addView(title("الحسابات"))
        root.addView(sub("كل حساب بيفتح أحداثه وتقدمه لوحده"))
        // A real grid: equal cells, a fixed number of columns, and as many rows as the accounts
        // need. One horizontal row with a weight per account is what squeezed twenty accounts into
        // thin overlapping bars.
        val count = AccountStore.count(this)
        val columns = 3
        val gap = dp(12)
        val cellWidth = ((resources.displayMetrics.widthPixels - dp(32) - gap * (columns - 1)) / columns)
            .coerceAtLeast(dp(72))
        val grid = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL }
        root.addView(grid, LinearLayout.LayoutParams(
            ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT
        ).apply { topMargin = dp(14) })

        var row: LinearLayout? = null
        for (number in 1..count) {
            val column = (number - 1) % columns
            if (column == 0) {
                row = LinearLayout(this).apply { orientation = LinearLayout.HORIZONTAL }
                grid.addView(row, LinearLayout.LayoutParams(
                    ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT
                ).apply { if (number > 1) topMargin = gap })
            }
            val tile = accountTile("acc$number")
            val params = LinearLayout.LayoutParams(cellWidth, dp(132))
            if (column > 0) params.marginStart = gap
            row?.addView(tile, params)
        }
        val add = Button(this)
        add.text = "+"
        add.textSize = 16f
        add.setTextColor(getColor(dev.glasskit.R.color.accent_light))
        add.setBackgroundResource(dev.glasskit.R.drawable.bg_chip)
        add.layoutParams = LinearLayout.LayoutParams(
            ViewGroup.LayoutParams.MATCH_PARENT, dp(46)
        ).apply { topMargin = dp(12) }
        add.setOnClickListener {
            AccountStore.add(this)
            render()
        }
        root.addView(add)
    }

    private fun accountTile(accountId: String): android.widget.FrameLayout {
        val tile = android.widget.FrameLayout(this).apply {
            setBackgroundResource(dev.glasskit.R.drawable.bg_row)
            isClickable = true
        }
        val column = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            gravity = Gravity.CENTER
            setPadding(dp(6), dp(22), dp(6), dp(10))
        }
        tile.addView(column, android.widget.FrameLayout.LayoutParams(
            ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT
        ))
        val identity = AccountStore.identityFile(this, accountId)
        if (identity.isFile) {
            val badge = ImageView(this)
            BitmapFactory.decodeFile(identity.absolutePath)?.let { badge.setImageBitmap(it) }
            column.addView(badge, LinearLayout.LayoutParams(dp(44), dp(44)))
        } else {
            // No identity taught yet: the number in a glass circle, never a system icon.
            val number = TextView(this)
            number.text = accountId.removePrefix("acc")
            number.setTextColor(getColor(dev.glasskit.R.color.accent_light))
            number.textSize = 18f
            number.setTypeface(number.typeface, Typeface.BOLD)
            number.gravity = Gravity.CENTER
            number.setBackgroundResource(dev.glasskit.R.drawable.bg_circle_soft)
            column.addView(number, LinearLayout.LayoutParams(dp(44), dp(44)))
        }

        val label = TextView(this)
        label.text = AccountStore.label(this, accountId)
        label.setTextColor(getColor(dev.glasskit.R.color.label))
        label.textSize = 13f
        label.setTypeface(label.typeface, Typeface.BOLD)
        label.gravity = Gravity.CENTER
        column.addView(label)

        val events = eventsOf(accountId)
        val info = TextView(this)
        info.text = "${events.size} حدث"
        info.setTextColor(getColor(dev.glasskit.R.color.secondary))
        info.textSize = 11f
        info.gravity = Gravity.CENTER
        column.addView(info)

        tile.setOnClickListener { open(LEVEL_ACCOUNT, accountId, null) }

        // The account's own menu: rename, pick its icon, or remove it. Small and in the corner, so
        // the tile itself stays one big target for opening the account.
        val menu = TextView(this).apply {
            text = "⋯"
            textSize = 15f
            setTextColor(getColor(dev.glasskit.R.color.label))
            gravity = Gravity.CENTER
            setBackgroundResource(dev.glasskit.R.drawable.bg_circle_soft)
            isClickable = true
            contentDescription = "خيارات الحساب"
        }
        menu.setOnClickListener { accountMenu(accountId) }
        tile.addView(menu, android.widget.FrameLayout.LayoutParams(dp(28), dp(28)).apply {
            gravity = Gravity.TOP or Gravity.END
            marginEnd = dp(6)
            topMargin = dp(6)
        })
        return tile
    }

    /** Rename, choose the icon, or delete — the only place an account can be changed. */
    private fun accountMenu(accountId: String) {
        val items = arrayOf("إعادة تسمية", "اختيار صورة الحساب", "حذف الحساب")
        AlertDialog.Builder(this)
            .setTitle(AccountStore.label(this, accountId))
            .setItems(items) { _, which ->
                when (which) {
                    0 -> renameAccount(accountId)
                    1 -> pickIdentity(accountId)
                    else -> confirmDelete(accountId)
                }
            }
            .setNegativeButton("إلغاء", null)
            .show()
    }

    private fun renameAccount(accountId: String) {
        val input = android.widget.EditText(this).apply {
            setText(AccountStore.label(this@BrowseActivity, accountId))
            setSelection(text.length)
            setTextColor(getColor(dev.glasskit.R.color.label))
            setHintTextColor(getColor(dev.glasskit.R.color.secondary))
            inputType = android.text.InputType.TYPE_CLASS_TEXT
        }
        AlertDialog.Builder(this)
            .setTitle("اسم الحساب")
            .setView(input)
            .setPositiveButton("احفظ") { _, _ ->
                AccountStore.setLabel(this, accountId, input.text.toString())
                render()
            }
            .setNegativeButton("إلغاء", null)
            .show()
    }

    private fun pickIdentity(accountId: String) {
        pendingIdentityAccount = accountId
        val intent = Intent(Intent.ACTION_GET_CONTENT).apply { type = "image/*" }
        try {
            startActivityForResult(intent, REQUEST_IDENTITY)
        } catch (e: Exception) {
            toast("مفيش تطبيق صور متاح")
        }
    }

    private fun confirmDelete(accountId: String) {
        val label = AccountStore.label(this, accountId)
        AlertDialog.Builder(this)
            .setTitle("حذف $label؟")
            .setMessage("هيتشال معاه كل أحداثه وصوره وتقدمه. مش هينفع ترجع بعد كده.")
            .setPositiveButton("احذف") { _, _ ->
                AccountStore.remove(this, accountId)
                toast("$label اتشال")
                render()
            }
            .setNegativeButton("إلغاء", null)
            .show()
    }

    private fun toast(text: String) {
        android.widget.Toast.makeText(this, text, android.widget.Toast.LENGTH_SHORT).show()
    }

    override fun onActivityResult(requestCode: Int, resultCode: Int, data: Intent?) {
        super.onActivityResult(requestCode, resultCode, data)
        if (requestCode != REQUEST_IDENTITY || resultCode != RESULT_OK) return
        val account = pendingIdentityAccount ?: return
        val uri = data?.data ?: return
        try {
            val bitmap = contentResolver.openInputStream(uri)?.use { android.graphics.BitmapFactory.decodeStream(it) }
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
            val scaled = android.graphics.Bitmap.createScaledBitmap(square, 256, 256, true)
            val out = java.io.ByteArrayOutputStream()
            scaled.compress(android.graphics.Bitmap.CompressFormat.PNG, 100, out)
            if (AccountStore.saveIdentity(this, account, out)) {
                toast("صورة الحساب اتحفظت")
            } else {
                toast("مش قادر أحفظ الصورة")
            }
            render()
        } catch (e: Exception) {
            toast("الصورة مش مقروءة")
        }
    }

    // ---------------------------------------------------------------- level 2: one account

    private fun renderAccount(accountId: String) {
        root.addView(back("الحسابات") { open(LEVEL_ACCOUNTS, null, null) })
        root.addView(title(AccountStore.label(this, accountId)))
        val identity = if (AccountStore.hasIdentity(this, accountId)) "الحساب متعلّم من الشاشة" else "الحساب مش متعلّم — علّمه من الصفحة الرئيسية"
        root.addView(sub(identity))

        val events = eventsOf(accountId)
        root.addView(sectionHeader("الأحداث (${events.size})"))
        if (events.isEmpty()) {
            root.addView(sub("مفيش أحداث متعلّمة في الحساب ده لسه — سجّل حدث من الصفحة الرئيسية"))
            return
        }
        for (event in events) {
            root.addView(eventRow(accountId, event))
        }
    }

    private fun eventRow(accountId: String, event: JSONObject): LinearLayout {
        val row = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            setBackgroundResource(dev.glasskit.R.drawable.bg_row)
            setPadding(dp(12), dp(10), dp(12), dp(10))
            isClickable = true
        }
        row.layoutParams = LinearLayout.LayoutParams(
            ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT
        ).apply { topMargin = dp(8) }

        val thumb = ImageView(this)
        val entry = event.optString("entry")
        if (entry.isNotBlank()) {
            BitmapFactory.decodeFile(entry)?.let { thumb.setImageBitmap(it) }
        }
        row.addView(thumb, LinearLayout.LayoutParams(dp(46), dp(46)))

        val column = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL }
        column.layoutParams = LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f)
        column.setPadding(dp(10), 0, 0, 0)
        val name = TextView(this)
        val review = event.optString("state") == EventStore.REVIEW
        name.text = event.optString("name", event.optString("id")) + if (review) "  • محل نظر" else ""
        name.setTextColor(getColor(if (review) dev.glasskit.R.color.orange else dev.glasskit.R.color.label))
        name.textSize = 14f
        column.addView(name)

        val steps = event.optJSONArray("steps")?.length() ?: 0
        val stats = event.optJSONObject("stats")
        val detail = TextView(this)
        detail.text = "$steps خطوة" + if (stats != null) "  •  نجح ${stats.optInt("ok")}/${stats.optInt("runs")}" else ""
        detail.setTextColor(getColor(dev.glasskit.R.color.secondary))
        detail.textSize = 11f
        column.addView(detail)
        row.addView(column)

        row.setOnClickListener { open(LEVEL_EVENT, accountId, event.optString("id")) }
        return row
    }

    // ---------------------------------------------------------------- level 3: one event

    private fun renderEvent(accountId: String, eventId: String) {
        root.addView(back(AccountStore.label(this, accountId)) { open(LEVEL_ACCOUNT, accountId, null) })
        val event = eventsOf(accountId).firstOrNull { it.optString("id") == eventId }
        if (event == null) {
            root.addView(title("الحدث مش موجود"))
            return
        }
        root.addView(title(event.optString("name", eventId)))
        val review = event.optString("state") == EventStore.REVIEW
        root.addView(sub(if (review) "محل نظر — راجعه قبل ما تعتمد عليه" else "متعلّم وجاهز"))

        val entry = event.optString("entry")
        if (entry.isNotBlank()) {
            root.addView(sectionHeader("صورة الحدث على شاشة الأحداث"))
            val image = ImageView(this)
            BitmapFactory.decodeFile(entry)?.let { image.setImageBitmap(it) }
            root.addView(image, LinearLayout.LayoutParams(dp(120), dp(120)).apply { topMargin = dp(8) })
        }

        val steps = event.optJSONArray("steps")
        root.addView(sectionHeader("الخطوات (${steps?.length() ?: 0})"))
        if (steps != null) {
            for (i in 0 until steps.length()) {
                val step = steps.optJSONObject(i) ?: continue
                val row = LinearLayout(this).apply {
                    orientation = LinearLayout.HORIZONTAL
                    gravity = Gravity.CENTER_VERTICAL
                    setBackgroundResource(dev.glasskit.R.drawable.bg_row)
                    setPadding(dp(12), dp(8), dp(12), dp(8))
                }
                row.layoutParams = LinearLayout.LayoutParams(
                    ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT
                ).apply { topMargin = dp(8) }
                val thumb = ImageView(this)
                val path = step.optString("image")
                if (path.isNotBlank()) BitmapFactory.decodeFile(path)?.let { thumb.setImageBitmap(it) }
                row.addView(thumb, LinearLayout.LayoutParams(dp(52), dp(52)))
                val text = TextView(this)
                text.text = "خطوة ${i + 1} • ${step.optString("action", "tap")}" +
                    if (step.optBoolean("repeat")) " • مكررة" else ""
                text.setTextColor(getColor(dev.glasskit.R.color.label))
                text.textSize = 13f
                text.setPadding(dp(10), 0, 0, 0)
                row.addView(text)
                root.addView(row)
            }
        }

        val stats = event.optJSONObject("stats")
        root.addView(sectionHeader("النتايج"))
        root.addView(sub(
            if (stats == null) "لسه متشغّلش"
            else "شغّل ${stats.optInt("runs")} مرة • نجح ${stats.optInt("ok")} • فشل ${stats.optInt("failed")}"
        ))

        if (review) {
            val done = Button(this)
            done.text = "تم — اعتمده"
            done.setTextColor(getColor(dev.glasskit.R.color.accent_light))
            done.setBackgroundResource(dev.glasskit.R.drawable.bg_chip)
            done.layoutParams = LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, dp(46)
            ).apply { topMargin = dp(12) }
            done.setOnClickListener {
                EventStore.markOk(this, eventId)
                render()
            }
            root.addView(done)
        }
    }

    // ---------------------------------------------------------------- helpers

    /** Every event file this account has, read straight from its own folder. */
    private fun eventsOf(accountId: String): List<JSONObject> {
        val dir = AccountStore.eventsDir(this, accountId)
        val out = ArrayList<JSONObject>()
        dir.listFiles()?.sortedBy { it.name }?.forEach { file: File ->
            try {
                out.add(JSONObject(file.readText()))
            } catch (e: Exception) {
                // skip a broken file; the rest still show
            }
        }
        return out
    }

    private fun open(level: String, accountId: String?, eventId: String?) {
        val next = Intent(this, BrowseActivity::class.java)
            .putExtra(EXTRA_LEVEL, level)
        if (accountId != null) next.putExtra(EXTRA_ACCOUNT, accountId)
        if (eventId != null) next.putExtra(EXTRA_EVENT, eventId)
        startActivity(next)
    }

    private fun title(text: String): TextView = TextView(this).apply {
        this.text = text
        setTextColor(getColor(dev.glasskit.R.color.label))
        textSize = 26f
        setTypeface(typeface, Typeface.BOLD)
    }

    private fun sub(text: String): TextView = TextView(this).apply {
        this.text = text
        setTextColor(getColor(dev.glasskit.R.color.secondary))
        textSize = 12f
        setPadding(0, dp(4), 0, 0)
    }

    private fun sectionHeader(text: String): TextView = TextView(this).apply {
        this.text = text
        setTextColor(getColor(dev.glasskit.R.color.accent_light))
        textSize = 12f
        setTypeface(typeface, Typeface.BOLD)
        setPadding(0, dp(18), 0, dp(2))
    }

    private fun back(label: String, action: () -> Unit): Button = Button(this).apply {
        text = "‹ $label"
        textSize = 12f
        setTextColor(getColor(dev.glasskit.R.color.accent_light))
        setBackgroundResource(dev.glasskit.R.drawable.bg_chip)
        minWidth = 0
        minHeight = 0
        layoutParams = LinearLayout.LayoutParams(
            ViewGroup.LayoutParams.WRAP_CONTENT, dp(36)
        )
        setOnClickListener { action() }
    }

    private fun dp(value: Int): Int = (value * resources.displayMetrics.density).toInt()

    companion object {
        const val EXTRA_LEVEL = "level"
        const val EXTRA_ACCOUNT = "account"
        const val EXTRA_EVENT = "event"
        const val LEVEL_ACCOUNTS = "accounts"
        const val LEVEL_ACCOUNT = "account"
        const val LEVEL_EVENT = "event"
        private const val REQUEST_IDENTITY = 41
    }
}
