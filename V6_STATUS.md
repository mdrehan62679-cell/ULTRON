# ULTRON V6.2 – status, setup and test report

## Install
1. Open the release link on the phone and tap `ULTRON.apk`.
2. Allow "Install unknown apps" if asked. It installs over the old ULTRON (same package and signing key), so data stays.

## Continuous conversation (ChatGPT style)
Tap the core on the home screen (conversation toggle on), the "Voice mode" chip, or say "voice mode".
ULTRON listens, detects the end of your sentence, answers aloud and listens again. Talk over it or tap the core to interrupt.
It pauses after silence (15 s – 3 min, setting) or when you leave the screen. Say "bas" / "stop" to end.
Speech recognition is turn based (Android recognizer), not a live speech-to-speech model like ChatGPT Voice, so there is a short gap between turns.

## Setup
- AI: Gemini key in Connect (free tier). Optional extra providers: V6 Hub > Models, save a key, confirm it is a free plan, press Refresh lists.
- Laptop: on the laptop run `python laptop-agent/ultron_agent.py`, then enter address and token in V6 Hub > Laptop. Same Wi-Fi. Say "approve laptop" to run a command.
- Ollama: V6 Hub > Models, enter `http://<laptop-ip>:11434` (start Ollama with `OLLAMA_HOST=0.0.0.0` on a trusted network only; Ollama itself has no password).
- Battery: V6 Hub > Voice > Battery profile (Auto, Ultra Eco, Balanced, Performance).

## Done in code
Battery profiles and event-driven battery engine; offline wake word with Ultra Eco pause; continuous voice mode with interruption,
speed, volume, sensitivity, silence timeout, pause/resume; Assalamualaikum greetings; receptionist priority rules and callback reminders;
model registry from live provider lists with failover, circuit breaker, usage count and speed test; background browser with blocked risky actions;
laptop agent with signed requests and approval; context capsules, private mode, memory export; routines and reminders;
notification summary with code masking; answer styles; diagnostics; app lock; Keystore storage for new keys and laptop token;
new logo, holographic core and dashboard strip.

## Added in 6.2
- Backup free models can run phone actions (a core set of tools).
- Model list with search, capability tags, last real test result, and provider priority.
- Knowledge vault and bookmarks with meaning search (Gemini embeddings) or word matching offline; chat history by day.
- Interrupted tasks can be continued without repeating finished actions.
- Visible browser for sign-in, CAPTCHA and file upload.
- Optional offline AI from a .litertlm file, on-device OCR of attached pictures, offline JavaScript sandbox, Crossref paper search.
- Reminder edit and pause, daily briefing, per-app notification mute, battery test, offline speech option.
- API keys from older versions are now encrypted with Android Keystore.

## Added in 6.3
- Smart prompt: a short Hindi or Hinglish request is first turned into a detailed task (shown as "Samjha: ..."), with the Boss's own
  words taking precedence. Instant phone commands skip it. Switch in V6 Hub > Voice. Not yet tested with a real key.

## Added in 6.4
- Honest limits: a request may use up to 12 tool rounds (was 7). If it still is not finished, ULTRON says so, lists the last steps and keeps the task in the journal ("resume task") instead of saying "Ho gaya".
- Failed steps are named in the reply, so "done" is never shown over an error.
- Work rules in the prompt: split a multi-part request into parts, do all of them, check each against tool results, change no names, numbers or recipients.
- No-key fallback: with no cloud key, or when every cloud brain fails, an installed offline model (.litertlm) answers. It still has no phone tools.
- Not tested: all of the above was written without a local build; CI must compile it. Offline model quality is far below ChatGPT Astra, and no on-phone model matches it.

## Not done or partial
- Offline AI needs a model file you download; not tested with any model.
- Capability tags come from provider flags and model names, not from testing each model.
- No cloud virtual computer; code and builds run on your laptop, small JavaScript on the phone.
- ULTRON has no speech-to-speech model; voice is turn based.
- Older screens have the new backdrop but the same layout.
- Dedicated app-specific summaries and translation engines are not included (the chat models translate).

## Limited by Android or providers
- No guaranteed 24/7 background run; force-stop ends everything, and after reboot one tap is needed for the microphone.
- A normal app cannot speak into a cellular call; the receptionist is screening plus on-speaker assistance.
- Interrupt-by-talking needs the phone's echo canceller and may not work on every phone; tapping always works.
- Reminders can be a few minutes late in battery saving.
- Free tiers have limits and can change. A key you mark as free is trusted; ULTRON cannot read your billing.
- Laptop and Ollama traffic is plain HTTP on the home network. Laptop requests are signed, not encrypted.

## Alternatives per service (availability depends on your keys)
| Need | Options |
|---|---|
| Chat / reasoning | Gemini, Groq, OpenRouter free models, Mistral, Cerebras, SambaNova, NVIDIA, Cohere, Z.AI, Cloudflare, Ollama |
| Coding | Claude (paid key), DeepSeek, OpenRouter coder models, Groq, Ollama |
| Speech to text | Android recognizer (online), Android offline pack, Vosk (wake word) |
| Voice output | Android TTS, Voxa, FreeVoice AI, Gemini voice, ElevenLabs |
| Search | Gemini grounding, background browser (DuckDuckGo), research tool |
| Browser automation | Built-in background browser, Claude/ChatGPT agents outside ULTRON, Playwright on the laptop |
| Local inference | On-phone LiteRT-LM, Ollama, LM Studio or llama.cpp server (enter their address in the Ollama field) |

The model list is read from providers at run time. It is not a claim that 100 models were tested.

## Test report
- Unit tests in CI: battery profile decisions, greetings and end phrases, ten voice turns of the state machine, interrupt detector,
  secret filter, call priority, code masking, answer styles, approval words, home-network check, circuit breaker, model ranking, request signature.
- Laptop agent run locally: signed command ran and reply verified; wrong token, replayed request and old timestamp were refused.
- Emulator in CI: install, launch, screenshots of home, hub tabs and voice mode.
- Not tested: offline model, OCR, vault embeddings, task resume on a killed app, browser upload, key migration from 6.0, real microphone conversation, echo and interruption, wake word, screen-off behaviour, battery and heat,
  reboot, real provider keys, laptop from a phone, real calls.
