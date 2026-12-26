package com.jskaleel.fte.auto

import android.net.Uri
import com.jskaleel.epub.EpubListeningCatalog
import com.jskaleel.epub.EpubReaderConfig
import com.jskaleel.epub.EpubSource
import com.jskaleel.epub.ListenItem
import java.text.Collator
import java.text.Normalizer
import java.util.Locale

/** A book the car can play: a downloaded book whose file is on the phone. */
data class ListenBook(
    /** Also the id the reader keeps the position under, so the phone and the car share it. */
    val id: String,
    val title: String,
    val author: String,
    val category: String,
    val filePath: String,
    /** 0 when the book was never opened. */
    val lastRead: Long,
    val coverUri: Uri?,
)

data class ListenLabels(
    val continueListening: String,
    val library: String,
    val categories: String,
    val noBooks: String,
    val noBooksHint: String,
    val nothingToContinue: String,
    val nothingToContinueHint: String,
    val noCategories: String,
)

/**
 * What Android Auto shows: Continue (a grid of up to [CONTINUE_LIMIT] recent books), Library (every downloaded book
 * in Tamil alphabetical order) and Categories (only those with a downloaded book). An empty tab shows a message.
 */
class ListenTree(
    private val books: List<ListenBook>,
    private val labels: ListenLabels,
) {
    private val collator = Collator.getInstance(Locale.forLanguageTag("ta"))

    fun children(parentId: String): List<ListenItem> = when {
        parentId == EpubListeningCatalog.ROOT_ID -> listOf(
            ListenItem.Folder(CONTINUE, labels.continueListening, ListenItem.Style.GRID),
            ListenItem.Folder(LIBRARY, labels.library),
            ListenItem.Folder(CATEGORIES, labels.categories),
        )

        books.isEmpty() -> message(parentId, labels.noBooks, labels.noBooksHint)

        parentId == CONTINUE -> recentBooks().ifEmpty {
            message(parentId, labels.nothingToContinue, labels.nothingToContinueHint)
        }

        parentId == LIBRARY -> books.byTitle().map { it.toItem() }

        parentId == CATEGORIES -> categoryFolders().ifEmpty { message(parentId, labels.noCategories) }

        parentId.startsWith(CATEGORY_PREFIX) -> {
            val category = parentId.removePrefix(CATEGORY_PREFIX)
            books.filter { it.category.trim() == category }.byTitle().map { it.toItem() }
        }

        else -> emptyList()
    }

    /** Books whose title or author contains [query], ignoring case and Unicode form; title prefixes come first. */
    fun search(query: String): List<ListenItem.Book> {
        val wanted = query.normalized()
        if (wanted.isEmpty()) return emptyList()
        return books
            .filter { wanted in it.title.normalized() || wanted in it.author.normalized() }
            .byTitle()
            .sortedBy { !it.title.normalized().startsWith(wanted) }
            .map { it.toItem() }
    }

    fun book(bookId: String): ListenItem.Book? = books.firstOrNull { it.id == bookId }?.toItem()

    private fun recentBooks(): List<ListenItem> = books
        .filter { it.lastRead > 0 }
        .sortedByDescending { it.lastRead }
        .take(CONTINUE_LIMIT)
        .map { it.toItem() }

    private fun categoryFolders(): List<ListenItem> = books
        .map { it.category.trim() }
        .filter { it.isNotEmpty() }
        .distinct()
        .sortedWith(collator)
        .map { ListenItem.Folder("$CATEGORY_PREFIX$it", it) }

    private fun message(parentId: String, title: String, subtitle: String? = null): List<ListenItem> =
        listOf(ListenItem.Message("$EMPTY_PREFIX$parentId", title, subtitle))

    private fun List<ListenBook>.byTitle() = sortedWith(compareBy(collator) { it.title })

    private fun ListenBook.toItem() = ListenItem.Book(
        config = EpubReaderConfig(source = EpubSource.FromFile(filePath), bookId = id),
        title = title,
        author = author.ifBlank { null },
        artworkUri = coverUri,
    )

    private fun String.normalized(): String =
        Normalizer.normalize(trim(), Normalizer.Form.NFC).lowercase(Locale.ROOT)

    companion object {
        const val CONTINUE = "continue"
        const val LIBRARY = "library"
        const val CATEGORIES = "categories"
        const val CATEGORY_PREFIX = "category:"
        const val EMPTY_PREFIX = "empty:"
        const val CONTINUE_LIMIT = 10
    }
}
