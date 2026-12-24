package io.github.sevgjan.interpreter

import android.Manifest
import android.view.KeyEvent
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.rotate
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import com.thelightphone.sdk.InitialScreen
import com.thelightphone.sdk.PermissionRequestLauncher
import com.thelightphone.sdk.SealedLightActivity
import com.thelightphone.sdk.SimpleLightScreen
import com.thelightphone.sdk.audio.CaptureConfig
import com.thelightphone.sdk.audio.DefaultLightAudio
import com.thelightphone.sdk.audio.LightAudioItem
import com.thelightphone.sdk.audio.LightAudioPlayer
import com.thelightphone.sdk.audio.LightAudioSource
import com.thelightphone.sdk.audio.LightMediaMetadata
import com.thelightphone.sdk.audio.LightPlayerSpec
import com.thelightphone.sdk.audio.MicSource
import com.thelightphone.sdk.checkPermission
import com.thelightphone.sdk.rememberPermissionRequestLauncher
import com.thelightphone.sdk.shared.LightServiceMethod
import com.thelightphone.sdk.shared.asKotlinResult
import com.thelightphone.sdk.ui.LightBarButton
import com.thelightphone.sdk.ui.LightBottomBar
import com.thelightphone.sdk.ui.LightIcon
import com.thelightphone.sdk.ui.LightIcons
import com.thelightphone.sdk.ui.LightScrollView
import com.thelightphone.sdk.ui.LightText
import com.thelightphone.sdk.ui.LightTextVariant
import com.thelightphone.sdk.ui.LightTheme
import com.thelightphone.sdk.ui.LightThemeController
import com.thelightphone.sdk.ui.LightThemeTokens
import com.thelightphone.sdk.ui.gridUnitsAsDp
import com.thelightphone.sdk.ui.lightClickable
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.File
import kotlin.time.Duration.Companion.milliseconds

/**
 * Two halves, one per person. Tap your half (or hold a volume key: up for you, down for them) to talk,
 * tap again (or let go) to translate. The top half is upside down so it reads the right way across a table.
 */
@InitialScreen
class HomeScreen(private val activity: SealedLightActivity) : SimpleLightScreen<Unit>(activity) {
    private val store = Store(lightContext.dataStore)
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)
    private val turns = MutableStateFlow<List<Turn>>(emptyList())
    private val status = MutableStateFlow<Pair<Side, Status>?>(null)
    private val notice = MutableStateFlow<String?>(null)

    private var recording: Recording? = null
    private var player: LightAudioPlayer? = null
    private var micLauncher: PermissionRequestLauncher? = null

    private class Recording(val side: Side, val job: Job, val stop: CompletableDeferred<Unit>)

    /** Words heard so far in the turn being spoken, shown live on the speaker's half. */
    private val live = MutableStateFlow("")

    init {
        scope.launch { Setup.updates.collect { if (store.applySetupForm(lightContext.fileShare)) notice.value = "Saved your OpenAI key, encrypted on the phone." } }
    }

    override fun willShow() {
        scope.launch {
            // Keys sent from a computer over USB: python3 tools/light-setup.py interpreter --clipboard openai
            withContext(Dispatchers.IO) {
                runCatching { UsbSetup.check(PACKAGE, ToolEntryPoint.getToolManagerManifest(), lightContext.fileShare) }
            }
            if (store.applySetupForm(lightContext.fileShare)) notice.value = "Saved your OpenAI key, encrypted on the phone."
        }
    }

    override fun onKeyDown(keyCode: Int, event: KeyEvent): Boolean {
        val side = sideFor(keyCode) ?: return false
        if (event.repeatCount == 0 && recording == null) start(side)
        return true
    }

    override fun onKeyUp(keyCode: Int, event: KeyEvent): Boolean {
        val side = sideFor(keyCode) ?: return false
        if (recording?.side == side) finish()
        return true
    }

    private fun sideFor(keyCode: Int): Side? = when (keyCode) {
        KeyEvent.KEYCODE_VOLUME_UP -> Side.ME
        KeyEvent.KEYCODE_VOLUME_DOWN -> Side.THEM
        else -> null
    }

    private fun toggle(side: Side) {
        val r = recording
        when {
            r == null -> start(side)
            r.side == side -> finish()
        }
    }

    private suspend fun micGranted(): Boolean = checkPermission(Manifest.permission.RECORD_AUDIO).asKotlinResult
        .map { it.permissionResult == LightServiceMethod.GetPermission.Result.Granted }
        .getOrDefault(false)

    private fun start(side: Side) {
        if (status.value?.second == Status.Working) return
        scope.launch {
            val key = store.key.first()
            if (key == null) { notice.value = "Add an OpenAI API key first: tap SETTINGS."; return@launch }
            if (!micGranted()) { notice.value = "Allow the microphone, then try again."; micLauncher?.launch(); return@launch }
            notice.value = null
            player?.stop()
            val mine = store.mine.first(); val theirs = store.theirs.first()
            val (from, to) = if (side == Side.ME) mine to theirs else theirs to mine
            val capture = DefaultLightAudio(activity).newCapture(
                CaptureConfig(sampleRate = LiveDictation.SAMPLE_RATE, bufferFrames = LiveDictation.SAMPLE_RATE / 10, source = MicSource.Mic),
            )
            val stop = CompletableDeferred<Unit>()
            live.value = ""
            status.value = side to Status.Listening
            activity.vibrator.vibrate(30.milliseconds)
            val job = scope.launch {
                // A minute is the longest turn; past that, translate what was said.
                val timer = launch { delay(60_000); if (recording?.stop === stop) finish() }
                try {
                    val heard = LiveDictation.transcribe(key, from.code, capture.asFlow(), stop) { words -> live.value = words }
                    if (heard.isBlank()) { live.value = ""; status.value = null; return@launch }
                    live.value = heard
                    status.value = side to Status.Working
                    val translated = withContext(Dispatchers.IO) { OpenAi.translate(key, heard, from, to) }
                    turns.value = Conversation.add(turns.value, Turn(side, heard, translated))
                    live.value = ""
                    status.value = null
                    if (translated.isNotBlank() && store.speak.first()) speak(key, translated)
                } catch (e: ApiException) {
                    live.value = ""
                    // Nothing heard (a quick tap, silence): leave the half as it was. Only problems you can fix are shown.
                    status.value = if (Conversation.worthShowing(e.message)) side to Status.Failed(e.message.orEmpty()) else null
                } finally {
                    timer.cancel()
                    if (recording?.stop === stop) recording = null
                }
            }
            recording = Recording(side, job, stop)
        }
    }

    /** Ends the turn: the words so far are committed, then translated. */
    private fun finish() {
        val r = recording ?: return
        recording = null
        activity.vibrator.vibrate(15.milliseconds)
        r.stop.complete(Unit)
    }

    private suspend fun speak(key: String, text: String) {
        runCatching {
            val mp3 = withContext(Dispatchers.IO) { File(lightContext.filesDir, "turn.mp3").apply { writeBytes(OpenAi.speak(key, text)) } }
            val p = player ?: DefaultLightAudio(activity).newPlayer(LightPlayerSpec()).also { player = it }
            p.setMediaQueue(listOf(LightAudioItem(LightAudioSource.FileSource(mp3), LightMediaMetadata(title = "Translation"))))
            p.play()
        }
    }

    @Composable
    override fun Content() {
        micLauncher = rememberPermissionRequestLauncher(Manifest.permission.RECORD_AUDIO)
        val colors by LightThemeController.colors.collectAsState()
        val mine by store.mine.collectAsState(initial = Languages.all[0])
        val theirs by store.theirs.collectAsState(initial = Languages.all[7])
        val turns by turns.collectAsState()
        val status by status.collectAsState()
        val notice by notice.collectAsState()
        val live by live.collectAsState()

        LightTheme(colors = colors) {
            Column(Modifier.fillMaxSize().background(LightThemeTokens.colors.background)) {
                Half(Side.THEM, theirs, turns, status, live, Modifier.weight(1f).rotate(180f))
                // The divider, broken in the middle by the swap button.
                Row(Modifier.fillMaxWidth().padding(horizontal = 1f.gridUnitsAsDp()), verticalAlignment = Alignment.CenterVertically) {
                    Box(Modifier.weight(1f).height(1.dp).background(LightThemeTokens.colors.content))
                    Box(Modifier.lightClickable { scope.launch { store.swap() } }.padding(horizontal = 0.75f.gridUnitsAsDp(), vertical = 0.25f.gridUnitsAsDp())) {
                        LightIcon(icon = LightIcons.REFRESH, size = 1.5f, contentDescription = "Swap languages")
                    }
                    Box(Modifier.weight(1f).height(1.dp).background(LightThemeTokens.colors.content))
                }
                Half(Side.ME, mine, turns, status, live, Modifier.weight(1f))
                notice?.let {
                    LightText(it, variant = LightTextVariant.Copy, lighten = true,
                        modifier = Modifier.fillMaxWidth().lightClickable { this@HomeScreen.notice.value = null }.padding(horizontal = 1f.gridUnitsAsDp()))
                }
                LightBottomBar(listOf(
                    LightBarButton.Text(text = "CLEAR") { this@HomeScreen.turns.value = emptyList() },
                    LightBarButton.Text(text = "SETTINGS") { navigateTo(screenFactory = { SettingsScreen(it, store) }) },
                ))
            }
        }
    }

    @Composable
    private fun Half(side: Side, language: Language, turns: List<Turn>, status: Pair<Side, Status>?, live: String, modifier: Modifier) {
        val mineNow = status?.takeIf { it.first == side }?.second
        val otherSpeaking = status?.let { it.first != side && it.second != Status.Idle } == true
        Column(modifier.fillMaxWidth().lightClickable { toggle(side) }.padding(1f.gridUnitsAsDp())) {
            Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                LightText(language.native, variant = LightTextVariant.Copy, modifier = Modifier.weight(1f))
                LightText(
                    when (mineNow) {
                        Status.Listening -> "TAP TO STOP"
                        Status.Working -> "TRANSLATING"
                        else -> if (otherSpeaking) "" else "TAP TO TALK"
                    },
                    variant = LightTextVariant.Superfine, lighten = true,
                )
            }
            val failed = mineNow as? Status.Failed
            when {
                failed != null -> LightText(failed.message, variant = LightTextVariant.Superfine, lighten = true, modifier = Modifier.padding(top = 1f.gridUnitsAsDp()))
                turns.isEmpty() && (mineNow == null || live.isEmpty()) -> Box(Modifier.weight(1f).fillMaxWidth(), contentAlignment = Alignment.Center) {
                    LightText(if (side == Side.ME) "Speak ${language.name}" else language.native, variant = LightTextVariant.Copy, lighten = true)
                }
                else -> LightScrollView(Modifier.weight(1f).fillMaxWidth()) {
                    // Newest first, largest: older turns stay below to scroll back to.
                    // The words of the turn being spoken, live, above everything else.
                    if (mineNow == Status.Listening || mineNow == Status.Working) {
                        LightText(live.ifEmpty { "…" }, variant = LightTextVariant.Subheading, modifier = Modifier.padding(vertical = 0.5f.gridUnitsAsDp()))
                    }
                    turns.asReversed().forEachIndexed { i, turn ->
                        LightText(
                            Conversation.textFor(side, turn),
                            variant = if (i == 0) LightTextVariant.Subheading else LightTextVariant.Copy,
                            lighten = i > 0 || turn.side == side,
                            modifier = Modifier.padding(vertical = 0.5f.gridUnitsAsDp()),
                        )
                    }
                }
            }
        }
    }

    private companion object {
        const val SAMPLE_RATE = 24_000
        const val PACKAGE = "io.github.sevgjan.interpreter"
    }
}
