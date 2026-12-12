package app.tunebox.core.player

import android.content.Context
import android.graphics.Bitmap
import android.net.Uri
import androidx.annotation.OptIn
import androidx.media3.common.util.BitmapLoader
import androidx.media3.common.util.UnstableApi
import androidx.media3.datasource.DataSourceBitmapLoader
import com.google.common.util.concurrent.Futures
import com.google.common.util.concurrent.ListenableFuture
import com.google.common.util.concurrent.MoreExecutors

/**
 * A cover as a centred square, never squeezed. Video thumbnails are wide, and many have black
 * bars baked in (4:3 thumbnails of 16:9 videos, widescreen films in 16:9 ones): the bars are
 * trimmed off first, then the middle is cut out.
 */
internal fun squareCover(source: Bitmap): Bitmap {
    val bitmap = if (source.config == Bitmap.Config.HARDWARE) source.copy(Bitmap.Config.ARGB_8888, false) else source
    // Only wide pictures have bars: a square cover on a black background keeps its edges.
    val (top, bottom) = if (bitmap.width > bitmap.height) letterbox(bitmap) else 0 to 0
    val height = bitmap.height - top - bottom
    val side = minOf(bitmap.width, height)
    if (side == bitmap.width && side == bitmap.height) return bitmap
    return Bitmap.createBitmap(bitmap, (bitmap.width - side) / 2, top + (height - side) / 2, side, side)
}

/** How many near-black rows a thumbnail has at its top and bottom: (0, 0) if it has no bars. */
private fun letterbox(bitmap: Bitmap): Pair<Int, Int> {
    val row = IntArray(bitmap.width)
    fun dark(y: Int): Boolean {
        bitmap.getPixels(row, 0, bitmap.width, 0, y, bitmap.width, 1)
        return row.all { pixel ->
            (pixel shr 16 and 0xff) < DARK && (pixel shr 8 and 0xff) < DARK && (pixel and 0xff) < DARK
        }
    }
    val most = bitmap.height / 4
    var top = 0
    while (top < most && dark(top)) top++
    var bottom = 0
    while (bottom < most && dark(bitmap.height - 1 - bottom)) bottom++
    // Bars come in pairs: a picture that's only dark along one edge keeps it.
    return if (top >= MIN_BAR && bottom >= MIN_BAR) top to bottom else 0 to 0
}

/** Below this in every channel, a pixel counts as black (JPEG noise keeps bars from being 0). */
private const val DARK = 28

/** Thinner than this isn't a bar, just a dark edge. */
private const val MIN_BAR = 4

/**
 * The session's image loader, squaring every cover it loads: the notification, the lock
 * screen, the widgets and the car's Now Playing all show it.
 */
@OptIn(UnstableApi::class)
internal class SquareBitmapLoader(context: Context) : BitmapLoader {
    private val inner = DataSourceBitmapLoader.Builder(context).build()

    override fun supportsMimeType(mimeType: String) = inner.supportsMimeType(mimeType)

    override fun decodeBitmap(data: ByteArray): ListenableFuture<Bitmap> = squared(inner.decodeBitmap(data))

    override fun loadBitmap(uri: Uri): ListenableFuture<Bitmap> = squared(inner.loadBitmap(uri))

    private fun squared(loading: ListenableFuture<Bitmap>): ListenableFuture<Bitmap> =
        Futures.transform(loading, ::squareCover, MoreExecutors.directExecutor())
}
