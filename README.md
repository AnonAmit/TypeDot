![TypeDot Android AI keyboard in dark mode with Improve, tone and rewrite controls](docs/images/typedot-android-keyboard.png)

# TypeDot • AI keyboard for Android

TypeDot is an Android keyboard for **English, Hindi and Hinglish**. Type offline, switch to Devanagari, or tap **Improve** to rewrite a message without leaving your chat. Review the suggestion, change it or keep your original. You decide when to send.

**[Download APK · 54.1 MB](https://github.com/AnonAmit/TypeDot/releases/download/v0.1.6-beta.1/TypeDot-0.1.6-beta.1.apk)** · [APK in ZIP · 24.9 MB](https://github.com/AnonAmit/TypeDot/releases/download/v0.1.6-beta.1/TypeDot-0.1.6-beta.1.zip) · [Release notes](https://github.com/AnonAmit/TypeDot/releases/tag/v0.1.6-beta.1) · [Verify downloads](docs/VERIFY.md)

> **Public beta · Android 8.0+**
> This build uses the project's test signing certificate. Try it with sample text and keep a second keyboard enabled. The [privacy guide](docs/PRIVACY.md) explains what a keyboard can read and when a provider receives text.

## From a rough draft to a reply

> running late see you at 6

Tap **Improve** and review a suggestion such as **“I’m running late. See you at 6!”** Use **Compare** to see the original, **Replace** to edit the draft, or **Insert** to keep both. If you change your mind, tap **Undo edit** immediately.

<img src="docs/images/review.png" width="480" alt="TypeDot writing panel with an illustrative OpenRouter suggestion and the Replace, Insert and Compare controls">

*The example uses a simulated response. Actual wording depends on your model.*

## Keyboard layouts

![Phone mockups of TypeDot with a light QWERTY keyboard, Hindi Devanagari keys and a right-handed layout](docs/images/keyboard-layouts.png)

*The phone frames and sample messages are mockups. The keyboards come from the Android Compose UI.* [View the setup screen](docs/images/setup.png) · [See the number row](docs/images/number-row.png)

- **Switch languages** by holding the emoji key. Roman Hindi converts familiar words on space. Transliteration and swipe matching are experimental.
- **Adjust the layout** with light and dark themes, a number row, one-handed mode and extra room for Android’s keyboard switcher.
- **Edit in place** with grammar fixes, translation, shorter rewrites, tones and custom instructions. Pin templates for phrases you reuse.
- **Choose where AI runs.** Install a supported LiteRT-LM model for on-device writing, or use your own key for OpenRouter, OpenAI, Gemini, Claude and [other providers](docs/PROVIDERS.md).

## Install and start typing

1. Open the [APK](https://github.com/AnonAmit/TypeDot/releases/download/v0.1.6-beta.1/TypeDot-0.1.6-beta.1.apk) on Android. If you chose the ZIP, extract it first. For a previous build from this project, keep it installed and choose **Update**.
2. Open TypeDot, tap **Enable keyboard** and enable **TypeDot** in Android settings. Return to the app and tap **Choose TypeDot**.
3. Go to **Home → Playground** and try typing. Basic typing works without an account, an API key or a model download.

### Turn on writing tools

| To use | Setup |
| --- | --- |
| On-device AI | In **AI → Local models**, review the license and memory estimate. Download, test and select a model. Keep the mode on **Offline**. Model weights are separate. |
| OpenRouter | In **AI → OpenRouter**, allow processing, set it as primary and enter your own key. Tap **Save & test connection**, then **Select free router → Save provider**. Choose **Cloud** on the AI tab. |
| Another provider | Enable the provider, supply your key and save a compatible chat model. Choose **Cloud** or **Hybrid**. See [setup and troubleshooting](docs/USER_GUIDE.md). |

The OpenRouter model ID is `openrouter/free`. Model availability, rate limits and privacy terms vary. [Troubleshoot HTTP 402 and 403](docs/PROVIDERS.md#openrouter).

## Privacy

TypeDot starts offline. Learning, clipboard history and cloud writing are opt-in. There are no ads or analytics SDKs. When you run a cloud writing action, the selected text or current line and relevant writing instructions can go to your chosen provider. Avoid using writing tools on secrets. System speech recognition has its own privacy settings.

[Privacy policy](docs/PRIVACY.md) · [Security model](docs/SECURITY.md) · [Report a bug](https://github.com/AnonAmit/TypeDot/issues/new/choose)

## For developers

TypeDot is a native Kotlin input method built with `InputMethodService` and Jetpack Compose. The [app](app) module handles Android integration and storage. The [engine](engine) module contains language rules, editing safeguards, model routing and provider clients.

Use JDK 21, Android SDK Platform 37.2 and Build Tools 37.0.0.

```sh
git clone https://github.com/AnonAmit/TypeDot.git
cd TypeDot
./gradlew :engine:test :app:testDebugUnitTest :app:lintDebug :app:assembleDebug
```

[Build and testing](docs/BUILD.md) · [Architecture](docs/ARCHITECTURE.md) · [Change log](CHANGELOG.md) · [Third-party notices](docs/BUILD.md#third-party-notices)

## Ownership

TypeDot is an independent project owned and maintained by [**AnonAmit**](https://github.com/AnonAmit). The app has no affiliation with Google or Nothing Technology. The [dictionary license](app/src/main/assets/SCOWL.txt), model licenses and provider terms apply separately.
