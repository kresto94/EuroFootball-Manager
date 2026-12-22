package efm.app

import android.app.Application

/** Kontroler gry żyje tak długo jak proces: obrót ekranu ani powrót do aplikacji nie przerywają symulacji. */
class EfmApp : Application() {
    lateinit var controller: GameController
        private set

    override fun onCreate() {
        super.onCreate()
        controller = GameController(filesDir)
    }
}
