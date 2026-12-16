# TypeDot privacy policy

TypeDot is an independent keyboard by AnonAmit. It works without an account. This build has no advertising, analytics or crash-reporting SDK.

## While typing
Android gives the selected keyboard access to the current editor. TypeDot uses nearby text for local suggestions and capitalization, and uses editable ranges for deliberate edits. The app does not keep a draft, AI response or audio history. Android and host apps control their own storage.

In known password, numeric, private and certain other restricted fields the keyboard disables extraction, AI, learning, clipboard features and suggestions. Field labels and flags vary by app. Content filters can miss secrets and can also block ordinary dates or numbers. Never use writing tools with credentials or private financial information. Keep local learning off if you type secrets in plain text.

## Writing requests
The default mode is offline. Cloud writing requires enabling a provider, choosing a model and selecting Hybrid or Cloud. Starting an action can transmit a selection, the current line or other explicitly supplied text, plus context, language, tone and writing instructions including configured examples. A preferred service in an active prompt or persona may take precedence. Additional recipients must be individually enabled for fallback. Providers, including any downstream services used by a gateway, can apply their own retention, usage and billing terms. Check the destination before entering a key. Connection tests send the key to the provider to list models. For OpenRouter, the test also checks the key and available spending limits. It sends no draft. Try free once resubmits the requested text to OpenRouter, which chooses an available free model. Its downstream provider can vary between requests. Downloads contact Hugging Face and its file hosts.

## On this device
Settings, keys and library records are encrypted with AES-GCM using a non-exportable Android Keystore key. Android may use software security on some devices. Record identifiers and expiration timestamps are visible in the local database. Model files and runtime caches are stored separately. Routine usage statistics consist of aggregate counts, reported token totals and last successful generation time.

## Error reports
The separate screenshot page uses a provider name from the built-in list, HTTP status, a fixed category and instructions, app version and Android API level. It excludes server messages, keys, model IDs and drafts. Taking a screenshot saves an image under your device’s usual photo and backup settings.

The optional Improve test starts off. **Capture next Improve** saves fixed progress and outcome codes for one attempt in app-private preferences. It also stores a process ID, start time and completion flag to identify interrupted tests. On Android 11 or later it can check the app’s own process exit reason. It never reads system traces or saves exception text. The test does not automatically upload a report. Use **Clear test** or erase app data to remove it. **Copy report** and **Copy error** place a summary on the system clipboard. Delete copies and screenshots separately.

## Keyboard height
The optional height tool uses Android’s reported keyboard size in TypeDot’s own window and checks which keyboard is selected. It saves the chosen height with the layout preferences. It does not capture screenshots, retain the selected keyboard’s identifier or send a request.

## Local history

Learning and clip storage start off. Learning keeps individual words, frequency counts and recent emoji. Clipboard access requires an explicit action. Save current stores a permitted text item. Unpinned entries expire after the chosen duration and cleanup can be deferred by Android. Pinned items remain until removed. Copying a result puts it on the system clipboard where other permitted apps may read it. User exports contain readable writing preferences, examples and templates. Keep exports secure.

## Speech and deletion
Voice requires microphone permission. Strict on-device mode needs a supported Android speech engine. System recognition may send audio to its provider independently of the writing mode. Cancel stops the session. TypeDot does not store recordings.

Use Settings → Data to clear entries, usage or app data. Android Settings → Apps → TypeDot → Storage → Clear storage also removes application data including caches. Remove exported files and clear system clipboard separately. This cannot delete information already received by a provider.
