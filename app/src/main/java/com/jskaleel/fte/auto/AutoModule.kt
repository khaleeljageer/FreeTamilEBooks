package com.jskaleel.fte.auto

import com.jskaleel.epub.EpubListeningCatalog
import com.jskaleel.fte.data.source.local.dao.DownloadedBookDao
import dagger.Binds
import dagger.Module
import dagger.hilt.EntryPoint
import dagger.hilt.InstallIn
import dagger.hilt.components.SingletonComponent
import okhttp3.OkHttpClient

@Module
@InstallIn(SingletonComponent::class)
abstract class AutoModule {
    /** The reader's media service only becomes browsable, and so visible in a car, when this is bound. */
    @Binds
    abstract fun bindListeningCatalog(catalog: AutoCatalog): EpubListeningCatalog
}

/** For the classes Android creates before Hilt can inject them. */
@EntryPoint
@InstallIn(SingletonComponent::class)
interface AutoEntryPoint {
    fun catalog(): EpubListeningCatalog
    fun downloadedBooks(): DownloadedBookDao
    fun okHttpClient(): OkHttpClient
}
