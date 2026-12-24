package io.github.sevgjan.interpreter

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.ui.Modifier
import com.thelightphone.sdk.SealedLightActivity
import com.thelightphone.sdk.SimpleLightScreen
import com.thelightphone.sdk.textentry.LightTextEditResult
import com.thelightphone.sdk.ui.LightBarButton
import com.thelightphone.sdk.ui.LightIcons
import com.thelightphone.sdk.ui.LightScrollView
import com.thelightphone.sdk.ui.LightText
import com.thelightphone.sdk.ui.LightTextVariant
import com.thelightphone.sdk.ui.LightTheme
import com.thelightphone.sdk.ui.LightThemeController
import com.thelightphone.sdk.ui.LightThemeTokens
import com.thelightphone.sdk.ui.LightTopBar
import com.thelightphone.sdk.ui.LightTopBarCenter
import com.thelightphone.sdk.ui.gridUnitsAsDp
import com.thelightphone.sdk.ui.lightClickable
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.launch

class SettingsScreen(sealedActivity: SealedLightActivity, private val store: Store) : SimpleLightScreen<Unit>(sealedActivity) {
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)

    @Composable
    override fun Content() {
        val colors by LightThemeController.colors.collectAsState()
        val mine by store.mine.collectAsState(initial = Languages.all[0])
        val theirs by store.theirs.collectAsState(initial = Languages.all[7])
        val speak by store.speak.collectAsState(initial = true)
        val key by store.key.collectAsState(initial = null)

        LightTheme(colors = colors) {
            Column(Modifier.fillMaxSize().background(LightThemeTokens.colors.background)) {
                LightTopBar(leftButton = LightBarButton.LightIcon(icon = LightIcons.BACK, onClick = { goBack() }), center = LightTopBarCenter.Text("Settings"))
                LightScrollView(Modifier.weight(1f).fillMaxWidth().padding(horizontal = 1f.gridUnitsAsDp())) {
                    Item("My language", mine.name) { navigateTo(screenFactory = { LanguageScreen(it, mine) { l -> scope.launch { store.setMine(l) } } }) }
                    Item("Their language", theirs.name) { navigateTo(screenFactory = { LanguageScreen(it, theirs) { l -> scope.launch { store.setTheirs(l) } } }) }
                    Item("Read translation aloud", if (speak) "ON" else "OFF") { scope.launch { store.setSpeak(!speak) } }
                    Item("OpenAI key", if (key == null) "NOT SET" else "SET") {
                        editText(title = "OpenAI API key", text = "", singleLine = true, autoCapitalize = false, password = true, submitLabel = "SAVE") { r ->
                            if (r is LightTextEditResult.Submitted) scope.launch { store.setKey(r.text) }
                        }
                    }
                    LightText(
                        "Or open Interpreter in the Tool Manager on a computer and paste the key there. Each turn is sent to OpenAI; " +
                            "the conversation is never saved.",
                        variant = LightTextVariant.Copy, lighten = true, modifier = Modifier.padding(vertical = 1f.gridUnitsAsDp()),
                    )
                }
            }
        }
    }

    @Composable
    private fun Item(label: String, value: String, onClick: () -> Unit) {
        Row(Modifier.fillMaxWidth().lightClickable(onClick = onClick).padding(vertical = 0.6f.gridUnitsAsDp())) {
            LightText(label, variant = LightTextVariant.Copy, modifier = Modifier.weight(1f))
            LightText(value, variant = LightTextVariant.Copy, lighten = true)
        }
    }
}

class LanguageScreen(sealedActivity: SealedLightActivity, private val current: Language, private val onPick: (Language) -> Unit) :
    SimpleLightScreen<Unit>(sealedActivity) {
    @Composable
    override fun Content() {
        val colors by LightThemeController.colors.collectAsState()
        LightTheme(colors = colors) {
            Column(Modifier.fillMaxSize().background(LightThemeTokens.colors.background)) {
                LightTopBar(leftButton = LightBarButton.LightIcon(icon = LightIcons.BACK, onClick = { goBack() }), center = LightTopBarCenter.Text("Language"))
                LightScrollView(Modifier.weight(1f).fillMaxWidth().padding(horizontal = 1f.gridUnitsAsDp())) {
                    Languages.all.forEach { l ->
                        Row(Modifier.fillMaxWidth().lightClickable { onPick(l); goBack() }.padding(vertical = 0.6f.gridUnitsAsDp())) {
                            LightText(l.name, variant = LightTextVariant.Copy, modifier = Modifier.weight(1f), lighten = l != current)
                            LightText(l.native, variant = LightTextVariant.Copy, lighten = true)
                        }
                    }
                }
            }
        }
    }
}
