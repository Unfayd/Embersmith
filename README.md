<p align="center">
  <img src="artwork/embersmith-icon-512.png" width="128" alt="Embersmith launcher icon">
</p>

<h1 align="center">Embersmith</h1>

<p align="center">
  A coding agent for Android, using your own model keys.
</p>

<p align="center">
  <a href="https://github.com/Unfayd/Embersmith/releases/latest">
    <img src="https://img.shields.io/github/v/release/Unfayd/Embersmith?color=e06c2f&label=latest" alt="Latest release">
  </a>
  <img src="https://img.shields.io/badge/platform-Android%208.0%2B-3ddc84?logo=android&logoColor=white" alt="Android 8.0+">
  <img src="https://img.shields.io/badge/Kotlin-2.0.21-7f52ff?logo=kotlin&logoColor=white" alt="Kotlin 2.0.21">
  <img src="https://img.shields.io/badge/Jetpack%20Compose-UI-4285f4?logo=jetpackcompose&logoColor=white" alt="Jetpack Compose">
  <a href="LICENSE">
    <img src="https://img.shields.io/badge/license-Apache--2.0-blue" alt="Apache 2.0">
  </a>
</p>

---

## What is Embersmith?

Embersmith is an Android app where you talk to a coding agent from your phone. You bring the
model key you already have, open a folder on your device, and the agent can read, search and
edit the files in it while you review what it changes.

There is no account, no subscription and no server of ours in the middle. Requests go
straight from your phone to the provider you picked, and your keys never leave the device
except as the `Authorization` header of those requests.

It runs on Android 8.0 (API 26) and newer.

## Screenshots

| Start a session | Model picker | Settings and skills |
| --- | --- | --- |
| <img src="docs/screenshots/01-session.png" width="220" alt="New session screen with a Kimi model selected"> | <img src="docs/screenshots/02-models.png" width="220" alt="Model picker with searchable provider groups, brand icons and OpenRouter free tier"> | <img src="docs/screenshots/03-settings.png" width="220" alt="Settings with providers, EmberAgents, skills and the Kimi default model"> |

## What you can do

### Chat with a coding agent

- Streaming replies with Markdown prose, syntax-highlighted code blocks, copy buttons and token
  usage when the provider reports it.
- Stop, retry, regenerate, edit your last ask, and export a session to Markdown.
- Sessions are saved automatically: a drawer lists them newest first with search, rename and
  delete.
- Clear, actionable errors for a bad key, a retired model, rate limits, no credits, or a
  request that is too long, with a retry countdown and a "Switch model" shortcut.

### Let the model work in your files

Open any folder through Android's picker, or use private Embersmith storage with no storage
permission. You can browse into a subfolder to make it the working directory, and the choice
survives restarts.

With a folder open, the model can:

| Tool | What it does |
| --- | --- |
| `list_files` | List a directory, optionally recursively |
| `read_file` / `read_files` | Read one file, or up to 32 in one step |
| `search_files` | Find text across the folder (plain or regex, optional path/extension filter) |
| `write_file` | Write a complete file of any text type |
| `create_file` / `append_file` | Create an empty file, or add to an existing one |
| `create_folder` | Create a directory |
| `read_image` | Attach a PNG, JPEG or WebP for vision models |
| `ember_agent` | Delegate a bounded mission to one of your EmberAgents |

There is **no tool step cap**: the agent keeps working until it stops. A repeat guard stops it
if it issues the identical call three times in a row. Paths are always relative to the working
directory and cannot contain `..`, reads are size-bounded, and writes only happen in the folder
you granted.

When the model answers with a unified diff, Embersmith shows per-file cards. Approve or reject
each hunk, apply the accepted ones, and undo an applied diff for the rest of the session. Stale
hunks are refused instead of guessed.

### Use your own models

Five providers are supported directly:

| Provider | What you need | Good to know |
| --- | --- | --- |
| [Google AI Studio](https://aistudio.google.com/apikey) | Gemini API key | Free tier with per-minute limits |
| [Cloudflare Workers AI](https://dash.cloudflare.com/profile/api-tokens) | API token + account ID | Free daily allocation |
| [NVIDIA NIM](https://build.nvidia.com) | `nvapi-` key | Free credits on build.nvidia.com |
| [OpenRouter](https://openrouter.ai/keys) | `sk-or-` key | Free tier is detected: only `:free` models are listed |
| [Groq](https://console.groq.com/keys) | `gsk_` key | Free tier with rate limits |

The model picker is searchable and grouped per provider, with a **Show Every Model** toggle,
per-provider expansion and small brand marks for the model family. Lists can be refreshed
from your saved key, and refreshed catalogs are cached for offline starts.

### Install skills

Skills follow the `SKILL.md` convention used by Claude Code and other coding agents:

1. Settings → **Skills** → **Add skills**.
2. Paste a public GitHub repository link, such as `https://github.com/owner/repo`.
3. Embersmith downloads the repository, finds every `SKILL.md` and installs each skill folder
   with its supporting files.

Type `@` in the chat composer to see your installed skills and EmberAgents, then pick one to
mention it. Skill descriptions stay as a short index in the prompt until you mention a skill;
only then are its instructions loaded. Skills are instructions only: bundled scripts are
stored and listed, never executed.

### Set up EmberAgents

Settings → **EmberAgents** lets you create named specialists, each with its own model and
mission prompt (coder, debugger, designer, reviewer…). The chat model can hand one a bounded
mission with `ember_agent`; the specialist can use file tools but cannot delegate further. Its
findings, success/failure and token usage come back to the main reply.

## Install

1. Download the signed APK from [Releases](https://github.com/Unfayd/Embersmith/releases/latest).
2. Open it on your phone and allow installing from your browser or file manager when Android asks.
3. Open Embersmith, go to **Settings**, pick a provider and tap **Add key**.
4. Paste the key (and the Cloudflare account ID), save, and choose a model.
5. Open a folder from the composer's folder button and start asking.

Releases are signed with a maintainer-held key, so updates install over older versions. If you
switch to a build with a different signature, uninstall the old app first.

## Privacy and security

- **Keys stay on the device.** They are encrypted with AES-256-GCM under a non-exportable
  Android Keystore key, stored in app-private storage, and excluded from backup and transfer.
- **No backend, no telemetry.** Embersmith has no analytics, ads or accounts.
- **Direct requests.** A key is only sent to the provider it belongs to, over HTTPS.
- **Files stay local** unless you attach them or the model reads them through the tools, in
  which case their text goes to the provider you picked. Writes need your folder permission
  and, for diffs, your approval.
- The repository has no API keys, and `local.properties`, `keystore.properties` and the
  release keystore are git-ignored.

## Build from source

You need JDK 21 and an Android SDK with platform 35.

```bash
# Point Gradle at your SDK
export ANDROID_HOME=$HOME/Android/Sdk      # or write sdk.dir in local.properties

./gradlew :app:assembleDebug              # debug APK
./gradlew :app:testDebugUnitTest          # 164 JVM tests
./gradlew :app:lintDebug                 # Android lint
./gradlew :app:assembleRelease            # minified release (signed when keys are set)
```

`scripts/build.sh` wraps the same tasks (`./scripts/build.sh test`, `lint`, `assembleRelease`,
`install`).

Toolchain: Gradle 8.10.2, AGP 8.7.3, Kotlin 2.0.21, Compose BOM 2024.12.01, OkHttp 4.12.0,
kotlinx.serialization 1.7.3, DataStore 1.1.1, DocumentFile 1.0.1. minSdk 26, target/compile 35.

### Release signing

`assembleRelease` enables R8 minification and resource shrinking. It is signed when the four
signing values below are present, either in `keystore.properties` at the repo root or as
environment variables (in that order):

| `keystore.properties` | Environment variable |
| --- | --- |
| `storeFile` | `EMBERSMITH_KEYSTORE_FILE` |
| `storePassword` | `EMBERSMITH_KEYSTORE_PASSWORD` |
| `keyAlias` | `EMBERSMITH_KEY_ALIAS` |
| `keyPassword` | `EMBERSMITH_KEY_PASSWORD` |

`scripts/keystore.sh` creates a keystore and prints the export lines. Without signing inputs,
Gradle still builds an unsigned `app-release-unsigned.apk`.

## Project layout

```
app/src/main/java/dev/embersmith/app/
├── EmbersmithApp.kt              Application + AppContainer (manual service locator)
├── MainActivity.kt
├── data/
│   ├── agent/                   AgentChatEngine, AgentTools, EmberAgent, AgentStore
│   ├── skills/                  SKILL.md parser, GitHub zip installer, @mention matching
│   ├── chat/                    ChatEngine, RemoteChatEngine, sessions
│   ├── keys/                    KeyVault, KeystoreKeyVault
│   ├── model/                   ProviderId, ModelCatalog, ModelBrand, prompts
│   ├── net/                     ProviderHttp (OkHttp + SSE), error mapping
│   ├── provider/                Gemini, Workers AI, NIM, OpenRouter, Groq clients
│   ├── settings/                SettingsRepository, DataStore implementation, ModelCache
│   └── workspace/               SAF workspace, unified diff, file types
└── ui/
    ├── chat/                    ChatScreen, ChatViewModel, sheets, Markdown, blocks
    ├── settings/                SettingsScreen, SettingsViewModel, key/agent/skill sheets
    ├── nav/                     EmbersmithNav
    └── theme/                   Color, Type, Dimens, Motion, Theme
```

More documents: [DESIGN.md](DESIGN.md) for the visual system, [PLAN.md](PLAN.md) for the
roadmap and provider matrix, [CHANGELOG.md](CHANGELOG.md) for what changed.

## Tests

164 JVM unit tests cover SSE framing and transport cancellation, structured provider errors,
all five provider codecs, vision payloads, Markdown/fenced-code/tool-call parsing (including
multi-call replies), batch file tools and workspace search, file-type MIME mapping, model-brand
matching, the skill frontmatter parser and GitHub zip installer, `@` mention matching,
OpenRouter tier parsing and `:free` filtering, unified-diff safety, the agent loop, workspace
path rules, the chat view model, bundled fonts, and a Robolectric Compose UI test that drives
the model switcher's search field and expansion toggle.

## Known limits

- Built and unit-tested on Linux, and installed on a physical phone (RisingOS 9 / Android 17);
  a full TalkBack and keyboard pass on 0.3.2 is still open.
- Tools use a JSON fence protocol rather than provider-native function calling, so a model
  that ignores the `ember_tool` format will simply chat.
- No git integration and no on-device build runner: the agent reads and writes files, and you
  run the build yourself.
- Undo history for applied diffs is in memory for the current session.
- Token counts only appear when the provider reports usage.
- Brand marks are vendor favicons used to identify a model family; they remain trademarks of
  their owners.

## License

Licensed under the [Apache License, Version 2.0](LICENSE).

Embersmith was previously released as **Anvil**; the package, tool protocol and agent names
now use the Embersmith identity.
