package io.github.sevgjan.interpreter

import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.booleanPreferencesKey
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.stringPreferencesKey
import com.thelightphone.sdk.EntryPoint
import com.thelightphone.sdk.LightEntryPoint
import com.thelightphone.sdk.LightFileShare
import com.thelightphone.toolmanager.ClientToolManifest
import com.thelightphone.toolmanager.FormItem
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.map

/** The two languages, the read-aloud switch, and the OpenAI key (encrypted, see [Secrets]). */
class Store(private val dataStore: DataStore<Preferences>) {
    private val secrets = Secrets(dataStore)

    /** "me" is the bottom half (the phone's owner), "them" the top half, shown upside down. */
    val mine: Flow<Language> = dataStore.data.map { Languages.of(it[MINE]) ?: Languages.of("en")!! }
    val theirs: Flow<Language> = dataStore.data.map { Languages.of(it[THEIRS]) ?: Languages.of("de")!! }
    val speak: Flow<Boolean> = dataStore.data.map { it[SPEAK] ?: true }
    val key: Flow<String?> = secrets.observe(KEY)

    suspend fun setMine(l: Language) = dataStore.edit { it[MINE] = l.code }
    suspend fun setTheirs(l: Language) = dataStore.edit { it[THEIRS] = l.code }
    suspend fun swap() {
        val a = mine.first(); val b = theirs.first()
        dataStore.edit { it[MINE] = b.code; it[THEIRS] = a.code }
    }
    suspend fun setSpeak(on: Boolean) = dataStore.edit { it[SPEAK] = on }
    suspend fun setKey(value: String?) = secrets.set(KEY, value)

    /** Takes a key sent from the Tool Manager form, if one is waiting. True when it saved one. */
    suspend fun applySetupForm(fileShare: LightFileShare): Boolean {
        val value = runCatching { Setup.consume(fileShare) }.getOrNull()?.get(KEY) ?: return false
        setKey(value)
        return true
    }

    companion object {
        const val KEY = "openai_api_key"
        private val MINE = stringPreferencesKey("lang_mine")
        private val THEIRS = stringPreferencesKey("lang_theirs")
        private val SPEAK = booleanPreferencesKey("speak")
    }
}

@EntryPoint
object ToolEntryPoint : LightEntryPoint {
    override fun getToolManagerManifest(): ClientToolManifest = Setup.manifest(
        title = "Interpreter",
        header = "Paste an API key from platform.openai.com. It's encrypted on the phone and this form's file is deleted. " +
            "Each turn sends the recording to OpenAI to transcribe, translate and read aloud; nothing is kept on the phone.",
        items = listOf(FormItem(id = Store.KEY, label = "OpenAI API key", hidden = true)),
    )

    override suspend fun onToolManagerDataUpdate() {
        Setup.updates.value = System.currentTimeMillis()
    }
}
