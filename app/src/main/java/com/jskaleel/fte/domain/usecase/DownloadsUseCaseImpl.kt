package com.jskaleel.fte.domain.usecase

import com.jskaleel.fte.core.model.ResultState
import com.jskaleel.fte.core.model.toImage
import com.jskaleel.fte.data.repository.DownloadRepository
import com.jskaleel.fte.domain.model.Book
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.withContext
import java.io.File
import javax.inject.Inject

class DownloadsUseCaseImpl @Inject constructor(
    private val downloadRepository: DownloadRepository,
) : DownloadsUseCase {

    override fun observeDownloadedBooks(): Flow<List<Book>> {
        return downloadRepository.getAllDownloadedBook().map { list ->
            list.map {
                Book(
                    title = it.title,
                    url = "",
                    id = it.bookId,
                    downloaded = true,
                    author = it.author,
                    image = it.image.toImage(),
                    category = it.category,
                )
            }
        }
    }

    override suspend fun deleteBook(bookId: String) {
        downloadRepository.deleteBook(bookId)
    }

    override suspend fun openBook(bookId: String): ResultState<String> {
        val filePath = downloadRepository.getBookById(bookId)
        if (filePath.isEmpty() || !File(filePath).exists()) {
            return ResultState.Error("புத்தகம் இல்லை அல்லது பதிவிறக்கப்படவில்லை.")
        }
        withContext(Dispatchers.IO) {
            downloadRepository.updateLastRead(bookId)
        }
        return ResultState.Success(filePath)
    }
}
