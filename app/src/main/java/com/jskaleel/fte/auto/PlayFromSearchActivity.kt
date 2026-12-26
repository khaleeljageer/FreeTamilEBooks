package com.jskaleel.fte.auto

import android.app.Activity
import android.app.SearchManager
import android.os.Bundle
import android.util.Log
import com.jskaleel.epub.EpubReader
import com.jskaleel.epub.ListenItem
import dagger.hilt.android.EntryPointAccessors
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.launch

/**
 * "Play <book> on FTE Books" from the Assistant: reads the best matching downloaded book aloud, or the most recent one
 * when no book was named. Shows nothing itself; the media notification takes over. Opens the app if nothing matches.
 */
class PlayFromSearchActivity : Activity() {

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        val query = intent?.getStringExtra(SearchManager.QUERY).orEmpty().trim()
        val app = applicationContext
        val catalog = EntryPointAccessors.fromApplication(app, AutoEntryPoint::class.java).catalog()
        scope.launch {
            val book = if (query.isEmpty()) {
                catalog.children(ListenTree.CONTINUE).filterIsInstance<ListenItem.Book>().firstOrNull()
            } else {
                catalog.search(query).firstOrNull()
            }
            if (book == null) {
                app.packageManager.getLaunchIntentForPackage(app.packageName)?.let(app::startActivity)
                return@launch
            }
            val problem = EpubReader.listen(app, book.config)
            if (problem == null) {
                catalog.onListeningStarted(book.bookId)
            } else {
                Log.w(TAG, "Voice search couldn't start ${book.bookId}: $problem")
            }
        }
        finish()
    }

    companion object {
        private const val TAG = "PlayFromSearch"

        /** Outlives the activity, which finishes before the book is open. */
        private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Default)
    }
}
