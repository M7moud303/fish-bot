package com.fishbot

import android.app.Activity
import android.app.Dialog
import android.graphics.Bitmap
import android.os.Bundle
import android.view.View
import android.view.ViewGroup
import android.widget.BaseAdapter
import android.widget.GridView
import android.widget.ImageView
import android.widget.TextView
import java.util.concurrent.Executors

/** In-app grid of the frames recording mode saved, newest first; tap one to see it full size. */
class GalleryActivity : Activity() {

    private lateinit var tvCount: TextView
    private lateinit var tvEmpty: TextView
    private lateinit var grid: GridView

    private val loader = Executors.newFixedThreadPool(2)
    private val frames = ArrayList<Frame>()
    private var adapter: FrameAdapter? = null

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setContentView(R.layout.activity_gallery)

        tvCount = findViewById(R.id.tvCount)
        tvEmpty = findViewById(R.id.tvEmpty)
        grid = findViewById(R.id.gridFrames)

        findViewById<ImageView>(R.id.btnBack).setOnClickListener { finish() }
        findViewById<TextView>(R.id.btnSystemGallery).setOnClickListener {
            FrameStore.openInSystemGallery(this)
        }

        adapter = FrameAdapter()
        grid.adapter = adapter
        grid.setOnItemClickListener { _, _, position, _ ->
            frames.getOrNull(position)?.let { showFullSize(it) }
        }
    }

    override fun onResume() {
        super.onResume()
        load()
    }

    private fun load() {
        loader.execute {
            val found = FrameStore.list(this)
            runOnUiThread {
                frames.clear()
                frames.addAll(found)
                tvCount.text = getString(R.string.gallery_count, frames.size)
                tvEmpty.visibility = if (frames.isEmpty()) View.VISIBLE else View.GONE
                grid.visibility = if (frames.isEmpty()) View.GONE else View.VISIBLE
                adapter?.notifyDataSetChanged()
            }
        }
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
            val view = convertView
                ?: layoutInflater.inflate(R.layout.item_frame, parent, false)
            val thumb = view as ImageView
            val frame = frames[position]
            thumb.tag = frame.uri.toString()
            thumb.setImageDrawable(null)
            loader.execute {
                val bmp: Bitmap? = FrameStore.decode(this@GalleryActivity, frame, 320)
                runOnUiThread {
                    if (bmp != null && thumb.tag == frame.uri.toString()) {
                        thumb.setImageBitmap(bmp)
                    }
                }
            }
            return view
        }
    }
}
