package com.jskaleel.fte.auto

import android.content.Context
import com.jskaleel.epub.EpubListeningCatalog
import com.jskaleel.epub.ListenItem
import com.jskaleel.epub.ListenProblem
import com.jskaleel.fte.R
import com.jskaleel.fte.data.repository.DownloadRepository
import dagger.hilt.android.qualifiers.ApplicationContext
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.withContext
import java.io.File
import javax.inject.Inject
import javax.inject.Singleton

/**
 * The books Android Auto offers for listening. The reader library owns the media service and the voice; it asks this
 * catalogue what to show. Read fresh on every request, so downloads and deletions show up the next time the car asks.
 */
@Singleton
class AutoCatalog @Inject constructor(
    @param:ApplicationContext private val context: Context,
    private val downloads: DownloadRepository,
) : EpubListeningCatalog {

    override suspend fun children(parentId: String): List<ListenItem> = withTree { children(parentId) }

    override suspend fun search(query: String): List<ListenItem.Book> = withTree { search(query) }

    override suspend fun book(bookId: String): ListenItem.Book? = withTree { book(bookId) }

    override suspend fun onListeningStarted(bookId: String) = withContext(Dispatchers.IO) {
        downloads.updateLastRead(bookId)
    }

    override fun describe(problem: ListenProblem): String = context.getString(
        when (problem) {
            ListenProblem.BOOK_NOT_FOUND -> R.string.auto_error_book_gone
            ListenProblem.BOOK_NOT_OPENED -> R.string.auto_error_book_not_opened
            ListenProblem.NO_VOICE -> R.string.auto_error_no_voice
            ListenProblem.FAILED -> R.string.auto_error_failed
        }
    )

    private suspend fun <T> withTree(block: ListenTree.() -> T): T = withContext(Dispatchers.IO) {
        val books = downloads.getAllDownloadedBook().first()
            .filter { File(it.filePath).isFile }
            .map {
                ListenBook(
                    id = it.bookId,
                    title = it.title,
                    author = it.author,
                    category = it.category,
                    filePath = it.filePath,
                    lastRead = it.lastRead,
                    coverUri = CoverProvider.uriFor(context, it),
                )
            }
        ListenTree(books, labels()).block()
    }

    private fun labels() = ListenLabels(
        continueListening = context.getString(R.string.auto_tab_continue),
        library = context.getString(R.string.auto_tab_library),
        categories = context.getString(R.string.auto_tab_categories),
        noBooks = context.getString(R.string.auto_empty_no_books),
        noBooksHint = context.getString(R.string.auto_empty_no_books_hint),
        nothingToContinue = context.getString(R.string.auto_empty_continue),
        nothingToContinueHint = context.getString(R.string.auto_empty_continue_hint),
        noCategories = context.getString(R.string.auto_empty_categories),
    )
}
