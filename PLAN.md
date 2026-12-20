# Embersmith — plan

Embersmith is an Android app where you talk to a coding agent from your phone, using your own
model keys. v0.1 made the shell real (one chat surface, three providers, keys on device).
v0.2.0 added provider depth, release hygiene, a SAF workspace with reviewable unified diffs,
and chat polish. v0.3.0 turns the workspace into a real file manager and gives the model
file/image tools, two more providers, and configurable EmberAgents. v0.3.1 renames the app to
Embersmith and moves the package, tool protocol and agent naming to the new identity. v0.3.2
removes action limits, adds any-file-type creation, a multi-call tool protocol, model search
and brand marks, OpenRouter free-tier handling and Kimi-on-NIM support.

Status: **v0.1 verified on a physical phone; v0.3.2 built and unit-tested (164 JVM tests),
lint clean apart from dependency notices, release signed with the local keystore. The 0.3.2
device pass is open.** Design brief: [DESIGN.md](DESIGN.md). Build steps: [README.md](README.md).

---

## 1. Scope

### In v0.1

- One chat screen: streaming replies, stop, retry, copy code, plain text + fenced code blocks.
- Settings with a provider list and an "Add API key" sheet.
- Three providers, direct from the device: **Google AI Studio (Gemini)**, **Cloudflare
  Workers AI**, **NVIDIA NIM**.
- Model picker per provider, with a curated catalog so the first run needs no network.
- Keys encrypted with the Android Keystore, never logged, never backed up.
- Dark and light themes from one palette, following the system setting.

### Not in v0.1

- File access, project workspaces, git, running builds, applying diffs. That is the agent
  loop and it comes after v0.1 (see §7).
- Accounts, sync, cloud storage, telemetry.
- More than one conversation at a time. v0.1 has one session that survives restarts.
- Image or audio input.

### Delivered in 0.2.0 (the combined milestone)

- **Chat polish + errors.** Markdown prose and syntax-highlighted code blocks; copy reply,
  regenerate, edit last ask; token usage meta when reported; structured provider errors with
  kind-specific hints, Retry countdown from `retryDelay`/`Retry-After`, Switch model, and
  one-tap fallback for retired models.
- **Sessions.** Drawer with search, previews, rename, delete and Markdown export; one JSON
  file per session with one-time migration of the v0.1 file.
- **Provider depth.** Grouped model switcher with quota notes, refresh from saved key,
  cached catalogs (`filesDir/models.json`), and merged curated/remote lists.
- **Workspace + diffs.** SAF folder picker with persisted permission, searchable file tree,
  attached files as prompt context, `diff` fenced blocks parsed into per-hunk review cards
  with Apply/Undo through SAF, and copy-build-command.
- **Release hygiene.** 0.2.0 version bump, R8 + resource shrinking with keep rules, optional
  signing from `keystore.properties` or environment, `scripts/keystore.sh`, CI workflow.

### Delivered in 0.3.0

- **File manager.** SAF tree picker plus Embersmith-owned storage; browse into any subfolder to set
  the working directory, go to parent/root, search recursively, create folders; the tree URI
  and directory persist and restore.
- **Model tools.** Provider-neutral `ember_tool` JSON fence, executed against the working
  directory: `list_files`, `read_file`, `write_file`, `create_folder`, `read_image`, bounded
  to 8 steps; tool JSON hidden, runs shown as status cards.
- **Vision input.** `ModelRef.vision`, image attachments and `read_image`, OpenAI-compatible
  data URLs and Gemini `inline_data`, 4 images / 12 MB per ask, not persisted in sessions.
- **Providers.** OpenRouter and Groq clients, codecs, curated catalogs and validation.
- **EmberAgents.** Named specialists with own model + mission, stored in
  `filesDir/emberagents.json`; parent model can delegate via `ember_agent`, one level deep,
  with findings/failure/usage returned.
- **Launcher.** New generated anvil artwork cut into a transparent adaptive foreground.

### Delivered in 0.3.1

- **Rename.** App label, package/namespace and applicationId (`dev.embersmith.app`), theme,
  classes (`EmbersmithApp`, `EmbersmithTheme`, `EmberAgent`), export copy, User-Agent,
  tool protocol (`ember_tool` / `ember_agent`), agent store (`emberagents.json`), keystore
  defaults and docs now say Embersmith. Existing Anvil app data is not migrated; the new
  package installs alongside it.
- **Logo.** New "First Cut" mark: an isometric graphite ingot with an ember chisel slot and
  one flying chip; replaces the 0.3 anvil placeholder. Source and prompt are in
  `artwork/embersmith-logo.md`, rebuilt with `artwork/make-icons.py`.
- **Workspace navigation.** Breadcrumb trail in the sheet jumps to any ancestor in one tap;
  a "Change folder" action reopens the picker without closing the workspace; folder rows
  show a chevron and announce "Open as working directory"; the X now only dismisses the
  sheet, with a separate "Stop using this folder" action.

### Delivered in 0.3.2

- **No action limits.** The agent loop has no step cap; a repeat guard stops an identical call
  after three tries. Tool caps were raised (32 files per batch, 120k batch chars, 1M-char
  writes, 10k indexed files).
- **Any file type.** New file dialog with 28 types plus a custom extension; `create_file` and
  `append_file` tools; every text extension writable.
- **Tool protocol 2.** Multiple calls per reply, `ember_tool` or `tool` fences, object or array
  blocks, args as object or JSON string, regex/case-sensitive search.
- **Model picker.** Search, "Show Every Model", per-provider expansion, brand icons, and
  OpenRouter free-tier labels with a `:free`-only list.
- **Kimi K3.1 Pro on NIM.** Curated vision entry, Kimi sampling, reasoning-content streaming.
- **Motion.** Animated copy confirmation, composer morph, panels, tool cards and status dots.

---

## 2. Design direction

Five lines, from the unslop process. The full brief is in [DESIGN.md](DESIGN.md).

- **Product.** A phone workspace where a coding agent writes and changes Android apps, using
  model keys you already own.
- **Character.** Exact, workmanlike, a little warm.
- **World.** A night workshop: anodized graphite metal, bench light, an ember at rest.
- **Moments.** The code block inside a reply (mono, hairline, copy), and the provider rail
  under the title that shows which model is live.
- **Signature.** A block caret in ember that sits at the end of streaming text and in the
  composer. Nowhere else.

---

## 3. Screens

### Chat (start destination)

| State | What it shows |
| --- | --- |
| No key saved | "No model connected", one line of explanation, primary action "Add API key" |
| Key saved, empty session | "Start a session", one line, three example asks that fill the composer |
| Conversation | User turns in a raised card, assistant turns as plain text on the page |
| Streaming | Ember caret at the end of the text, composer turns into Stop |
| Failed | Negative dot, one line of the provider's message, Retry |

Top bar: session title, then a mono rail `Google AI Studio · gemini-4-hydrogen` with a status
dot, and a settings icon. Composer: one field, one send button, no attachment row in v0.1.

### Settings

- **Providers.** Three rows, 64 tall: name, the model in use or "No key added", and either
  "Add key" in ember ink or a quiet "Connected" with a green dot. Tapping opens the key sheet.
- **Default model.** Row with the model id in mono; opens a radio list.
- **About.** Version.

### Add API key (bottom sheet)

Provider radio list, then the key field (masked, with Show/Hide), plus an Account ID field
for Cloudflare. A quiet "Where to get a key" link opens the provider console. Save is
disabled until the input looks plausible.

---

## 4. Architecture

```
app/src/main/java/dev/embersmith/app/
├── EmbersmithApp.kt                 Application + AppContainer (manual service locator)
├── MainActivity.kt
├── data/
│   ├── chat/                   ChatEngine, RemoteChatEngine (SSE → ChatEvent)
│   │                           ChatStore + FileChatStore (one session, atomic JSON file)
│   ├── agent/                  AgentChatEngine, AgentTools, EmberAgent, FileAgentStore
│   ├── keys/                   KeyVault + KeystoreKeyVault (AES-GCM, Keystore key)
│   ├── model/                  ProviderId, ModelRef, ModelCatalog, ChatMessage, ChatEvent, prompt
│   ├── net/                    ProviderHttp (OkHttp + SSE framing), error mapping
│   ├── provider/               GeminiClient, WorkersAiClient, NimClient, LlmClient, KeyValidator
│   └── settings/               SettingsRepository + DataStoreSettingsRepository
├── ui/
│   ├── chat/                   ChatScreen, ChatViewModel, message components, block parser
│   ├── settings/               SettingsScreen, SettingsViewModel, AddKeySheet
│   ├── nav/EmbersmithNav.kt
│   └── theme/                  Color, Type, Dimens, Theme
└── res/                        Inter (400/500/600), JetBrains Mono (400/500), launcher, strings
```

- **UI → ViewModel → repository → engine.** No Android types below the ViewModel.
- Chat state is a single `StateFlow<ChatUiState>`; the engine emits `ChatEvent.Delta/Done/Failed`.
- Every engine call runs in `viewModelScope` and is cancelled by Stop or by leaving the screen.
- New dependencies stay small: OkHttp, kotlinx.serialization, DataStore, DocumentFile,
  Compose. No DI framework, no Room (history is one JSON file per session).
- v0.2 adds `ProviderErrorParser`, `ModelCache`, `SessionStore`/`FileSessionStore`,
  `UnifiedDiff`, `WorkspaceRepository`/`SafWorkspaceRepository`, and UI modules for the
  markdown/syntax parsers, sessions drawer, model switcher, workspace sheet and diff cards.
- v0.3 adds `AgentChatEngine` wrapping the remote engine, `AgentTools` (parser + workspace
  executor), `EmberAgent`/`FileAgentStore`, vision encoding in `LlmClient`, and the
  `WorkspaceSheet` file manager, `AgentSheet` and tool-run cards.

### Data flow of one turn

1. `ChatViewModel.send()` appends the user message and an empty assistant message.
2. It builds `ChatRequest(model, messages)` and collects `engine.stream(request)`.
3. Each `Delta` appends to the assistant message, so Compose recomposes as tokens land.
4. `Done` marks it complete, `Failed` shows the message and a Retry action.
5. Stop cancels the job and keeps the partial text.

---

## 5. Providers

| | Google AI Studio | Cloudflare Workers AI | NVIDIA NIM | OpenRouter | Groq |
| --- | --- | --- | --- | --- | --- |
| Endpoint | `POST https://generativelanguage.googleapis.com/v1beta/models/{model}:streamGenerateContent?alt=sse` | `POST https://api.cloudflare.com/client/v4/accounts/{accountId}/ai/run/{model}?stream=true` | `POST https://integrate.api.nvidia.com/v1/chat/completions` | `POST https://openrouter.ai/api/v1/chat/completions` | `POST https://api.groq.com/openai/v1/chat/completions` |
| Auth | `x-goog-api-key: <key>` | `Authorization: Bearer <token>` | `Authorization: Bearer nvapi-…` | `Authorization: Bearer sk-or-…` | `Authorization: Bearer gsk_…` |
| Extra field | — | Account ID | — | `HTTP-Referer`, `X-Title` attribution | — |
| Body | `contents[{role,parts}]`, `systemInstruction`, `generationConfig` | `messages[]`, `stream` | OpenAI shape: `messages[]`, `stream: true` | OpenAI shape | OpenAI shape |
| Delta path | `candidates[0].content.parts[*].text` | `response` | `choices[0].delta.content` | `choices[0].delta.content` | `choices[0].delta.content` |
| End of stream | last chunk, no sentinel | `data: [DONE]` | `data: [DONE]` | `data: [DONE]` | `data: [DONE]` |
| Default model | `gemini-4-hydrogen` | `@cf/qwen/qwen2.5-coder-32b-instruct` | `nvidia/nemotron-3.5-lightning-30b-a3b` | `anthropic/claude-sonnet-4` | `llama-3.3-70b-versatile` |

Implementation notes:

- One `OkHttpClient` with `readTimeout(0)` for SSE, a 30 s connect timeout, and a
  `User-Agent: Embersmith/0.3 (Android)` header.
- NIM, OpenRouter and Groq are OpenAI-compatible, so they share one client family.
- Errors map to one line each: 401/403 → "Key rejected", 404/410 → "That model is no longer
  available — pick another in Settings", 429 → "Rate limit, try again in a moment",
  5xx/timeout → "Provider is not answering". The raw body is never shown.
- Live check (Dec 2026): Gemini answers a bad key with **400**, not 403, so its validator maps
  400 to Auth; Cloudflare answers **401**; NIM's `GET /v1/models` answers **200 without a
  key**, so its validator spends one token on a real completion instead (bad key → 403).
  OpenRouter's `/models` is public, so it also spends a 1-token probe; Groq's `/models`
  answers **401** without a key and validates for free.
- Model ids are pinned to the December 2026 catalogs (Gemini 4 / Qwen2.5-Coder on Workers AI /
  Nemotron 3.5 on NIM). They will drift; the M3 "refresh models from key" action fixes that.

---

## 6. Security

- Keys live in `KeystoreKeyVault`: an AES-256-GCM key generated in the Android Keystore
  (non-exportable), ciphertext in app-private storage. Removed with the app.
- `android:allowBackup="false"` and data-extraction rules exclude everything, so keys never
  reach a backup or a device transfer.
- No request logging: OkHttp logging interceptor is not included, and headers are never
  written to logcat.
- Keys are shown masked in the sheet and are never rendered back in full after saving.
- All traffic is HTTPS to the provider the user picked. No proxy, no analytics.
- Residual: the Keystore key is usable while the device is unlocked (no
  `setUserAuthenticationRequired`), the vault write is temp-file + rename rather than fsync'd,
  and the SSE parser buffers one event with no line-length cap. None of these is a key leak;
  they are deliberate v0.1 trade-offs.

---

## 7. Milestones

**M1 — Skeleton (done).** Gradle project, Compose theme, navigation, chat shell, settings
shell, key sheet. Acceptance: `assembleDebug` passes, both screens render in both themes.

**M2 — Keys and storage (done).** `KeystoreKeyVault` (AES-256-GCM, non-exportable Keystore
key, versioned payload, self-heals on Keystore invalidation), DataStore-backed
`DataStoreSettingsRepository`, real key validation before saving (Gemini `GET /models`,
Cloudflare 1-token run probe, NIM `GET /v1/models`), remove key, one-line error in the sheet,
`saving` state on the save button.

**M3 — Provider clients (done).** OkHttp SSE transport with cancellable calls, `GeminiClient`,
`WorkersAiClient`, `NimClient`, `RemoteChatEngine`, error mapping to fixed messages, blank-reply
handling. 24 JVM tests cover SSE framing and all three codecs, including the Cloudflare
`@cf/...` URL shape and Gemini role merging.

**M4 — Chat surface (done).** Streaming caret inline at the end of text, stop/retry, code
block copy with a 1.5 s confirmation, timestamps, one session persisted to
`filesDir/session.json` via temp-file swap, "New session" action, session title from the
first ask, scroll-to-tail while streaming. 10 view-model tests cover streaming, empty reply,
failure, stop, stop-before-text, retry, restore, restore-vs-send race, new session and send
guards.

**M5 — Device pass (v0.1 done; 0.3.1 open).** v0.1 was installed and confirmed working on a
Redmi Note 9 Pro / RisingOS 9 (Android 15). For 0.3.1 still to check on the phone: the file
manager on both device and Embersmith storage, folder restore, tool runs and diffs, vision
attachments, EmberAgent create/edit/delegate, both themes, TalkBack labels, keyboard
behaviour and real streaming against all five providers.

**M6 — Release (done except keystore).** README, design brief, changelog, CI workflow, R8
keep rules, optional signing config, `scripts/keystore.sh` and version 0.3.1 are in.
`assembleRelease` was verified to minify and package unsigned. Still open: run
`scripts/keystore.sh` with your own password to produce and back up a release keystore,
then build a signed APK.

**M7 — Combined v0.2 milestone (done in code).** Provider depth (model refresh/cache, token
usage, structured errors and fallback), workspace + diffs (SAF folder, context attachments,
per-hunk apply/undo), chat polish (markdown, syntax highlighting, sessions drawer, message
actions), and release hygiene.

**M8 — v0.3 agent milestone (done in code).** File-manager workspace with directory restore,
the `ember_tool` loop (list/read/write/folder/image), vision attachments, OpenRouter and Groq,
EmberAgents with delegation/usage/error return, and the generated launcher. 109 JVM tests
cover the new parsers, codecs, workspace rules, vision payloads and agent paths.

---

## 8. Build and run

Requires JDK 21 and an Android SDK with platform 35.

```bash
export JAVA_HOME=/home/unfayd/toolchains/jdk-21.0.13.1+2
cd /home/unfayd/embersmith
./scripts/build.sh                 # assembleDebug, APK in app/build/outputs/apk/debug/
./scripts/build.sh test            # 109 JVM unit tests
./scripts/build.sh lint            # lintDebug
./scripts/build.sh assembleRelease # minified release APK (signed when signing inputs exist)
./scripts/build.sh install         # with a phone on adb
./scripts/keystore.sh              # create a release keystore (git-ignored)
```

`local.properties` points at `/home/unfayd/Android/Sdk`. `gradle-wrapper` uses Gradle 8.10.2,
AGP 8.7.3, Kotlin 2.0.21, Compose BOM 2024.12.01, minSdk 26, target 35.

To build on the phone itself, any of the phone IDEs (AIDE-style editors, Termux + Gradle, or
a desktop CI runner) works, but v0.1 is verified from this machine and installed over adb.

---

## 9. Open questions

1. ~~Name and package.~~ Decided: **Embersmith**, `dev.embersmith.app`.
2. **First-run model.** Which provider should be the default suggestion when no key exists?
3. ~~History.~~ Decided: one session, kept across restarts, cleared by "New session".
4. ~~History.~~ Decided: multiple sessions, one JSON file each under `filesDir/sessions`.
5. ~~v0.2 direction.~~ Decided: all three directions combined. Workspace uses a SAF folder
   (`OpenDocumentTree` + persisted permission) with attached files as context and unified
   diffs parsed from `diff` fenced blocks, applied through SAF with per-hunk decisions.
   Git integration and an on-device build runner remain out of scope for 0.2.0.
