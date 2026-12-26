package com.jskaleel.fte.auto

import com.jskaleel.epub.EpubListeningCatalog
import com.jskaleel.epub.EpubSource
import com.jskaleel.epub.ListenItem
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class ListenTreeTest {
    private val labels = ListenLabels(
        continueListening = "Continue",
        library = "Library",
        categories = "Categories",
        noBooks = "No books",
        noBooksHint = "Download books",
        nothingToContinue = "Nothing yet",
        nothingToContinueHint = "Pick one",
        noCategories = "No categories",
    )

    private fun book(id: String, title: String, author: String = "", category: String = "", lastRead: Long = 0) =
        ListenBook(id, title, author, category, "/books/$id.epub", lastRead, coverUri = null)

    private fun tree(vararg books: ListenBook) = ListenTree(books.toList(), labels)

    private fun List<ListenItem>.ids() = map { it.id }

    private val ponniyin = book("1", "பொன்னியின் செல்வன்", "கல்கி", "புதினம்", lastRead = 300)
    private val sivagami = book("2", "சிவகாமியின் சபதம்", "கல்கி", "புதினம்", lastRead = 100)
    private val alai = book("3", "அலை ஓசை", "கல்கி", "கட்டுரை")

    @Test
    fun `the root has three tabs, Continue as a grid`() {
        val root = tree().children(EpubListeningCatalog.ROOT_ID)
        assertEquals(listOf("continue", "library", "categories"), root.ids())
        assertEquals(
            listOf(ListenItem.Style.GRID, ListenItem.Style.LIST, ListenItem.Style.LIST),
            root.map { (it as ListenItem.Folder).style },
        )
    }

    @Test
    fun `every tab says so when no book is downloaded`() {
        listOf("continue", "library", "categories").forEach { tab ->
            assertEquals(
                ListenItem.Message("empty:$tab", "No books", "Download books"),
                tree().children(tab).single(),
            )
        }
    }

    @Test
    fun `continue lists opened books, most recent first`() {
        assertEquals(listOf("1", "2"), tree(sivagami, alai, ponniyin).children("continue").ids())
    }

    @Test
    fun `continue keeps at most ten books`() {
        val many = (1..15).map { book("b$it", "Book $it", lastRead = it.toLong()) }
        val ids = tree(*many.toTypedArray()).children("continue").ids()
        assertEquals((15 downTo 6).map { "b$it" }, ids)
    }

    @Test
    fun `continue without opened books shows a hint`() {
        val only = tree(alai).children("continue").single() as ListenItem.Message
        assertEquals("Nothing yet", only.title)
    }

    @Test
    fun `library is in Tamil alphabetical order`() {
        assertEquals(listOf("3", "2", "1"), tree(ponniyin, sivagami, alai).children("library").ids())
    }

    @Test
    fun `categories list only those with a book, and open to their books`() {
        val tree = tree(ponniyin, sivagami, alai, book("4", "Uncategorised", category = " "))
        assertEquals(listOf("category:கட்டுரை", "category:புதினம்"), tree.children("categories").ids())
        assertEquals(listOf("2", "1"), tree.children("category:புதினம்").ids())
        assertEquals(emptyList<String>(), tree.children("category:missing").ids())
    }

    @Test
    fun `categories tab says so when no book has one`() {
        val only = tree(book("4", "Uncategorised")).children("categories").single() as ListenItem.Message
        assertEquals("No categories", only.title)
    }

    @Test
    fun `search matches title or author, title prefix first`() {
        val tree = tree(ponniyin, sivagami, alai, book("x", "செல்வம்"))
        assertEquals(listOf("x", "1"), tree.search(" செல்வ ").ids())
        assertEquals(listOf("3", "2", "1"), tree.search("கல்கி").ids())
        assertEquals(emptyList<String>(), tree.search("   ").ids())
    }

    @Test
    fun `search ignores case and Unicode form`() {
        assertEquals(listOf("e"), tree(book("e", "Caf\u00e9 Stories")).search("CAFE\u0301").ids())
    }

    @Test
    fun `a book opens its file under its own id`() {
        val item = tree(ponniyin, alai).book("3")
        assertEquals("அலை ஓசை", item?.title)
        assertEquals("3", item?.config?.bookId)
        assertEquals(EpubSource.FromFile("/books/3.epub"), item?.config?.source)
        assertNull(tree(ponniyin).book("missing"))
    }
}
