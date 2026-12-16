# Architecture

A single Android process owns the settings activity and the system-bound IME. Both observe a shared repository injected by Hilt. The service owns transient editor state and cancels work at input boundaries. The activity uses a ViewModel for settings. Android framework integration, Compose layouts and durable data live in app. Pure Kotlin domain logic, provider adapters and input transformations live in engine so that they can be exercised without a phone.

An explicit gesture captures an editable range. Editor identity, selection and a snapshot protect the later edit. AI receives only the target text plus configured instructions. Providers have independent consent and credentials. Local model installation is separate from the APK. Room holds user library records, DataStore holds settings and Android Keystore protects private data. Optional commercial integrations must remain independent of typing and the default build.

## Runtime responsibilities

| Component | Lifetime and responsibility |
|---|---|
| AutoApp and Store | Hilt process graph. DataStore settings flow, encrypted Room records, key lookup and expiry scheduling |
| MainActivity and SettingsModel | Setup, navigation, system picker, settings and library flows. The playground opens the selected system IME |
| AutoIme and ConnectionPort | Android input lifecycle, key commands, field gating, extracted text and exact selection edits |
| Keyboard and Panels | Compose keyboard and scrollable action panels, transient panel state |
| Studio | Current editor session, speech recognizer, clipboard gestures, cancellable request and preview |
| Writer and Router | Route policy, network state, capability adapters, retry, cooldown and aggregate usage |
| Models | Process-scoped serialized CPU engine, fresh conversation per request, app-private verified files and discardable caches |
| ClipExpiry | One-time WorkManager task for a stored, expiring clip. No clipboard access or network work |

The service owns lifecycle, saved-state and view-model tree owners for its ComposeView. Application startup does not create a model or a recording session. An action starts a cancellable job in the service scope. Finishing input cancels speech and generation and disposes request data. Native initialization is synchronous on an IO thread and may finish before cancellation is observed. Model state is unloaded manually or on service destruction.

## Editing contract

1. Reject protected types, unknown input classes, private flags and high-risk hints before any read.
2. Snapshot an exposed, non-partial editable buffer up to 32,768 UTF-16 units. Use the exact selected range or the current newline-delimited line. Block empty, suspicious or over-4,000-character targets.
3. Resolve manual overrides, a manually chosen contact profile or exact package profile and global defaults. Prompt and persona provider preferences are applied only through the existing consent and mode checks. Template placeholders reference structured data fields.
4. The HTTP layer sends a structured task plus JSON data. Only explicit requests reach the router. Cloud recipients require an enabled config, an allowed mode and connectivity. A backup also needs the per-provider fallback flag. Network cancellation propagates to Retrofit calls. The model list and generation response readers run on the OkHttp dispatcher, away from the Android UI thread. No automatic redirects on authenticated API calls.
5. Require at least two distinct, bounded, valid text alternatives. Rank using token overlap, missing names and numbers, length drift and an unchanged-output penalty. These are heuristics and cannot establish semantic preservation.
6. Reject changed input sessions, applications, buffers or selections. Before a deliberate edit, finish host composition and recheck. Set and verify the target selection where needed. Use one commitText call. Undo constructs an inverse snapshot and goes through the same guard. Android offers no atomic compare-and-swap across processes. An uncooperative or asynchronous host can reject a selection or race an edit.

## Storage and evolution

AES-GCM uses a fresh provider-generated IV and binds each payload to its preference key or record ID as additional authenticated data. Secret values are separate from provider settings. The Keystore alias is per application installation. The Room migration adds the optional expiry column with a zero default. Editing data is not automatically synced to a server.

Settings, editing and networking use separate lifetimes and pure domain types. Multiple Gradle modules for each settings route would add build cost without an independent release boundary. New cloud wire formats can implement AIProvider. New input languages can add layouts and language rules to Language.kt and Keyboard.kt. Adding any account, billing, paid entitlement, opt-in sync or aggregate usage integration should use an optional application dependency or build flavor, with no dependency from the typing engine. The current distribution contains no login, purchases, analytics, ads or sync implementation.
