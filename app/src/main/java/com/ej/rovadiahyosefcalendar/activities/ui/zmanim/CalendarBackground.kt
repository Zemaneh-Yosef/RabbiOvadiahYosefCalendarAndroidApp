package com.ej.rovadiahyosefcalendar.activities.ui.zmanim

import android.graphics.BitmapFactory
import android.graphics.drawable.BitmapDrawable
import android.view.View
import com.ej.rovadiahyosefcalendar.classes.Utils
import kotlinx.coroutines.*
import java.io.File

/** View-scoped. The view's drawable owns the only cached bitmap. All entry points run on main. */
internal class CalendarBackground(private val view: View) {
    private data class Key(val path: String, val modified: Long, val size: Long, val width: Int, val height: Int)

    private var displayed: Key? = null
    private var loading: Job? = null

    fun clear() {
        loading?.cancel()
        loading = null
        if (displayed != null) view.background = null
        displayed = null
    }

    fun load(path: String) {
        if (path.isEmpty()) return clear()
        loading?.cancel()
        val metrics = view.resources.displayMetrics
        val width = metrics.widthPixels.coerceAtLeast(1)
        val height = metrics.heightPixels.coerceAtLeast(1)
        loading = CoroutineScope(Dispatchers.Main.immediate).launch {
            val key = withContext(Dispatchers.IO) {
                val file = File(path)
                Key(path, file.lastModified(), file.length(), width, height)
            }
            if (key == displayed && view.background is BitmapDrawable) return@launch
            val image = withContext(Dispatchers.IO) {
                val options = BitmapFactory.Options().apply { inJustDecodeBounds = true }
                BitmapFactory.decodeFile(path, options)
                ensureActive()
                options.inSampleSize = Utils.calculateInSampleSize(options, width, height)
                options.inJustDecodeBounds = false
                BitmapFactory.decodeFile(path, options)
            }
            // withContext discards a late result if this request was cancelled.
            view.background = image?.let { BitmapDrawable(view.resources, it) }
            displayed = if (image == null) null else key
        }
    }
}
