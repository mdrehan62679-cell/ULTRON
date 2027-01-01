# ULTRON Free Brain — no keys, no subscriptions, no key entry

**ULTRON is 100% free and 100% keyless.** There are no API keys anywhere in the app — not
required, not optional, not even an input field. There is no subscription and no paywall.

## 1. Paywall and key system — deleted

- `License.kt` / `PaywallScreen.kt` (the ₹149 UPI unlock) — deleted.
- `ApiKeys.kt` (the whole key store), `DeepSeekClient.kt` (the keyed DeepSeek client) — deleted.
- The Connect screen is now **"AI Brains"**: a status page. There is no field to paste any key.
- DataStore erases any keys saved by older versions on startup (`eraseLegacyKeys`).
- `.env` / build-time `DEEPSEEK_API_KEY` — removed from the app and from CI.
- The only mode switch left is **Offline mode** (phone-only commands, no internet calls).

## 2. The built-in keyless brain — `data/ai/KeylessAi.kt`

Every brain call rides public OpenAI-compatible lanes that serve an anonymous (keyless) tier —
today that is the legacy `text.pollinations.ai` lane:

- Model list is read live from the lane's own `/models` (only anonymous-tier models are used),
  cached 30 minutes, with a safe fallback list.
- Calls try every candidate model for the task kind (reasoning / coding / chat), POST first,
  a plain-GET path of the same lane as a backup.
- A model that answers `402/429` (anonymous quota ≈ 1 reply / 45 s per IP) is put on cooldown
  and the next model/lane is tried; failures never crash the app.
- Image generation is keyless too: `image.pollinations.ai` (flux, anonymous).
- The UI label always says which brain answered, e.g. `Free AI (openai-fast)`.

Fallback order everywhere: **keyless free lane → the optional model hub (V6 Hub > Models,
where the Boss *may* add their own local Ollama or free-plan providers) → on-device
LiteRT-LM model (`LocalAi`) → honest failure message.**

## 3. "Claude" — what exists (the truth)

Anthropic does not publish Claude's model code or weights, so no app can literally contain
Claude — and the same is true for me, the agent that built this: I do not "have" any model's
weights inside me either. What ULTRON ships instead is the honest equivalent:

- **`agent/ClaudeCore.kt`** — a Claude-Code-style agent harness: plan → act → observe →
  check → finish, a strict JSON protocol any decent model can drive, a safe tool set
  (`research`, `weather`, `news`, `notes`, `grammar`, `papers`, `code_agent`, `run_code`,
  EV math, vault search — nothing that messages or calls anyone), capped at 8 tool steps,
  running keyless. Exposed to the orchestrator as the `deep_agent` tool.
- The keyed Claude API path was removed together with the rest of the key system.

## 4. "DeepSeek" — what exists (the truth)

DeepSeek's model code is likewise not public. ULTRON's free deep-analysis module
(`KeylessAi.deepResearch`) does the same *job* keylessly:

- Verified live web sources first (DuckDuckGo HTML, Wikipedia, Google News, full-page reads
  via `GroundedResearch`), then rigorous structured reasoning over exactly those sources.
- Strict "cite only these sources, never fabricate" rules; `ResearchGuard` drops sentences
  whose numbers appear in no source.
- The route planner runs keyless (`FreeBrainClient.planRoute`), with a code-only
  `ruleBasedPlan` as backup — so routing works with zero keys and zero accounts.

## 5. Everything else keeps working keyless

- Main chat: `UltronAgent.keylessBrain` runs the full tool loop on the free lane with the
  same system prompt, memory and tools.
- Call receptionist: `FreeBrainClient.evaluateCallReceptionTurn` rides the free lane.
- Smart prompt expansion (`PromptBuilder`), `ask_expert`, presentations, documents, app
  building — all re-pointed to the keyless brains.
- Vault search is now pure on-phone word matching (the keyed embeddings path is gone).

## 5.5. Creative stack — video, Prezi-style decks, connectors, sim screenshots (all keyless)

- **Dual keyless lanes**: KeylessAi now fails over between two anonymous OpenAI-compatible
  lanes — text.pollinations.ai (GPT-OSS-20B / GPT-6-Luna class open models) and api.llm7.io
  (gpt-oss:20b, Codestral, Mistral-Nemo, ≈1M tokens/day). Per-model cooldowns, live model
  discovery on both lanes, and the plain-GET Pollinations path as last resort. Free capacity
  roughly doubles; the label always shows which lane/model answered.
- **create_video** — real MP4 generation with zero keys: the keyless brain writes the
  storyboard, the keyless image lane (image.pollinations.ai, flux) generates each scene,
  and the phone's own hardware MediaCodec H.264 encoder renders the final video (title card,
  captions, crossfades) — no cloud video service involved.
- **video_from_photos** — keyless on-device editing: attached photos → ordered slideshow
  video with chosen per-photo duration.
- **create_zoom_presentation** — a Prezi-style zooming deck: the keyless brain designs the
  outline and ULTRON renders a self-contained HTML deck that flies and zooms between topics
  (opens inside ULTRON). Prezi AI itself is a proprietary web service with no public free
  API; this is the honest native equivalent.
- **connect_app** — connectors for ~24 real apps (WhatsApp, Instagram, Telegram, YouTube,
  Gmail, Maps, Spotify, Paytm, PhonePe, Zomato, LinkedIn, …): open via package/deep link
  with web fallback, and share text straight into their composers. Nothing outward-reaching
  runs without the Boss asking for it (the untrusted-content guard applies).
- **Virtual simulation screenshots** — the Simulation Lab (physics/EV sims) now has a
  📷 button: all canvases composite into one PNG saved to Pictures/ULTRON, and ULTRON can
  reopen the latest one (`simulation_screenshots`). Offline, keyless.
- **Laptop tools ship in the release**: ULTRON-Laptop-Tools.zip (attached to every GitHub
  release) contains install-windows.bat (one-click agent install + desktop shortcut),
  build-exe.bat (builds a standalone ULTRON-Laptop.exe with PyInstaller), and Ollama +
  DeepSeek-R1 (open weights) setup instructions for free real DeepSeek reasoning on the
  laptop.

## 6. Limits, stated honestly

- The keyless anonymous lane is rate-limited (about one reply per 45 s per IP). ULTRON backs
  off, cools down and retries across models/lanes; heavy bursts may still say "free lane
  quota". Waiting a minute clears it; a local Ollama or an on-device model removes it.
- Free lanes change their model lists; the engine re-reads them and degrades gracefully.
- Free models are weaker than flagship paid models. ClaudeCore and the deep-research
  pipeline are built to get the most out of them.
- Answers that need verified facts still go through `GroundedResearch` (real sources only) —
  the free brain is never allowed to invent citations.
