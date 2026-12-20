# Embersmith

[![Latest release](https://img.shields.io/github/v/release/Unfayd/Embersmith?color=e06c2f)](https://github.com/Unfayd/Embersmith/releases/latest)
[![License: Apache 2.0](https://img.shields.io/badge/license-Apache--2.0-blue.svg)](LICENSE)

An Android app where you talk to a coding agent from your phone, using your own model keys.
Built with Kotlin and Jetpack Compose, with no backend of ours: your keys stay on your device
and requests go straight to the provider you pick.

**Version 0.3.2** — five providers, an in-app working-directory file manager, multi-file model
tools for files and images, installable `SKILL.md` skills with `@` mentions, and configurable
EmberAgents that can receive delegated missions. Includes the 0.2 chat polish, sessions, model
refresh and reviewable unified diffs. Previously released as Anvil; the package, tool protocol
and agent names now use Embersmith. See [PLAN.md](PLAN.md) for the roadmap and
[DESIGN.md](DESIGN.md) for the visual system.

<img src="docs/screenshots/01-session.png" width="240" alt="New session screen"> <img src="docs/screenshots/02-skills.png" width="240" alt="Skills installed in Settings"> <img src="docs/screenshots/03-settings.png" width="240" alt="Providers and models in Settings">

## Install

Download the signed APK from
[Releases](https://github.com/Unfayd/Embersmith/releases/latest) and open it on Android 8.0
(API 26) or newer. Sideloading requires allowing installs from your browser or file manager.

Bring your own API key for one or more of Google AI Studio, Cloudflare Workers AI, NVIDIA NIM,
OpenRouter or Groq. Embersmith never ships keys and never proxies your traffic through a server
of ours.

## What works

- **Chat** — streaming replies with an ember caret, Stop, Retry, Regenerate, copy reply,
  copy code, and edit the last ask. Markdown headings, lists, quotes, rules, bold, italic,
  inline code and links render in prose; code fences get a copy button and keyword/string/
  comment/number highlighting for Kotlin, Java, Python, JS/TS, JSON, shell and SQL.
- **Actionable errors** — provider replies are parsed into kinds (auth, retired model, rate
  limit, quota/credits, too long, server, network, bad request). The card shows a short
  explanation, a Retry countdown from the provider's `retryDelay`/`Retry-After`, a
  "Switch model" action, and when a model was retired, a one-tap "Use <next model>" action.
  Raw provider prose is never displayed.
- **Token usage** — when a provider reports token counts, each reply shows `in→out tok`
  beside its model label.
- **Sessions** — a navigation drawer lists every saved conversation newest first, with
  search, previews, rename, delete with confirmation, and export to Markdown through the
  system share sheet. Sessions are one JSON file each under `filesDir/sessions`; the v0.1
  `session.json` is migrated once on first use. Empty sessions are never written.
- **Models and providers** — Google AI Studio (Gemini), Cloudflare Workers AI, NVIDIA NIM,
  OpenRouter and Groq, called directly from the phone. Tap the model rail under the title (or the model row
  in Settings) to open the grouped switcher: quota notes per provider, active marker, and
  refresh from the saved key. Search models by name, expand "Show Every Model" or one
  provider at a time, and recognise families by their brand mark. Refreshed lists are cached
  in `filesDir/models.json`. Gemini and NIM trust the provider's list over the pinned catalog
  so retired ids drop out; Workers AI keeps curated ids plus filtered remote chat models.
  A free-tier OpenRouter key lists only `:free` models and is labelled "free" in Settings.
  The switcher is also where "Switch model" from an error card lands.
- **Keys** — added from Settings → Providers → Add key. The key is verified against the
  provider before saving, encrypted with AES-256-GCM under a non-exportable Android Keystore
  key, and never logged or backed up. Cloudflare also needs the account ID.
- **Workspace file manager** — choose a device folder with Android's picker or use private
  Embersmith storage with no storage permission. Browse into any subfolder to make it the working
  directory, go back to its parent or the picked root, search recursively, and create new
  folders or files of any type. The current directory and tree URI are restored on later launches. Attach up to
  12 text files as context (20k chars per file, 60k total), and copy `./gradlew assembleDebug`.
- **Model tools** — with a working directory open, the model can use a provider-neutral tool
  loop with no step cap to list files (optionally recursive), read up to 32 files in one
  `read_files` step, search text across the working directory with `search_files` (plain or
  regex), create folders, and write any text file type. Several tool calls in one reply all
  run in order, and a repeat guard stops a model that reissues the identical call. Tool JSON
  is hidden from the reply and each run appears as a status card. Reads are size bounded,
  paths must stay relative to the working directory, and writes require the folder permission
  you granted.
- **Vision input** — models marked **Vision** can receive PNG, JPEG or WebP images from the
  working directory, either attached from the file manager or read through `read_image`.
  Non-vision models cannot attach images. Up to 4 images and 12 MB per ask; image Base64 is
  built off the UI thread and is not stored in session JSON.
- **EmberAgents** — Settings → EmberAgents lets you create named specialists such as coder,
  debugger and designer, each with its own model and mission prompt. The chat model can
  delegate a bounded task with `ember_agent`; the specialist can use file tools but cannot
  delegate again. Its findings, success/failure and token usage return to the parent run.
- **Skills** — Settings → Skills → **Add skills** pastes a public GitHub repository link;
  Embersmith downloads the repository zip, finds every `SKILL.md` and installs each skill
  folder with its frontmatter name, description and supporting files. Typing `@` in the chat
  composer shows installed skills and EmberAgents; pick one to mention it. Skill descriptions
  stay as a short index in the prompt until a skill is mentioned, then its instructions are
  loaded for that turn. Skills are instructions only: scripts are never executed.
- **Copy and motion** — reply, code-block and build-command copy actions animate into a
  check with haptic feedback; panels, tool cards, status dots and list items settle with
  short, calm transitions.
- **Diff review** — when the model answers with a `diff` fenced block, Embersmith parses it into
  per-file cards. Each hunk has Approve/Reject controls (or Approve all); Apply writes the
  accepted hunks into the workspace through SAF, verifies context against the file on disk,
  and refuses stale hunks instead of guessing. An applied diff shows Undo for the session,
  which restores the previous file or deletes a newly created one. New and deleted files are
  supported; paths must be relative to the workspace root.
- **Theme** — night-workshop warm graphite ramp in dark and light, following the system,
  with ember accent, Inter and JetBrains Mono.

## Build

Needs JDK 21 and an Android SDK with platform 35. Point Gradle at the SDK with
`ANDROID_HOME` or a `local.properties` file (`sdk.dir=/path/to/Android/Sdk`).

```bash
./gradlew :app:assembleDebug       # debug APK
./gradlew :app:testDebugUnitTest   # 164 JVM unit tests
./gradlew :app:lintDebug           # Android lint
./gradlew :app:assembleRelease     # minified signed release APK (with signing inputs)
./scripts/build.sh test            # shorthand for the same tasks
```

Toolchain: Gradle 8.10.2, AGP 8.7.3, Kotlin 2.0.21, Compose BOM 2024.12.01, OkHttp 4.12.0,
kotlinx.serialization 1.7.3, DataStore 1.1.1, DocumentFile 1.0.1. minSdk 26,
target/compile 35.

### Release signing

`assembleRelease` enables R8 minification and resource shrinking with the keep rules in
`app/proguard-rules.pro`. Without signing inputs, Gradle still builds and minifies an
unsigned APK (`app/build/outputs/apk/release/app-release-unsigned.apk`).

To create a keystore and get the export lines:

```bash
./scripts/keystore.sh                # creates release/embersmith-release.jks (git-ignored)
```

Release builds are signed with a maintainer-held keystore. `release/` and
`keystore.properties` are git-ignored and must never be committed — only the signed APK is
published. The release build reads signing values from `keystore.properties` or from
environment variables, in that order:

| Property | Environment variable |
| --- | --- |
| `storeFile` | `EMBERSMITH_KEYSTORE_FILE` |
| `storePassword` | `EMBERSMITH_KEYSTORE_PASSWORD` |
| `keyAlias` | `EMBERSMITH_KEY_ALIAS` |
| `keyPassword` | `EMBERSMITH_KEY_PASSWORD` |

When all four are present the release APK is signed and lands as `app-release.apk`. Keep
the keystore backed up: losing it means the installed release build cannot be updated.

## First run

1. Install and open Embersmith. With no key saved the chat screen offers **Add API key**.
2. Pick a provider, paste the key (and the Cloudflare account ID), tap **Save key**.
   Embersmith checks the key with the provider first; a rejected key shows one line and is not
   saved. After saving, the model list refreshes from the key when the provider allows it.
3. Ask something. The reply streams into the chat; the ember caret shows while text arrives.
4. Open the folder icon left of the composer to choose a workspace folder and tap files to
   attach as context. Include instructions like "update app/Main.kt" and the model can reply
   with a `diff` fenced block, which appears as a reviewable card you can approve, apply and
   undo.

Console pages for keys are linked in the key sheet:

| Provider | Key console | Notes |
| --- | --- | --- |
| Google AI Studio | https://aistudio.google.com/apikey | header `x-goog-api-key` |
| Cloudflare Workers AI | https://dash.cloudflare.com/profile/api-tokens | token needs Workers AI access; account ID is on the dashboard |
| NVIDIA NIM | https://build.nvidia.com | keys start with `nvapi-` |
| OpenRouter | https://openrouter.ai/keys | `/models` is public, so validation spends a 1-token probe |
| Groq | https://console.groq.com/keys | keys start with `gsk_`; `/models` validates without tokens |

## Layout

```
app/src/main/java/dev/embersmith/app/
├── EmbersmithApp.kt              Application + AppContainer (manual service locator)
├── MainActivity.kt
├── data/
│   ├── agent/               AgentChatEngine, AgentTools, EmberAgent, AgentStore/FileAgentStore
│   ├── skills/              SKILL.md parser, GitHub zip installer, @mention matching
│   ├── chat/                ChatEngine, RemoteChatEngine, ChatSession, SessionStore/FileSessionStore
│   ├── keys/                KeyVault, KeystoreKeyVault
│   ├── model/               ProviderId, ModelCatalog, ChatMessage, ChatEvent, prompts
│   ├── net/                 ProviderHttp (OkHttp + SSE), ProviderErrorParser, error mapping
│   ├── provider/            GeminiClient, WorkersAiClient, NimClient, LlmClient, KeyValidator
│   ├── settings/            SettingsRepository, DataStoreSettingsRepository, ModelCache
│   └── workspace/           WorkspaceRepository/SafWorkspaceRepository, UnifiedDiff
└── ui/
    ├── chat/                ChatScreen, ChatViewModel, SessionDrawer, ModelSwitcherSheet,
    │                        WorkspaceSheet, DiffCard, MessageComponents, Markdown, Syntax, Blocks
    ├── settings/            SettingsScreen, SettingsViewModel, AddKeySheet, AgentSheet, SkillSheet
    ├── nav/                 EmbersmithNav
    └── theme/               Color, Type, Dimens, Theme
```

Design brief: [DESIGN.md](DESIGN.md). Plan and provider matrix: [PLAN.md](PLAN.md).
Changes: [CHANGELOG.md](CHANGELOG.md).

## Security and privacy

- Keys: Android Keystore AES-256-GCM, ciphertext in `filesDir/vault`, excluded from backup
  and device transfer (`allowBackup=false`).
- No logging interceptor; error messages are built from an allow-list of kinds and fixed
  copy, never from a raw response body that could echo a key or host.
- A key is only ever sent to the provider it belongs to, over HTTPS.
- Workspace files stay on the device unless you attach them: attached files are read once
  per request and sent as plain text to the provider you picked. File writes happen only
  when you tap Apply on a diff, through the folder permission you granted in the system
  picker.

## Tests

```bash
./scripts/build.sh test
```

164 JVM unit tests cover SSE framing and transport cancellation, structured provider errors
and retry-delay parsing, all five provider codecs (request bodies, delta extraction, token
usage, model-list filtering, errors), OpenAI/Gemini vision payloads, the fenced-code,
markdown and tool-call parsers (including multi-call replies), batch file tools and workspace
search, file-type MIME mapping, model-brand matching, the skill frontmatter parser, GitHub zip
installer and archive safety, `@` mention matching and GitHub URL parsing, OpenRouter tier
parsing and `:free` filtering, syntax highlighting, unified-diff safety, the agent loop (hidden tool JSON, result feedback,
delegation, image retention, subagent usage), workspace path rules, the chat view model, and
that every bundled font is real TrueType.

## Known limits in 0.3.2

- 0.3.1 was verified on a physical phone (RisingOS 9 / Android 17) with the `unslop` and
  `superpowers` skill packs installed and working; the 0.3.2 pass and a full TalkBack and
  keyboard check are still open.
- Update builds must be signed with the same maintainer-held release keystore; losing it
  means future releases cannot update an installed build.
- Skills are instruction packs only: scripts bundled in a skill are stored but never run.
- No git integration and no on-device build runner: Embersmith can read/write files through its
  tools and approved diffs, then you copy the build command and run it in your own terminal.
- Tools use a JSON fence protocol rather than provider-native function calling, so a model
  that ignores the `ember_tool` format will simply chat. Delegation is one level deep; tool
  steps are uncapped but identical repeated calls stop the loop.
- Unified diffs are intentionally strict: hunks are matched against the current file text,
  and a stale hunk fails with a clear message instead of fuzzy patching.
- Undo history is in memory for the current session; restarting the app forgets it.
- Token counts appear only when the provider reports usage.
- Refreshing Workers AI models uses the provider's search endpoint with a conservative chat
  filter, so it stays a union with the curated list.

## Launcher artwork

The launcher icon (introduced in 0.3.1) is the "First Cut" mark: a solid isometric ingot in three warm-graphite
planes, one ember caret slot chiselled through its top face and a single graphite chip
lifting off the cut, on a flat `#161511` background. It replaces the 0.3 anvil, which was
dropped after the rename because its silhouette was too close to the old icon at 48 dp.

Source art, prompt, negative prompt and alternatives are in `artwork/embersmith-logo.md`.
`artwork/make-icons.py` keys the ground out and rebuilds the five
`drawable-*/ic_launcher_foreground.png` layers (emblem at 64 dp inside the 66 dp safe
circle) and the store previews `artwork/embersmith-icon-512.png` / `-1024.png`.

## License

Licensed under the [Apache License, Version 2.0](LICENSE).
