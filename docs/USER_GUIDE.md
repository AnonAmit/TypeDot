# Using TypeDot

## Installation

Download the signed [TypeDot Android beta](https://github.com/AnonAmit/TypeDot/releases/tag/v0.1.6-beta.1). Use the APK directly, or extract the ZIP and tap the APK inside. The other two source archives on GitHub contain code for developers. Android may ask to allow installs from your browser or file manager. Limit this permission to that app and turn it off again after installation.

**Updating from TypeDot 0.1.5 or AutoKeyboard**

Keep your current installation and choose **Update**. This beta uses the same package ID and test certificate as the previous builds from this project. If Android reports a signature conflict, stop and check that you downloaded the correct file. Uninstalling erases app data including your saved provider keys. A self-built APK may use a different certificate.

Use a test device with Android 8 or newer. Keep another trusted keyboard enabled. Local AI requires a 64-bit ARM or x86 device and enough memory for the selected model. This is an evaluation build. Avoid sensitive text while testing.

1. Launch TypeDot. Tap **Enable keyboard** and enable TypeDot in Android settings. Read the system keyboard warning.
2. Return and tap **Choose TypeDot**. Select it in the system dialog. Tap **Start typing**. Setup is also available from Settings.
3. Open **Home → Playground** and tap the draft field to use the actual selected system keyboard. Other apps receive the same IME. If you chose to skip setup the current keyboard remains active.

## Typing

Tap Shift for one uppercase letter, double tap for caps lock and tap again to release. Hold delete for repeat. Hold a vowel for accented forms. Tap 123 then #+= for symbols. Hold a top-row letter for its number or turn on the optional number row. Use Android’s globe below the keyboard to switch keyboards. Tap the smiley for emoji or hold it to cycle English, Hinglish, Devanagari and Roman Hindi. The last mode converts on space. Conversion is heuristic and works best with common words. Long press space for selection and navigation. The host controls support for editing actions, undo and redo.

Enable the optional number row, sound, compact layout, local corrections and experimental swipe matching in Settings → Keyboard. Personal dictionary entries can be added in Library. Learning is opt-in and retains words and emoji on the device. Turn on learning only where that is appropriate.

## Keyboard size
**Settings → Keyboard → Reset layout** restores a full-width keyboard with four rows, a wide spacebar and a separate bottom area for Android controls. **Show language key beside space** enables an additional globe. Tap the extra key to cycle languages or hold it for the system picker. Increase **Extra bottom space** if the system controls sit unusually high.

To use the height of a different keyboard, choose **Settings → Keyboard → Match Gboard height**. With your phone upright, tap the field to open the keyboard, choose Gboard, then tap **Save height and switch back** and select TypeDot. Use a docked keyboard and leave its tools closed. Turn off **Automatic key height** for manual adjustments.

## Set up writing

**Offline** is the default. Under AI → Local models, review the candidate and license, then choose Download and Confirm or import the exact matching file. Keep the app open for the transfer. Test the installed model, then select it. Selection makes Local primary and switches to Offline. Unload releases an idle model. Delete removes weights, partial data and the corresponding model cache.

**Cloud** requires a provider account and key. In AI open the provider, read the disclosure, enable it and select Use as primary. Enter your own key. Save & test lists models where supported. Choose a chat model or enter its ID and save again. Choose Cloud or Hybrid on the AI tab. An incompatible model may reject temperature or streaming. Custom endpoints require an HTTPS base URL including the version path, without the chat suffix. Changing the endpoint clears its stored key. Configure backup services individually in Fallback.

## OpenRouter and sharing errors

If Improve shows HTTP 402, check the reason shown on the keyboard. **Try free once** appears for eligible credit or output budget errors. This sends a new request to a free model via OpenRouter with your existing key. To change the default model, use **AI → OpenRouter → Select free router → Save provider**. See [OpenRouter troubleshooting](PROVIDERS.md#openrouter) for limits and overrides.

Choose **Copy error** or **Screenshot** on a provider error. On the separate report page press Power and Volume Down together. Swipe across the buttons if needed. To investigate an interrupted keyboard, use **Settings → Diagnostics → Capture next Improve**, try a harmless sample in Playground, then return to Diagnostics and tap **Copy report**. Share only the report.

## Improve a draft

Select up to 4,000 characters or place the cursor in a line. Tap Improve. When a result appears, use the arrows to review alternatives. Compare shows the source. Check facts and tone. Replace edits that selection or line. Insert writes at the right edge of the original selection or at the current cursor. Copy changes the system clipboard. Undo edit is available immediately after a successful change. If the text, selection or input session changed, start over. The keyboard never sends an AI reply. You decide whether to send it.

The full toolbar appears when there are no suggestions. Tap **›** to show the tools while typing, or **‹** to return to suggestions. Swipe along the toolbar to reach Voice and other actions. Use the tone chip to change the current session. Swipe horizontally through the toolbar and choice strips. In Library choose defaults, pin items, create a persona, and select a prompt. Use Profile for a manually selected contact or a contextual override. App profiles match exact editor package names. They do not identify people. Contact nicknames and app package names are omitted from AI payloads.

**Tools** offers translations, grammar, shortening, style changes and replies. Set translation language in Settings → Languages. For a custom instruction, copy your own instruction first. Select the text to transform and choose Custom instruction. For an incoming message, share plain text to TypeDot or paste/type it into the Playground. Choose a reply style in Tools. You can also choose Reply to clipboard in the target editor.

## Other tools

- Voice asks for microphone permission in Settings → Voice. Return to the keyboard, choose a language and speak once. Use Cancel to stop. Improve or translate the transcript using Tools. System recognition can transmit audio independently of AI routing.
- Open Emoji and select a category. Edit favorites toggles membership. To search emoji, template or clip panels on the keyboard, select a search term in the editor and tap Search using selection. The Library also provides typed filters for clips and templates.
- Clipboard access is manual. To keep an entry enable history in Privacy, then tap Save current. Pin to keep a clip past its expiry. Edit it in Library. Delete entries individually or clear them under Data.
- Use Library → Import and export to transfer custom writing records. JSON is readable. Imported entries receive new IDs and no provider assignment. Review all imported text.

## Troubleshooting

| Symptom | Check |
|---|---|
| Keyboard missing | Confirm both setup steps. Check Android physical keyboard preferences. Use the input picker to restore a previous IME. |
| Private input or unavailable editor | Try a normal text field. The app declines protected fields and failed or partial text snapshots. |
| No available model | Check the primary provider, route mode, consent, model ID and internet connection for cloud requests. A circuit breaker can pause a failing service for one minute. |
| Provider rejected request | Check credentials, chat support, rate limits and token or temperature settings. A successful model list does not guarantee generation. |
| Offline model error | Confirm size and revision. Free RAM and disk space, shorten the prompt, close other apps and retry Test. |
| Invalid alternatives | Use a model that follows JSON instructions. Raise the output budget or simplify the prompt. No partial answer is committed. |
| No recognition | Install a supported language pack. Strict on-device recognition requires Android 12+ and installed support. |
| Cannot decrypt after a restore | Remove the invalid local data and configure the provider again. Backups and key export are disabled. |
