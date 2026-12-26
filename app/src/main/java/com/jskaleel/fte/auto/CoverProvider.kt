package com.jskaleel.fte.auto

import android.content.ContentProvider
import android.content.ContentValues
import android.content.Context
import android.database.Cursor
import android.net.Uri
import android.os.ParcelFileDescriptor
import android.util.Log
import com.jskaleel.fte.core.model.ImageType
import com.jskaleel.fte.core.model.toImage
import com.jskaleel.fte.data.source.local.entity.DownloadedBookEntity
import dagger.hilt.android.EntryPointAccessors
import kotlinx.coroutines.runBlocking
import okhttp3.HttpUrl
import okhttp3.HttpUrl.Companion.toHttpUrlOrNull
import okhttp3.Request
import java.io.File
import java.io.FileNotFoundException
import java.io.IOException
import java.io.InputStream
import java.io.OutputStream
import java.security.MessageDigest

/**
 * Serves book covers to car screens as `content://<app>.carcovers/cover/<bookId>`, because cars can't read web URLs.
 * Each cover is downloaded once into the cache. Not exported: the reader grants the car each URI it shows.
 */
class CoverProvider : ContentProvider() {

    private val deps: AutoEntryPoint by lazy {
        EntryPointAccessors.fromApplication(
            checkNotNull(context).applicationContext,
            AutoEntryPoint::class.java
        )
    }

    override fun onCreate(): Boolean = true

    override fun openFile(uri: Uri, mode: String): ParcelFileDescriptor {
        if (mode != "r") throw SecurityException("Covers are read-only")
        val file = uri.pathSegments
            .takeIf { it.size == 2 && it[0] == COVER }
            ?.let { coverFile(bookId = it[1]) }
            ?: throw FileNotFoundException(uri.toString())
        return ParcelFileDescriptor.open(file, ParcelFileDescriptor.MODE_READ_ONLY)
    }

    /** Runs on a binder thread, never the main thread, so blocking is fine. */
    private fun coverFile(bookId: String): File? {
        val url = runBlocking { deps.downloadedBooks().get(bookId) }?.coverUrl() ?: return null
        val cached = File(checkNotNull(context).cacheDir, "$CACHE_DIR/${sha1(url.toString())}")
        return try {
            if (!cached.isFile) download(url, cached)
            cached
        } catch (e: IOException) {
            Log.w(TAG, "Couldn't fetch the cover of $bookId", e)
            null
        }
    }

    private fun download(url: HttpUrl, target: File) {
        val dir = checkNotNull(target.parentFile).apply { mkdirs() }
        // A file of its own: the car can ask for the same cover twice at once.
        val partial = File.createTempFile("cover", ".part", dir)
        try {
            deps.okHttpClient().newCall(Request.Builder().url(url).build()).execute().use { response ->
                val body = response.body?.takeIf { response.isSuccessful }
                    ?: throw IOException("HTTP ${response.code}")
                partial.outputStream().use { output -> body.byteStream().copyLimited(output) }
            }
            if (!partial.renameTo(target)) throw IOException("Couldn't keep the cover")
        } finally {
            partial.delete()
        }
    }

    private fun InputStream.copyLimited(output: OutputStream) {
        val buffer = ByteArray(DEFAULT_BUFFER_SIZE)
        var total = 0L
        var read = read(buffer)
        while (read >= 0) {
            total += read
            if (total > MAX_COVER_BYTES) throw IOException("Cover too large")
            output.write(buffer, 0, read)
            read = read(buffer)
        }
    }

    override fun getType(uri: Uri): String = "image/*"

    override fun query(
        uri: Uri,
        projection: Array<out String>?,
        selection: String?,
        selectionArgs: Array<out String>?,
        sortOrder: String?,
    ): Cursor? = null

    override fun insert(uri: Uri, values: ContentValues?): Uri? = null

    override fun update(uri: Uri, values: ContentValues?, selection: String?, selectionArgs: Array<out String>?) = 0

    override fun delete(uri: Uri, selection: String?, selectionArgs: Array<out String>?) = 0

    companion object {
        private const val TAG = "CoverProvider"
        private const val COVER = "cover"
        private const val CACHE_DIR = "car_covers"
        private const val MAX_COVER_BYTES = 5L * 1024 * 1024

        /** The cover of [book] for a car, or null when it has none. */
        fun uriFor(context: Context, book: DownloadedBookEntity): Uri? {
            if (book.coverUrl() == null) return null
            return Uri.Builder()
                .scheme("content")
                .authority("${context.packageName}.carcovers")
                .appendPath(COVER)
                .appendPath(book.bookId)
                .build()
        }

        private fun DownloadedBookEntity.coverUrl(): HttpUrl? =
            (image.toImage() as? ImageType.NetworkImage)?.url?.toHttpUrlOrNull()

        private fun sha1(text: String): String = MessageDigest.getInstance("SHA-1")
            .digest(text.toByteArray())
            .joinToString("") { "%02x".format(it) }
    }
}
