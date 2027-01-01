# ULTRON Free Brain — what changed and how it works

**ULTRON is now free and keyless.** No paywall, no unlock code, no API key needed for chat,
research, deep analysis or agentic work. Every key field in Connect is an *optional upgrade*;
nothing requires one.

## 1. Paywall removed

- `License.kt` and `PaywallScreen.kt` (the ₹149 UPI unlock system) are deleted.
- `MainActivity` opens straight into `UltronApp` — no unlock gate, no test unlock code.
- The keystore stays only for APK signing.

## 2. The built-in keyless brain — `data/ai/KeylessAi.kt`

ULTRON now ships a brain that works with **zero API keys**. It calls public OpenAI-compatible
lanes that serve an anonymous (keyless) tier — today that is the legacy `text.pollinations.ai`
lane:

- Model list is read live from the lane's own `/models` (only anonymous-tier models are used),
  cached 30 minutes, with a safe fallback list.
- Calls try every candidate model for the task kind (reasoning / coding / chat), POST first,
  a plain-GET path of the same lane as a backup.
- A model that answers `402/429` (anonymous quota ≈ 1 reply / 45 s per IP) is put on cooldown
  and the next model/lane is tried; failures never crash the app — callers fall through.
- The brain that answered is shown honestly in the UI label, e.g.
  `Free AI (openai-fast)` — never rebranded as a model it is not.

The fallback order everywhere in ULTRON is now:
**your pasted keys (Gemini / Claude / DeepSeek / ModelHub providers) → keyless free lane →
on-device LiteRT-LM model (`LocalAi`) → honest failure message.**

## 3. "Claude" — what was added (the truth)

Anthropic does not publish Claude's model code or weights, so no app can literally embed
Claude. What ULTRON now has is the honest equivalent, in two parts:

- **Optional real Claude**: the Anthropic API path was re-enabled (`ApiKeys.claude`).
  If the Boss pastes a Claude key in Connect, the heavy jobs go to Claude's **top tier**:
  `AiProviders.CLAUDE_TOP = claude-fable-5-2` (Claude Fable 5.2 — the strongest generally
  available Claude, built for demanding reasoning and long-horizon agentic work). It walks a
  fallback chain (`claude-fable-5-2` → `claude-opus-5-6` → `claude-opus-5-5` →
  `claude-sonnet-5-5`) on 404, so a tier an account cannot use never breaks the call.
  `ask_expert` (coding / writing / reasoning / math / analysis) and ClaudeCore use the top
  tier; the always-on orchestrator tool loop stays on the fast Sonnet/Haiku tiers.
  (Note: there is no "Fable 5.5 Ultra" — the real top-tier API id is `claude-fable-5-2`.)
- **`agent/ClaudeCore.kt`** — a built-in **Claude-Code-style agent harness**: plan → act →
  observe → check → finish, with a strict JSON protocol that any decent model can drive.
  It gets a safe tool set (`research`, `weather`, `news`, `notes`, `grammar`, `papers`,
  `code_agent`, `run_code`, EV math, vault search — nothing that messages or calls anyone),
  capped at 8 tool steps, works keyless on the free brain, and is exposed to the
  orchestrator as the `deep_agent` tool. UI label says which brain actually ran.

## 4. "DeepSeek" — what was added (the truth)

Same situation: DeepSeek's model code is not public. What ULTRON now does:

- **Optional real DeepSeek**: pasting a DeepSeek key keeps using the official API exactly as
  before, unchanged.
- **Free deep analysis without a key**: when the router classifies a request as
  `DEEPSEEK_RESEARCH` and no key exists, `KeylessAi.deepResearch` runs the same rigorous
  recipe — verified live web sources first, strict "cite only these sources, never fabricate"
  instructions, structured cross-checked output, Hinglish/Hindi/English matching. It rides on
  ULTRON's real research pipeline (DuckDuckGo HTML, Wikipedia, Google News, full-page reads)
  via `GroundedResearch`, so citations stay real.
- The route planner (`GeminiBrainClient.planRoute`) needs a key, so `UltronAiRouter` now has a
  **rule-based planner** (`ruleBasedPlan`) in code: research/news/memory routing keeps working
  with zero keys.

## 5. Main chat with zero keys — `UltronAgent.keylessBrain`

The old no-key path dead-ended with "AI brain connected nahi hai". Now it runs a complete
tool loop on the keyless lane: same system prompt, same conversation memory, same ULTRON
tools (`freeToolNames`), same task journal. If the free lane is down, it drops to the
on-device model, then the Boss's ModelHub keys, then says exactly what failed.

## 6. Limits, stated honestly

- The keyless anonymous lane is rate-limited (about one reply per 45 s per IP). ULTRON
  back-offs, cools down and retries across models/lanes; heavy bursts may still say
  "free lane quota". A free Pollinations key, or any provider key in Connect, removes that.
- Free lanes change their model lists; the engine re-reads them and degrades gracefully.
- Free models are weaker than flagship paid models — ClaudeCore and the deep-research
  pipeline are built to get the most out of them, but big coding jobs are still better with
  a real Claude/DeepSeek key.
- Answers that need verified facts still go through `GroundedResearch` (real sources only)
  — the free brain is not allowed to invent citations.
