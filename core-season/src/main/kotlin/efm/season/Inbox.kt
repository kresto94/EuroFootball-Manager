package efm.season

import java.time.LocalDate

/** Rodzaje wiadomości gracza; każdy rodzaj może zatrzymywać „Dalej” (ustawienia, jak w FM). */
enum class MessageType(val label: String, val stopsByDefault: Boolean) {
    INJURY("Kontuzja", true),
    SUSPENSION("Zawieszenie", true),
    TRANSFER_BID("Oferta za zawodnika", true),
    TRANSFER_DONE("Transfer", false),
    CONTRACT("Kontrakty", true),
    WINDOW("Okno transferowe", true),
    ACADEMY("Akademia", true),
    SEASON("Sezon", true),
    TRAINING("Trening", true),
    STAFF("Sztab", false),
    FINANCE("Finanse", false),
    CUP("Puchary", false),
    NATIONAL("Reprezentacja", true),
    CAREER("Kariera", true),
    MORALE("Morale i obietnice", true),
}

class Message(
    val id: Int,
    val date: LocalDate,
    val type: MessageType,
    val title: String,
    val body: String,
    /** Id oferty transferowej czekającej na odpowiedź gracza. */
    val bidId: Int = -1,
) {
    var read: Boolean = false
    override fun toString(): String = "$date [${type.label}] $title"
}

/** Skrzynka gracza. Trzyma ostatnie 300 wiadomości, starsze odpadają (pamięć telefonu). */
class Inbox {
    private val list = ArrayDeque<Message>()
    private var seq = 0
    val messages: List<Message> get() = list
    val unread: List<Message> get() = list.filter { !it.read }
    /** Liczba wszystkich wiadomości od początku gry (do wykrywania nowych). */
    var total: Int = 0
        private set

    fun post(date: LocalDate, type: MessageType, title: String, body: String = "", bidId: Int = -1): Message {
        val m = Message(seq++, date, type, title, body, bidId)
        list.addLast(m)
        total++
        while (list.size > 300) list.removeFirst()
        return m
    }

    /** Wiadomości dodane po [since] (wartość [total] sprzed kroku). */
    fun since(since: Int): List<Message> = list.takeLast((total - since).coerceAtMost(list.size))
}
