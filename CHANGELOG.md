# Changelog

## 0.3.2 — unreleased

No action limits, any file type, a richer tool protocol, and a smarter model picker.

### Added

- **Any file type**: the workspace has a New file action with a type picker for 28 common
  types (Kotlin, Python, HTML, JS/TS, JSON, Markdown, CSS, Java, XML, YAML, SQL, shell, Go,
  Rust, C/C++, Ruby, PHP, Swift, Dart, Lua, TOML, INI, CSV, proto, GraphQL, text) plus a
  custom extension, and the model can write any text extension. `create_file` and
  `append_file` tools were added.
- **Tool protocol 2**: one reply may carry several tool calls (all execute in order and feed
  back together), the fence may be `ember_tool` or `tool`, a block may be a single object or
  an array, and `args` may be an object or a JSON string. `search_files` gained `regex` and
  `case_sensitive`.
- **No step cap**: the agent loop runs until the model stops. A repeat guard stops a model
  that issues the identical call three times and explains why.
- **Model search and "Show Every Model"** in the model switcher, with per-provider
  "Show all N models" and brand icons (OpenAI, Gemini, Kimi, Qwen, Llama, Mistral, DeepSeek,
  GLM, NVIDIA, Cloudflare, Groq, OpenRouter, Claude).
- **OpenRouter free tier**: the key's `/key` response sets `is_free_tier`; free keys list only
  `:free` models and Settings labels the provider "· free". Paid and unknown keys are never
  labelled and see the full catalog.
- **Kimi K3.1 Pro on NVIDIA NIM**: curated `moonshotai/kimi-k3.1-pro` (vision), Kimi-specific
  sampling (temperature 0.6, top_p 0.95, 16k output), and `reasoning_content` streaming.
- **Motion**: animated copy confirmation with haptics, send/stop morph, mention and
  attachment panels, tool-card state, pulsing status dots, and list item placement.

### Fixed

- Crash when searching models: provider groups in the model switcher were
  conditionally removed from a loop without stable identity, which could desync
  Compose's applier (ArrayIndexOutOfBoundsException in LayoutNode.removeAt).
  Every provider group is now wrapped in `key(provider)`, and a Robolectric
  Compose test drives the search field and the "Show Every Model" toggle as a
  regression guard.

### Changed

- Raised tool caps: `read_file` 60k chars, `read_files` 32 files / 120k batch, search 100
  files / 512 KB / 200 matches, `write_file` 1M chars, workspace index 10,000 files.
- Refreshed OpenRouter curated ids against the live catalog; added free variants.
- NIM model labels drop the vendor prefix (`moonshotai/kimi-k3.1-pro` → `kimi-k3.1-pro`).

### Known limits

- The exact Kimi context window (1M) is reported by NIM but the app does not trim requests
  to it; very long sessions still rely on the provider's own limit error.
- Brand icons are vendor favicons used only to identify models; they remain trademarks of
  their owners.
- The 0.3.2 physical-device pass is pending.

## 0.3.1 — released

Renamed the app from **Anvil** to **Embersmith** after the old name proved too common, and
added the agent-workspace features below.

### Added

- **Multi-file tools**: `read_files(paths)` reads up to 8 files in one tool step (40k-char
  batch budget, 12k per file, per-file errors and truncation markers); `search_files(query,
  path, include)` finds text across the working directory with path/extension filters;
  `list_files` accepts `recursive=true`. Tool budget is now 10 steps and the tools prompt
  points models at `list_files → read_files / search_files` for project scans.
- **Skills (SKILL.md)**: Settings → Skills → **Add skills** accepts a public GitHub
  repository link (`owner/repo`, `https://github.com/...`, `/tree/...`, `/blob/...SKILL.md`),
  downloads the repository zip, finds every `SKILL.md` and installs each skill folder into
  app storage with its frontmatter name/description and supporting files. Skills are
  instructions only: scripts are stored and listed, never executed. Bundles
  `anthropics/skills`-style repos and single-skill repos.
- **`@` mentions**: typing `@` in the chat composer opens a picker of installed skills and
  EmberAgents; selecting one inserts `@name`. Skill descriptions stay metadata-only in the
  prompt until mentioned; a mentioned skill's body and an addressed EmberAgent's delegation
  instruction are added for that turn.
- **Workers AI**: model discovery follows pagination, the probe tries each curated model so
  one retired model cannot reject a valid token, pasted dashboard URLs are accepted for the
  account ID, and requests carry explicit sampling parameters.

### Changed

- App label, package/namespace and applicationId (`dev.anvil.app` → `dev.embersmith.app`),
  theme (`Theme.Embersmith`), classes (`EmbersmithApp`, `EmbersmithTheme`,
  `EmbersmithPrompts`, `EmberAgent`), export copy and `User-Agent` now use the new name.
- Tool protocol renamed: `anvil_tool` → `ember_tool`, `anvil_agent` → `ember_agent`.
- AnvilAgents are now **EmberAgents**; the store file is `filesDir/emberagents.json` and the
  tool title/error copy follows.
- Keystore defaults and environment variables use `embersmith-release.jks` and
  `EMBERSMITH_*`; app-private settings and workspace preferences use `embersmith_*`.
- Version 0.3.1 (versionCode 4); README, PLAN, DESIGN and artwork notes updated.
- New "First Cut" launcher mark: an isometric graphite ingot with an ember caret slot and
  one chip lifting off the cut, replacing the 0.3 anvil placeholder. Source art, prompt and
  rebuild script are recorded in `artwork/embersmith-logo.md` and `artwork/make-icons.py`.
- Working-directory sheet: breadcrumb trail (tap any segment to jump), a "Change folder"
  action that reopens the picker without closing the workspace, chevrons and
  "Open as working directory" labels on folder rows, and the X now only dismisses the sheet
  with a separate "Stop using this folder" action.

### Known limits

- Existing Anvil app data is not migrated: the renamed package installs alongside the old
  app, with its own keys, sessions and workspace permission.
- The 0.3.1 physical-device pass is still pending.
- Model-refresh support varies by provider: Workers AI's search endpoint is conservative
  and stays merged with the curated catalog; Gemini, Nvidia and Groq rely on their `/models`
  listings.
- Skills are not migrated from other agents; only SKILL.md repositories install into
  Embersmith.

## 0.3.0 — released

The agent milestone: a real in-app file manager, model file and image tools, two more
providers, configurable AnvilAgents, and a newly generated launcher.

### Added

- **Working-directory file manager**: choose a device folder via `OpenDocumentTree` or use
  private Anvil storage. Browse into subfolders to set the working directory, jump to the
  parent or root, search recursively, and create folders. The tree URI and current directory
  persist and restore on launch; file reads are size-bounded and path checks keep writes
  inside the working directory.
- **Model tools**: a provider-neutral `anvil_tool` JSON fence parsed out of replies and run
  against the workspace — `list_files`, `read_file`, `write_file`, `create_folder`,
  `read_image` — capped at 8 steps, with results fed back as a hidden user turn. Tool JSON is
  stripped from the visible reply; each run shows as a status card with running/done/failed
  state.
- **Vision input**: `ModelRef.vision` and a curated vision flag per model. PNG/JPEG/WebP can
  be attached from the file manager or read by `read_image`; non-vision models reject images
  with a clear line. Limited to 4 images and 12 MB per ask; OpenAI-compatible providers get
  base64 `image_url` data URLs, Gemini gets `inline_data`; image bytes are encoded off the UI
  thread and never stored in session JSON.
- **OpenRouter and Groq**: clients, codecs, curated catalogs, key hints and console links.
  OpenRouter validation spends a 1-token probe (its model list is public); Groq validates via
  `/models`.
- **AnvilAgents**: Settings → AnvilAgents creates named specialists (e.g. coder, debugger,
  designer), each with its own model and mission. Stored in `filesDir/anvilagents.json`.
  The chat model delegates with `anvil_agent(name, mission)`; the specialist can use file
  tools but cannot delegate again. Its findings, failure state and token usage return to the
  parent run once.
- **Launcher artwork**: newly generated flat anvil with the ember caret, extracted into a
  transparent adaptive-icon foreground (68 dp, centered), a `#161511` background layer, and
  512/1024 store previews under `artwork/`.

### Changed

- `ChatEngine` is wrapped by `AgentChatEngine`, and `ChatViewModel` uses it when a workspace
  is open; `ChatRequest` gained optional images and `ChatEvent` a tool event.
- The workspace sheet became a file manager with folder navigation and folder creation.
- The composer and model switcher distinguish vision-capable models and image attachments.
- Version 0.3.0 (versionCode 3); `User-Agent` and README/PLAN/DESIGN updated for five
  providers.
- Sessions clean up interrupted state on save: streaming turns complete and running tool
  cards fail rather than staying live after a restart.

### Fixed

- A "new file" diff can no longer overwrite an existing file; it asks for a modification diff.
- Deleting the active session cancels its in-flight stream and tool loop.
- Tool-call parsing tolerates markdown fences inside `write_file` content.
- File reads and image reads are bounded even when a document provider reports no length;
  unknown `file://` trees are rejected outside Anvil storage.
- Workspace mutations are serialized with a mutex, failed opens clear stale state, and the
  saved directory is restored after the tree is reopened.
- Images survive tool steps, subagent failures surface as failed tool runs, and subagent
  token usage is counted once.

### Known limits

- 0.3.0 physical-device visual/TalkBack/keyboard pass is still pending.
- Release keystore not yet provided; `assembleRelease` builds and minifies unsigned until
  signing inputs are set.
- Tools use a JSON fence protocol rather than provider-native function calling, so a model
  that ignores the `anvil_tool` format will simply chat; delegation is one level deep.

## 0.2.0

Combined milestone: provider depth and release hygiene, workspace and diffs, and chat
polish with actionable errors.

### Added

- **Sessions drawer**: every conversation saved as its own JSON file under
  `filesDir/sessions`; v0.1 `session.json` migrates once. Search, previews, rename, delete
  with confirmation, and export to Markdown via the system share sheet.
- **Markdown rendering** for prose (headings, paragraphs, bullet/numbered lists, quotes,
  rules, bold, italic, inline code, http(s) links) plus syntax highlighting for fenced code
  in Kotlin/Java, Python, JS/TS, JSON, shell and SQL, with new palette tokens in both themes.
- **Message actions**: copy reply, regenerate last reply, edit last ask back into the
  composer, token usage (`in→out tok`) when the provider reports it.
- **Structured provider errors**: `ProviderErrorParser` classifies auth, retired model,
  rate limit, quota/credits, too long, server, network and bad response; parses Gemini
  `retryDelay` and `Retry-After` for a Retry countdown; shows a specific action hint,
  Switch model, and one-tap fallback for retired models. Raw provider prose is never shown.
- **Model switcher sheet** grouped by provider with quota notes, active marker, Refresh
  all and per-provider refresh from the saved key. Refreshed lists cache to
  `filesDir/models.json`; Gemini/NIM prefer the remote list, Workers AI keeps a curated
  union. Settings reuses the same sheet.
- **Token usage plumbing**: `LlmChunk.Usage` from all three clients (NIM requests
  `stream_options.include_usage`), `ChatEvent.Usage`, `ChatMessage.tokensIn/tokensOut`.
- **SAF workspace**: `OpenDocumentTree` folder with persisted permission and bounded
  recursive listing (skips build/binary dirs and files). Searchable file tree sheet, up to
  12 attached files as prompt context (20k chars/file, 60k total), attachment chips in the
  composer, and one-tap copy of `./gradlew assembleDebug`.
- **Unified diff review**: `UnifiedDiff` parses `diff` fenced blocks into per-file/hunk
  cards with Approve/Reject, Approve all, Apply and Undo per hunk; writes through SAF,
  rejects stale hunks, supports new and deleted files, and shows inline errors.
- **Release hygiene**: version 0.2.0 (versionCode 2), R8 minification and resource shrinking
  with serialization/OkHttp keep rules, optional release signing from `keystore.properties`
  or environment variables, `scripts/keystore.sh`, and a GitHub Actions CI workflow running
  tests, lint and debug build.
- **Tests**: 80 JVM unit tests (up from 39), adding error parser, unified diff, markdown,
  syntax, usage/model-list codec cases, and view-model coverage for regenerate, model
  refresh, sessions, attachments and diff apply/undo.

### Changed

- Chat view model now owns multi-session state, model fallback, usage and diff decisions.
- Top bar has a sessions menu button; the model rail is tappable and opens the switcher.
- Error mapping lives in `ProviderErrorParser`; provider codecs share safer error text.
- Settings model picker uses the grouped switcher with refresh and model errors.

### Known limits

- 0.2.0 physical-device visual/TalkBack/keyboard pass is still pending.
- Release keystore not yet provided; `assembleRelease` builds and minifies unsigned until
  signing inputs are set.
- No git integration or on-device build runner; diffs must arrive as `diff` fenced blocks.

## 0.1.0 — initial build

First build of Anvil: chat with a coding model from the phone, using your own keys.

### Added

- Chat screen with streaming replies, Stop, Retry, copy code, fenced code blocks, timestamps
  and a session that survives restarts; "New session" clears it. Stop cancels the HTTP call
  immediately even if the provider has gone silent, and a send that races the restore keeps
  the older turns.
- Settings screen with the three providers, default model picker and version line.
- Add API key sheet: provider choice, masked key field with Show/Hide, Cloudflare account ID,
  link to the provider console, inline error line, saving state.
- Google AI Studio (Gemini) client: SSE at `:streamGenerateContent?alt=sse`, `x-goog-api-key`.
- Cloudflare Workers AI client: SSE at `/accounts/{id}/ai/run/{model}?stream=true`, Bearer.
- NVIDIA NIM client: OpenAI-compatible SSE at `/v1/chat/completions`, Bearer.
- Key validation before saving (Gemini model list, Cloudflare 1-token run probe, NIM 1-token
  completion — its `/v1/models` answers 200 even without a key).
- Model lists pinned to the December 2026 catalogs: Gemini 4, Qwen2.5-Coder on Workers AI,
  Nemotron 3.5 on NIM.
- AES-256-GCM vault backed by the Android Keystore; keys excluded from backup and transfer.
- Design system: warm graphite ramp (dark + light), ember accent, Inter + JetBrains Mono,
  ember caret signature, flat caret launcher icon.
- 39 JVM unit tests: SSE framing, transport cancellation and error mapping, three provider
  codecs, fenced-code parser, chat view-model, bundled font files.

### Fixed

- Crash on first draw (`Resources$NotFoundException: Font resource ID ... could not be
  retrieved`): the bundled Inter and JetBrains Mono files were EOT, not TrueType. They are now
  real static TTFs, and a unit test checks the sfnt magic of every font in `res/font`.

### Known limits

- Verified on a physical phone (Redmi Note 9 Pro, RisingOS 9 / Android 15) for chat and key validation.
- No agent loop: Anvil cannot read project files or run builds yet.
- Model catalog is curated; refresh-from-key is planned.
