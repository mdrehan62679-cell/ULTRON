# ULTRON 8.0 status against the "Neural Core" spec (27 Dec 2026)

Verified in CI: the selected unit tests, APK build and an emulator run (no fatal crash). Nothing was tested on a real phone.

## Implemented in this release
- Neural Core particle sphere for every assistant state, new blue palette.
- Simple home screen; Home, Chat, Voice, Workspace and Settings navigation.
- Test launch commands work only in the emulator build.
- Calls, webhooks and memory changes are blocked in a request that has read outside content.
- Saved memories related to a request now reach the AI.
- New Gmail app passwords and Telegram tokens are encrypted; Android backup is off.
- Phone APK is no longer debuggable.
- Wake word no longer accepts plain "ultra"; interrupt detection calibrates after speech starts.

## Partial (mostly what existed before)
- UI: Chat, Settings, Calls, AI tools and the other screens keep their old layout with the new colours.
- Voice: turn based, not streaming. Interrupting stops speech but not the running request.
- Routing: Gemini with free fallbacks. No automatic choice by task, no model dashboard beyond Models.
- Memory: facts, vault and recall. No hybrid search, reranking or consolidation.
- Agents: planner/researcher/builder/creator/executor/reviewer team. No parallel execution.
- Research: web sources. No academic/competitive/news modes or contradiction detection.
- Multimodal: images, PDF, Word, PowerPoint, on-device OCR. No XLSX, audio or video.
- Phone, browser and laptop control as before.

## Not done
- MCP client, floating Dynamic-Island assistant, power profiles beyond the existing four, cost budgets.
- Kannada and Urdu voice support was not added or checked.
- Battery, memory and latency measurements on the Motorola Edge 70 Fusion.

## Open security items (need the owner's decision)
- The repository is public and contains the signing keystore, the licence secret and an unlock code.
- A Gmail password saved by an older version stays unencrypted until it is entered again.
- A failover between AI providers can repeat an action.
