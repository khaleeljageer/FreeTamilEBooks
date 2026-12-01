package com.jskaleel.fte.domain.usecase

import com.jskaleel.fte.core.model.ResultState
import com.jskaleel.fte.domain.model.Book
import kotlinx.coroutines.flow.Flow

interface DownloadsUseCase {
    fun observeDownloadedBooks(): Flow<List<Book>>
    suspend fun deleteBook(bookId: String)

    /** Returns the downloaded file's path to open in the reader. */
    suspend fun openBook(bookId: String): ResultState<String>
}
