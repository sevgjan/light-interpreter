# Interpreter

Face-to-face translation for the Light Phone III. The screen splits in two: your half at the bottom, the other
person's half on top, upside down so it reads the right way across a table. Each of you speaks your own language
and the other half shows the translation, then reads it aloud.

Interpreter isn't made by or affiliated with Light or OpenAI. It uses your own OpenAI API key, so you pay OpenAI
directly for what you use.

<p align="center">
  <img src="screenshots/home.png" width="240" alt="The split screen, English below and German upside down above">
  <img src="screenshots/conversation.png" width="240" alt="A conversation: each half shows the other person's words in its own language">
  <img src="screenshots/settings.png" width="240" alt="Settings: the two languages, read aloud, the OpenAI key">
</p>

## How to use it

1. Tap your half (or hold **volume up**) and speak. Your words appear as you talk.
2. Tap again (or let go). The translation appears on the other half, largest and newest first, and is read aloud.
3. The other person taps their half (or you hold **volume down**) to answer in their language.

The circular arrow on the divider swaps the two languages. CLEAR empties the conversation. SETTINGS picks the two
languages (22 to choose from), turns reading aloud on or off, and holds the key.

## Setup

Get an API key at [platform.openai.com/api-keys](https://platform.openai.com/api-keys), then either:

- **Tool Manager:** open the [Tool Manager](https://github.com/lightphone/light-tool-manager) in a browser on your
  computer, choose Interpreter, paste the key and press "Save to phone"; or
- **On the phone:** SETTINGS › OpenAI key.

The key is encrypted on the phone with an Android Keystore key, and the uploaded form is deleted once it's read.

## Privacy

Only while you're speaking, and only to OpenAI (`api.openai.com`), with your key:

| Step | Model | Sent |
|---|---|---|
| Speech to text, live | `gpt-live-transcribe` (Realtime API) | the microphone audio of that turn, and its language |
| Translation | `gpt-4o-mini` | the transcribed text and the two language names |
| Reading aloud (optional) | `gpt-4o-mini-tts` | the translated text |

There's no analytics, no tracking and no history: the last 20 turns live in memory and are gone when you leave the
tool or tap CLEAR. Nothing is recorded when neither half is listening.

### USB setup (optional)

`UsbSetup.kt` lets a developer send the key over the USB cable with
the `light-setup.py` script. When the tool opens, it tries a local connection to `127.0.0.1:8767`,
which only reaches anything while that script is running with `adb reverse`; otherwise the connection is refused at
once and nothing happens.

## Build

This repo holds only the `tool/` module. Copy it into a checkout of
[light-sdk](https://github.com/lightphone/light-sdk), replacing its `tool/`, then:

```sh
./gradlew :tool:testDebugUnitTest :tool:lintDebug :tool:assembleRelease
```

## License

See [LICENSE](LICENSE).

---

More tools for the Light Phone III: [lp3.sevgjan.dev](https://lp3.sevgjan.dev)
