package nl.kwillems.zeilersforum.data

import android.content.Context
import androidx.datastore.preferences.core.booleanPreferencesKey
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.stringPreferencesKey
import androidx.datastore.preferences.preferencesDataStore
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.map

private val Context.dataStore by preferencesDataStore(name = "settings")

data class Settings(
    val postOrder: PostOrder = PostOrder.OLDEST_FIRST,
    val themeMode: ThemeMode = ThemeMode.SYSTEM,
    val style: AppStyle = AppStyle.CLASSIC,
    val imageMode: ImageMode = ImageMode.ALWAYS,
    /** Eens per dag bij het openen kijken of er een nieuwe versie op GitHub staat. */
    val autoCheckUpdates: Boolean = true,
    val lastUpdateCheck: Long = 0,
    /** Nieuwste versie die bij de laatste controle op GitHub stond (leeg = onbekend). */
    val latestKnownVersion: String = "",
    /** De nieuwste bekende versie staat in de Play Store (zie UpdateManager.PLAY_STORE_MARKER). */
    val latestInPlayStore: Boolean = false,
    /** Hoe ver "Recente discussies" teruggaat (keuzelijst van de site). */
    val recentPeriod: RecentPeriod = RecentPeriod.SINCE_LAST_VISIT,
    /** Bij openen van een onderwerp terug naar het bericht waar je was, per volgorde. */
    val resumeOldestFirst: Boolean = true,
    val resumeNewestFirst: Boolean = false,
    val searchPeriod: SearchPeriod = SearchPeriod.YEAR,
    /** Opmaakbalk bovenaan (boven het berichtveld) in plaats van onderaan (boven het toetsenbord). */
    val editorToolbarTop: Boolean = false,
    /** Knop bij elk onderwerp in de lijsten om het te verbergen; verborgen onderwerpen weglaten. */
    val hideTopics: Boolean = false,
) {
    fun resumesFor(order: PostOrder) = when (order) {
        PostOrder.OLDEST_FIRST -> resumeOldestFirst
        PostOrder.NEWEST_FIRST -> resumeNewestFirst
    }
}

/** De periodes uit de keuzelijst op de site; [sel] is de waarde die de site verwacht. */
enum class RecentPeriod(val sel: Int, val label: String) {
    SINCE_LAST_VISIT(0, "Sinds laatste bezoek"),
    HOURS_4(4, "4 uur"),
    HOURS_8(8, "8 uur"),
    HOURS_12(12, "12 uur"),
    HOURS_24(24, "24 uur"),
    HOURS_48(48, "48 uur"),
    WEEK(168, "Week"),
    MONTH(720, "Maand"),
    YEAR(8760, "Jaar"),
    ALL(-1, "Alle"),
}

/** Wanneer foto's in berichten automatisch worden geladen. */
enum class ImageMode { ALWAYS, WIFI_ONLY, ON_TAP }


class SettingsRepository(private val context: Context) {

    val settings: Flow<Settings> = context.dataStore.data.map { p ->
        Settings(
            postOrder = p[ORDER]?.let { runCatching { PostOrder.valueOf(it) }.getOrNull() } ?: PostOrder.OLDEST_FIRST,
            themeMode = p[THEME]?.let { runCatching { ThemeMode.valueOf(it) }.getOrNull() } ?: ThemeMode.SYSTEM,
            style = p[STYLE]?.let { runCatching { AppStyle.valueOf(it) }.getOrNull() } ?: AppStyle.CLASSIC,
            imageMode = p[IMAGE_MODE]?.let { runCatching { ImageMode.valueOf(it) }.getOrNull() }
                // Overgang van de oude aan/uit-schakelaar.
                ?: if (p[IMAGES] == false) ImageMode.ON_TAP else ImageMode.ALWAYS,
            autoCheckUpdates = p[AUTO_UPDATE] ?: true,
            lastUpdateCheck = p[LAST_UPDATE_CHECK] ?: 0,
            latestKnownVersion = p[LATEST_KNOWN_VERSION] ?: "",
            latestInPlayStore = p[LATEST_IN_PLAY_STORE] ?: false,
            recentPeriod = p[RECENT_PERIOD]?.let { runCatching { RecentPeriod.valueOf(it) }.getOrNull() } ?: RecentPeriod.SINCE_LAST_VISIT,
            // Overgang van de eerdere keuzelijst (alleen in een testversie geweest).
            resumeOldestFirst = p[RESUME_OLDEST] ?: (p[RESUME_MODE] != "OFF"),
            resumeNewestFirst = p[RESUME_NEWEST] ?: (p[RESUME_MODE] == "ALWAYS"),
            searchPeriod = p[SEARCH_PERIOD]?.let { runCatching { SearchPeriod.valueOf(it) }.getOrNull() } ?: SearchPeriod.YEAR,
            editorToolbarTop = p[EDITOR_TOOLBAR_TOP] ?: false,
            hideTopics = p[HIDE_TOPICS] ?: false,
        )
    }

    suspend fun setPostOrder(v: PostOrder) = context.dataStore.edit { it[ORDER] = v.name }
    suspend fun setThemeMode(v: ThemeMode) = context.dataStore.edit { it[THEME] = v.name }
    suspend fun setStyle(v: AppStyle) = context.dataStore.edit { it[STYLE] = v.name }
    suspend fun setAutoCheckUpdates(v: Boolean) = context.dataStore.edit { it[AUTO_UPDATE] = v }
    suspend fun setLastUpdateCheck(v: Long) = context.dataStore.edit { it[LAST_UPDATE_CHECK] = v }
    suspend fun setLatestKnownVersion(v: String, playStore: Boolean = false) = context.dataStore.edit {
        it[LATEST_KNOWN_VERSION] = v
        it[LATEST_IN_PLAY_STORE] = playStore
    }
    suspend fun setRecentPeriod(v: RecentPeriod) = context.dataStore.edit { it[RECENT_PERIOD] = v.name }
    suspend fun setResumeOldestFirst(v: Boolean) = context.dataStore.edit { it[RESUME_OLDEST] = v }
    suspend fun setResumeNewestFirst(v: Boolean) = context.dataStore.edit { it[RESUME_NEWEST] = v }
    suspend fun setSearchPeriod(v: SearchPeriod) = context.dataStore.edit { it[SEARCH_PERIOD] = v.name }
    suspend fun setEditorToolbarTop(v: Boolean) = context.dataStore.edit { it[EDITOR_TOOLBAR_TOP] = v }
    suspend fun setHideTopics(v: Boolean) = context.dataStore.edit { it[HIDE_TOPICS] = v }
    suspend fun setImageMode(v: ImageMode) = context.dataStore.edit { it[IMAGE_MODE] = v.name; it.remove(IMAGES) }


    private companion object {
        val ORDER = stringPreferencesKey("post_order")
        val THEME = stringPreferencesKey("theme_mode")
        val STYLE = stringPreferencesKey("app_style")
        val IMAGES = booleanPreferencesKey("load_images")
        val IMAGE_MODE = stringPreferencesKey("image_mode")
        val AUTO_UPDATE = booleanPreferencesKey("auto_check_updates")
        val LAST_UPDATE_CHECK = androidx.datastore.preferences.core.longPreferencesKey("last_update_check")
        val LATEST_KNOWN_VERSION = androidx.datastore.preferences.core.stringPreferencesKey("latest_known_version")
        val LATEST_IN_PLAY_STORE = androidx.datastore.preferences.core.booleanPreferencesKey("latest_in_play_store")
        val RECENT_PERIOD = stringPreferencesKey("recent_period")
        val RESUME_MODE = stringPreferencesKey("resume_mode")
        val RESUME_OLDEST = booleanPreferencesKey("resume_oldest_first")
        val RESUME_NEWEST = booleanPreferencesKey("resume_newest_first")
        val SEARCH_PERIOD = stringPreferencesKey("search_period")
        val EDITOR_TOOLBAR_TOP = booleanPreferencesKey("editor_toolbar_top")
        val HIDE_TOPICS = booleanPreferencesKey("hide_topics")
    }
}
