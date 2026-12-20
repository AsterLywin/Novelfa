package com.novelfa.reader.data

/** Phase 3: lets feature modules reach the single app-owned [ReaderDb]
 * without depending on the app module's Application class. The app
 * registers its lazy provider at startup; same instance as before. */
object AppDb {
    @Volatile var provider: (() -> ReaderDb)? = null
    val db: ReaderDb get() = provider?.invoke() ?: error("AppDb provider not registered")
}
