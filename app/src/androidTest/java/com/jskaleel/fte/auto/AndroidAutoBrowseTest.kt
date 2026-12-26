package com.jskaleel.fte.auto

import android.content.ComponentName
import android.content.Context
import android.os.Bundle
import androidx.media3.common.MediaItem
import androidx.media3.common.Player
import androidx.media3.session.MediaBrowser
import androidx.media3.session.SessionCommand
import androidx.media3.session.SessionResult
import androidx.media3.session.SessionToken
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import com.google.common.util.concurrent.ListenableFuture
import com.jskaleel.fte.data.source.local.dao.DownloadedBookDao
import com.jskaleel.fte.data.source.local.entity.DownloadedBookEntity
import dagger.hilt.android.EntryPointAccessors
import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import java.io.File
import java.util.UUID
import java.util.concurrent.TimeUnit

/**
 * Connects to the reader's media service the way a car does, browses the downloaded books and plays one without the
 * reader screen. Playing needs a Tamil text-to-speech voice on the device.
 */
@RunWith(AndroidJUnit4::class)
class AndroidAutoBrowseTest {
    private val instrumentation = InstrumentationRegistry.getInstrumentation()
    private val context: Context = instrumentation.targetContext
    private val bookId = "auto-test-${UUID.randomUUID()}"
    private val file = File(context.filesDir, "downloads/$bookId.epub")
    private lateinit var books: DownloadedBookDao
    private lateinit var browser: MediaBrowser

    @Before
    fun setUp() {
        books = EntryPointAccessors.fromApplication(context, AutoEntryPoint::class.java).downloadedBooks()
        file.parentFile?.mkdirs()
        instrumentation.context.assets.open("tamil_sample.epub").use { input ->
            file.outputStream().use(input::copyTo)
        }
        runBlocking {
            books.insert(
                DownloadedBookEntity(
                    bookId = bookId,
                    filePath = file.path,
                    author = "Test",
                    category = CATEGORY,
                    title = TITLE,
                    image = "Url:https://example.com/cover.jpg",
                    timestamp = System.currentTimeMillis(),
                )
            )
        }
        val token = SessionToken(context, ComponentName(context, READER_MEDIA_SERVICE))
        browser = MediaBrowser.Builder(context, token).buildAsync().get(TIMEOUT_S, TimeUnit.SECONDS)
    }

    @After
    fun tearDown() {
        if (::browser.isInitialized) {
            instrumentation.runOnMainSync {
                browser.stop()
                browser.release()
            }
        }
        runBlocking { books.delete(bookId) }
        file.delete()
    }

    /** MediaBrowser calls go on its application thread (main); the results are awaited here. */
    private fun <T> onMain(call: MediaBrowser.() -> ListenableFuture<T>): T {
        lateinit var future: ListenableFuture<T>
        instrumentation.runOnMainSync { future = browser.call() }
        return future.get(TIMEOUT_S, TimeUnit.SECONDS)
    }

    private fun children(parentId: String): List<MediaItem> =
        checkNotNull(onMain { getChildren(parentId, 0, PAGE_SIZE, null) }.value)

    @Test
    fun carSeesTabsAndTheDownloadedBook() {
        val root = checkNotNull(onMain { getLibraryRoot(null) }.value)
        val tabs = children(root.mediaId)
        assertEquals(listOf("continue", "library", "categories"), tabs.map { it.mediaId })
        assertTrue(tabs.all { it.mediaMetadata.isBrowsable == true })

        val item = children("library").single { it.mediaId == bookId }
        assertEquals(TITLE, item.mediaMetadata.title.toString())
        assertEquals(true, item.mediaMetadata.isPlayable)
        assertEquals("content://${context.packageName}.carcovers/cover/$bookId", item.mediaMetadata.artworkUri.toString())

        assertTrue(children("categories").any { it.mediaId == "category:$CATEGORY" })
        assertEquals(listOf(bookId), children("category:$CATEGORY").map { it.mediaId })
    }

    @Test
    fun aDeletedFileIsNotListed() {
        file.delete()
        assertTrue(children("library").none { it.mediaId == bookId })
    }

    @Test
    fun carPlaysTheBookWithoutTheReaderScreen() {
        instrumentation.runOnMainSync {
            browser.setMediaItem(MediaItem.Builder().setMediaId(bookId).build())
            browser.prepare()
            browser.play()
        }
        var playing = false
        var current: String? = null
        lateinit var commands: Player.Commands
        val deadline = System.currentTimeMillis() + PLAY_TIMEOUT_MS
        while (System.currentTimeMillis() < deadline && !playing) {
            Thread.sleep(POLL_MS)
            instrumentation.runOnMainSync {
                playing = browser.isPlaying
                current = browser.currentMediaItem?.mediaId
                commands = browser.availableCommands
            }
        }
        assertTrue("reading aloud started (is a Tamil TTS voice installed?)", playing)
        assertEquals(bookId, current)
        assertTrue("next sentence", commands.contains(Player.COMMAND_SEEK_TO_NEXT))

        val chapter = onMain {
            sendCustomCommand(SessionCommand("com.jskaleel.epub.NEXT_CHAPTER", Bundle.EMPTY), Bundle.EMPTY)
        }
        assertEquals(SessionResult.RESULT_SUCCESS, chapter.resultCode)

        val lastRead = runBlocking { books.get(bookId) }?.lastRead
        assertNotNull(lastRead)
        assertTrue("listening in the car moves the book to Continue", lastRead!! > 0)
    }

    private companion object {
        const val READER_MEDIA_SERVICE = "com.jskaleel.epub.engine.tts.ReaderMediaService"
        const val TITLE = "Auto test book"
        const val CATEGORY = "Auto test category"
        const val PAGE_SIZE = 500
        const val TIMEOUT_S = 10L
        const val PLAY_TIMEOUT_MS = 15_000L
        const val POLL_MS = 250L
    }
}
