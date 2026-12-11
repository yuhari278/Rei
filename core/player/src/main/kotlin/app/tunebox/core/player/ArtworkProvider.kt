package app.tunebox.core.player

import android.content.ContentProvider
import android.content.ContentValues
import android.content.Context
import android.database.Cursor
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.net.Uri
import android.os.ParcelFileDescriptor
import okhttp3.OkHttpClient
import okhttp3.Request
import org.koin.core.component.KoinComponent
import org.koin.core.component.inject
import java.io.File
import java.io.FileNotFoundException
import java.security.MessageDigest

/**
 * Album art for Android Auto: car screens load browse artwork only from content URIs, so
 * this serves YouTube's thumbnails from a small disk cache, fetching them on first use.
 * Read-only, and only for YouTube's image hosts, so other apps can't use it to fetch anything else.
 */
class ArtworkProvider : ContentProvider(), KoinComponent {
    private val http: OkHttpClient by inject()

    override fun onCreate() = true

    override fun openFile(uri: Uri, mode: String): ParcelFileDescriptor {
        if (mode != "r") throw SecurityException("read-only")
        val url = uri.getQueryParameter(PARAM_URL) ?: throw FileNotFoundException(uri.toString())
        val parsed = Uri.parse(url)
        if (parsed.scheme != "https" || !isYouTubeImageHost(parsed.host)) throw FileNotFoundException(url)
        val dir = File(checkNotNull(context).cacheDir, "artwork").apply { mkdirs() }
        val file = File(dir, sha1("$SHAPE:$url"))
        if (!file.exists()) {
            download(url, file)
            trim(dir)
        }
        return ParcelFileDescriptor.open(file, ParcelFileDescriptor.MODE_READ_ONLY)
    }

    private fun download(url: String, file: File) {
        val part = File(file.parentFile, "${file.name}.part")
        http.newCall(Request.Builder().url(url).build()).execute().use { response ->
            val body = response.body
            if (!response.isSuccessful || body == null) throw FileNotFoundException("$url: HTTP ${response.code}")
            part.outputStream().use { body.byteStream().copyTo(it) }
        }
        squareInPlace(part)
        if (!part.renameTo(file)) part.delete()
    }

    /**
     * Car screens fit covers into square tiles by squeezing them, so wide video thumbnails
     * are cropped to a centred square first. Left as it came if it can't be decoded.
     */
    private fun squareInPlace(file: File) {
        val decoded = BitmapFactory.decodeFile(file.path) ?: return
        val square = squareCover(decoded)
        if (square === decoded) return
        file.outputStream().use { square.compress(Bitmap.CompressFormat.JPEG, 90, it) }
    }

    /** Keep the newest [MAX_FILES] images. */
    private fun trim(dir: File) {
        val files = dir.listFiles()?.filter { it.isFile && !it.name.endsWith(".part") } ?: return
        if (files.size <= MAX_FILES) return
        files.sortedBy { it.lastModified() }.take(files.size - MAX_FILES).forEach { it.delete() }
    }

    override fun getType(uri: Uri) = "image/jpeg"

    override fun query(uri: Uri, p: Array<out String>?, s: String?, a: Array<out String>?, o: String?): Cursor? = null

    override fun insert(uri: Uri, values: ContentValues?): Uri? = null

    override fun update(uri: Uri, values: ContentValues?, s: String?, a: Array<out String>?) = 0

    override fun delete(uri: Uri, s: String?, a: Array<out String>?) = 0

    companion object {
        private const val PARAM_URL = "url"

        /**
         * How covers are cut, in their address and cache name: raise it when that changes, so
         * car screens and the disk cache drop the covers cut the old way.
         */
        private const val SHAPE = "square-2"
        private const val MAX_FILES = 400

        fun authority(context: Context) = "${context.packageName}.artwork"

        fun uri(authority: String, imageUrl: String): Uri = Uri.Builder()
            .scheme("content")
            .authority(authority)
            .appendPath(SHAPE)
            .appendQueryParameter(PARAM_URL, imageUrl)
            .build()

        internal fun isYouTubeImageHost(host: String?): Boolean = host != null && (
            host == "i.ytimg.com" || host.endsWith(".ytimg.com") ||
                host.endsWith(".googleusercontent.com") || host.endsWith(".ggpht.com")
            )

        private fun sha1(text: String): String =
            MessageDigest.getInstance("SHA-1").digest(text.toByteArray()).joinToString("") { "%02x".format(it) }
    }
}
