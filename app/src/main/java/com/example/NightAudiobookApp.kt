package com.example

import android.app.Application
import com.example.data.db.AppDatabase
import com.example.data.prefs.SettingsStore
import com.example.data.repo.AudiobookRepository
import com.example.importer.BookImporter
import com.example.service.PlaybackStateHolder

class AppContainer(app: Application) {
    val database: AppDatabase = AppDatabase.getInstance(app)
    val settingsStore: SettingsStore = SettingsStore(app)
    val repository: AudiobookRepository = AudiobookRepository(app, database, settingsStore)
    val importer: BookImporter = BookImporter(app, database)
    val playbackStateHolder: PlaybackStateHolder = PlaybackStateHolder()
}

class NightAudiobookApp : Application() {
    lateinit var container: AppContainer
        private set

    override fun onCreate() {
        super.onCreate()
        container = AppContainer(this)
    }
}
