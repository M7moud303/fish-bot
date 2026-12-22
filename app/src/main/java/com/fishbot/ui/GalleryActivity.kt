package com.fishbot.ui

import com.fishbot.capture.*
import com.fishbot.record.*
import com.fishbot.safety.*
import com.fishbot.store.*
import com.fishbot.R

import android.app.Activity
import android.app.AlertDialog
import android.app.Dialog
import android.content.Intent
import android.content.IntentSender
import android.graphics.Bitmap
import android.os.Bundle
import android.util.LruCache
import android.view.View
import android.view.ViewGroup
import android.widget.BaseAdapter
import android.widget.GridView
import android.widget.ImageView
import android.widget.TextView
import android.widget.Toast
import java.util.LinkedHashSet
import java.util.concurrent.Executors

/** In-app grid of recorded frames, with multi-select and safe system-mediated deletion. */
class GalleryActivity : Activity() {

    private lateinit var tvCount: TextView
    private lateinit var tvEmpty: TextView
    private lateinit var tvSelectionCount: TextView
    private lateinit var btnClearAll: TextView
    private lateinit var btnDeleteSelected: TextView
    private lateinit var btnCancelSelection: TextView
    private lateinit var grid: GridView

    private val loader = Executors.newFixedThreadPool(2)

    /** Thumbnails already decoded, so scrolling back up never waits for the disk again. */
    private val thumbCache = object : LruCache<String, Bitmap>(
        (Runtime.getRuntime().maxMemory() / 8).toInt()
    ) {
        override fun sizeOf(key: String, value: Bitmap): Int = value.byteCount
    }
    private val frames = ArrayList<Frame>()
    private val selected = LinkedHashSet<android.net.Uri>()
    private var adapter: FrameAdapter? = null
    private var pendingDeleteFrames: List<Frame> = emptyList()
    private var retryDeleteAfterApproval = false
    private var countBeforeDelete = 0

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setContentView(R.layout.activity_gallery)

        tvCount = findViewById(R.id.tvCount)
        tvEmpty = findViewById(R.id.tvEmpty)
        tvSelectionCount = findViewById(R.id.tvSelectionCount)
        btnClearAll = findViewById(R.id.btnClearAll)
        btnDeleteSelected = findViewById(R.id.btnDeleteSelected)
        btnCancelSelection = findViewById(R.id.btnCancelSelection)
        grid = findViewById(R.id.gridFrames)

        findViewById<ImageView>(R.id.btnBack).setOnClickListener { finish() }
        findViewById<TextView>(R.id.btnSystemGallery).setOnClickListener {
            FrameStore.openInSystemGallery(this)
        }
        btnClearAll.setOnClickListener { confirmClearAll() }
        btnDeleteSelected.setOnClickListener { deleteSelected() }
        btnCancelSelection.setOnClickListener { leaveSelectionMode() }

        adapter = FrameAdapter()
        grid.adapter = adapter
        grid.setOnItemClickListener { _, _, position, _ ->
            val frame = frames.getOrNull(position) ?: return@setOnItemClickListener
            if (selected.isNotEmpty()) toggleSelected(frame) else showFullSize(frame)
        }
        grid.setOnItemLongClickListener { _, _, position, _ ->
            frames.getOrNull(position)?.let { frame ->
                if (selected.add(frame.uri)) updateSelectionUi()
            }
            true
        }
        updateSelectionUi()
    }

    override fun onResume() {
        super.onResume()
        load()
    }

    private fun load() {
        loader.execute {
            // Clear-all must include every saved image, not only the display-page limit.
            val found = FrameStore.list(this, Int.MAX_VALUE)
            runOnUiThread {
                frames.clear()
                frames.addAll(found)
                selected.retainAll(frames.map { it.uri }.toSet())
                tvCount.text = getString(R.string.gallery_count, frames.size)
                tvEmpty.visibility = if (frames.isEmpty()) View.VISIBLE else View.GONE
                grid.visibility = if (frames.isEmpty()) View.GONE else View.VISIBLE
                adapter?.notifyDataSetChanged()
                updateSelectionUi()
            }
        }
    }

    private fun toggleSelected(frame: Frame) {
        if (!selected.add(frame.uri)) selected.remove(frame.uri)
        updateSelectionUi()
        adapter?.notifyDataSetChanged()
    }

    private fun updateSelectionUi() {
        val selecting = selected.isNotEmpty()
        tvSelectionCount.text = getString(R.string.gallery_selected_count, selected.size)
        tvSelectionCount.visibility = if (selecting) View.VISIBLE else View.GONE
        btnDeleteSelected.visibility = if (selecting) View.VISIBLE else View.GONE
        btnCancelSelection.visibility = if (selecting) View.VISIBLE else View.GONE
        btnClearAll.visibility = if (frames.isNotEmpty() && !selecting) View.VISIBLE else View.GONE
    }

    private fun leaveSelectionMode() {
        selected.clear()
        updateSelectionUi()
        adapter?.notifyDataSetChanged()
    }

    private fun confirmClearAll() {
        if (frames.isEmpty()) return
        AlertDialog.Builder(this)
            .setTitle(R.string.gallery_clear_title)
            .setMessage(getString(R.string.gallery_clear_confirm, frames.size))
            .setNegativeButton(R.string.gallery_cancel, null)
            .setPositiveButton(R.string.gallery_clear_all) { _, _ ->
                deleteFrames(frames.toList())
            }
            .show()
    }

    private fun deleteSelected() {
        val chosen = frames.filter { it.uri in selected }
        if (chosen.isEmpty()) return
        AlertDialog.Builder(this)
            .setTitle(R.string.gallery_delete_title)
            .setMessage(getString(R.string.gallery_delete_confirm, chosen.size))
            .setNegativeButton(R.string.gallery_cancel, null)
            .setPositiveButton(R.string.gallery_delete) { _, _ -> deleteFrames(chosen) }
            .show()
    }

    private fun deleteFrames(chosen: List<Frame>, preserveCount: Boolean = false) {
        if (chosen.isEmpty()) return
        if (!preserveCount) countBeforeDelete = FrameStore.count(this)
        pendingDeleteFrames = chosen
        loader.execute {
            val result = FrameStore.delete(this, chosen)
            runOnUiThread {
                when (result) {
                    is FrameDeleteResult.Completed -> {
                        pendingDeleteFrames = emptyList()
                        leaveSelectionMode()
                        if (result.failed > 0) {
                            Toast.makeText(this, getString(R.string.gallery_delete_partial, result.deleted, result.failed), Toast.LENGTH_LONG).show()
                        } else {
                            val removed = (countBeforeDelete - FrameStore.count(this)).coerceAtLeast(0)
                            Toast.makeText(this, getString(R.string.gallery_delete_done, removed), Toast.LENGTH_SHORT).show()
                        }
                        load()
                    }
                    is FrameDeleteResult.NeedsApproval -> {
                        retryDeleteAfterApproval = result.retryAfterApproval
                        try {
                            startIntentSenderForResult(
                                result.intentSender, REQUEST_DELETE, null, 0, 0, 0
                            )
                        } catch (e: IntentSender.SendIntentException) {
                            pendingDeleteFrames = emptyList()
                            Toast.makeText(this, R.string.gallery_delete_failed, Toast.LENGTH_LONG).show()
                        }
                    }
                }
            }
        }
    }

    @Deprecated("Used for MediaStore deletion confirmation on Android 10 and 11+")
    override fun onActivityResult(requestCode: Int, resultCode: Int, data: Intent?) {
        super.onActivityResult(requestCode, resultCode, data)
        if (requestCode != REQUEST_DELETE) return
        if (resultCode == RESULT_OK && retryDeleteAfterApproval && pendingDeleteFrames.isNotEmpty()) {
            deleteFrames(pendingDeleteFrames, preserveCount = true)
            return
        }
        val after = FrameStore.count(this)
        val removed = (countBeforeDelete - after).coerceAtLeast(0)
        pendingDeleteFrames = emptyList()
        retryDeleteAfterApproval = false
        leaveSelectionMode()
        if (resultCode == RESULT_OK) {
            Toast.makeText(this, getString(R.string.gallery_delete_done, removed), Toast.LENGTH_SHORT).show()
        }
        load()
    }

    /** Opens one frame full size over black; tap anywhere to close. */
    private fun showFullSize(frame: Frame) {
        val dialog = Dialog(this, android.R.style.Theme_Black_NoTitleBar_Fullscreen)
        val view = ImageView(this).apply {
            layoutParams = ViewGroup.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT
            )
            scaleType = ImageView.ScaleType.FIT_CENTER
            setOnClickListener { dialog.dismiss() }
        }
        dialog.setContentView(view)
        dialog.show()
        loader.execute {
            val bmp = FrameStore.decode(this, frame, 1600)
            runOnUiThread { if (bmp != null && dialog.isShowing) view.setImageBitmap(bmp) }
        }
    }

    override fun onDestroy() {
        super.onDestroy()
        loader.shutdownNow()
    }

    private inner class FrameAdapter : BaseAdapter() {
        override fun getCount(): Int = frames.size
        override fun getItem(position: Int): Frame = frames[position]
        override fun getItemId(position: Int): Long = frames[position].uri.hashCode().toLong()

        override fun getView(position: Int, convertView: View?, parent: ViewGroup?): View {
            val view = convertView ?: layoutInflater.inflate(R.layout.item_frame, parent, false)
            val frame = frames[position]
            val thumb = view.findViewById<ImageView>(R.id.ivThumb)
            val check = view.findViewById<TextView>(R.id.tvSelected)
            val isSelected = frame.uri in selected
            check.visibility = if (isSelected) View.VISIBLE else View.GONE
            thumb.contentDescription = if (isSelected) getString(R.string.gallery_selected) else frame.name
            val key = frame.uri.toString()
            thumb.tag = key
            val cachedThumb = thumbCache.get(key)
            if (cachedThumb != null) {
                thumb.setImageBitmap(cachedThumb)
            } else {
                thumb.setImageDrawable(null)
                loader.execute {
                    val bmp: Bitmap? = thumbCache.get(key)
                        ?: FrameStore.decode(this@GalleryActivity, frame, 320)?.also {
                            thumbCache.put(key, it)
                        }
                    if (bmp != null) {
                        runOnUiThread { if (thumb.tag == key) thumb.setImageBitmap(bmp) }
                    }
                }
            }
            return view
        }
    }

    companion object { private const val REQUEST_DELETE = 4302 }
}
