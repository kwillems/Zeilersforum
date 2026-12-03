package nl.kwillems.zeilersforum.data

import android.content.SharedPreferences
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow

/**
 * Leden die je negeert, alleen op dit toestel (de site merkt er niets van). Hun berichten worden ingeklapt,
 * hun onderwerpen en privéberichten weggelaten. Namen tellen zonder verschil tussen hoofd- en kleine letters.
 */
class IgnoredUsers(private val prefs: SharedPreferences) {

    data class Ignored(val name: String, val time: Long)

    private val _items = MutableStateFlow(load())
    /** Nieuwste eerst. */
    val items: StateFlow<List<Ignored>> = _items

    fun ignore(name: String) {
        val n = name.trim()
        if (n.isEmpty()) return
        prefs.edit().putString(key(n), encode(Ignored(n, System.currentTimeMillis()))).apply()
        _items.value = load()
    }

    fun unignore(name: String) {
        prefs.edit().remove(key(name)).apply()
        _items.value = load()
    }

    private fun load(): List<Ignored> =
        prefs.all.mapNotNull { (_, v) -> decode(v as? String) }.sortedByDescending { it.time }

    companion object {
        fun key(name: String) = name.trim().lowercase()

        /** Namen (in kleine letters) om snel op te zoeken. */
        fun keys(items: List<Ignored>): Set<String> = items.mapTo(HashSet()) { key(it.name) }

        fun encode(i: Ignored) = "${i.time}|${i.name}"

        fun decode(s: String?): Ignored? {
            val time = s?.substringBefore('|', "")?.toLongOrNull() ?: return null
            return Ignored(s.substringAfter('|'), time)
        }
    }
}
