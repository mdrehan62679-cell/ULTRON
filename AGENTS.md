# ULTRON Agent Team

Say a big goal once ("Boss ke liye ek quiz app banao aur uska launch video script likho"). ULTRON calls `run_agency`,
and the team below finishes it in the background. You get a notification at the end. You are only asked for
one thing: **approval before anything reaches other people** (SMS, WhatsApp, email, calls, webhooks).

The roles are adapted from [msitarzewski/agency-agents](https://github.com/msitarzewski/agency-agents) (MIT, see
`THIRD_PARTY_NOTICES.md`) and condensed to fit a phone. Code: `app/src/main/java/com/example/agency/`.

## The pipeline

```
Goal -> Planner -> for each step in order:
          Researcher | Builder | Creator  ->  Reviewer  --PASS--> next step
                                                 |FAIL (feedback, max 3 tries)--> back to the producer
          Executor (runs one ULTRON tool)  ->  evidence = the tool's real result
     -> Reality Checker (whole goal; one redo round) -> Retrospective (lessons) -> report + notification
```

The **Orchestrator** is plain code (`AgencyRunner`), not a prompt, so the flow cannot drift. It owns the plan, the retry
counters, the checkpoints and the handoffs.

## Agents

| Agent | Receives | Decides | Passes on |
|---|---|---|---|
| **Planner** (Senior PM + Sprint Prioritizer) | The goal, its own past lessons | Smallest sufficient list of steps (max 8), which agent does each, a measurable acceptance line per step, dependencies | JSON plan to the Orchestrator |
| **Researcher** (Trend Researcher) | Step instruction, acceptance, dependency outputs, reviewer feedback | Which facts are current and trustworthy; what is still unknown | Fact sheet with sources + `Unknowns` to Reviewer, then to later steps |
| **Builder** (Rapid Prototyper + Senior Dev) | Same inputs | How to implement exactly what was asked, nothing extra | Complete code / HTML / document to Reviewer |
| **Creator** (Content Creator + Video Optimization) | Same inputs, research | Hook, structure, 3 titles, caption, hashtags, thumbnail prompt | Content package to Reviewer |
| **Executor** (DevOps Automator) | A tool name + arguments, with `{{s1}}` filled from earlier steps | Nothing creative. Safe tools run; outward-reaching tools are held | The tool's real result as evidence |
| **Reviewer** (Code Reviewer + Evidence Collector) | The step, its acceptance line, the output. Never the producer's reasoning | PASS (score 7+) or FAIL, with issues and exact fix | Feedback to the producer, or green light |
| **Reality Checker** (Reality Checker) | Goal + every step's status, score, evidence | READY or NEEDS_WORK (defaults to NEEDS_WORK) and which step to redo | Verdict to the Orchestrator |
| **Retrospective** (Workflow Optimizer) | Compact trace of the finished job | Up to 3 general lessons | Lesson store |

Safe tools the Executor runs alone: `create_presentation, generate_image, build_app, code_agent, design_ui, save_note,
meeting_notes, grammar_check, remember_fact`.
Held until you say "approve karo": `send_sms, send_whatsapp, compose_email, make_call, n8n_trigger`.

## Error handling

| What goes wrong | What happens |
|---|---|
| AI call fails or times out | Retry once after 1.5 s, then provider fallback (`AiProviders.expert`: Claude / Gemini / DeepSeek order per task kind), then the built-in keyless free brain (`KeylessAi`), then the on-device model. No API key is required for any of it. |
| Same kind keeps failing | Circuit breaker: after 3 failures, that kind is routed through the general provider order for 60 s |
| Agent returns bad JSON | One repair retry ("return ONLY JSON"), then treated as an agent failure |
| Plan is invalid (unknown agent, forward or cyclic dependency, disallowed tool, over 8 steps) | Planner is told why and retries once; if still bad, a rule-based plan is used. There is always a plan |
| Output fails review | Producer gets the reviewer's exact fixes; max 3 tries; stops early if the score does not improve |
| Still failing after retries | Score 5+ : kept, flagged "passed with warnings". Below 5: step BLOCKED, dependents SKIPPED, independent steps continue |
| Reviewer is down | Output kept but flagged "unreviewed"; the Reality Checker sees the flag |
| Tool returns an error | Executor retries once after 2 s, then BLOCKED with the error as evidence |
| Reality Checker finds a gap | One redo round: the named step and its dependents re-run with the gaps as feedback |
| App killed mid-job | State is saved after every step; the job resumes on next app start and skips finished steps |
| Prompt injection in web or agent text | Untrusted text is wrapped in `<<<DATA ... DATA>>>`, agents are told to treat it as facts only; executor tools are an allow-list |

The final report always says what is done, what is held for you, and what is stuck and why.
Nothing fails silently: `Downloads/ULTRON/ULTRON_job_<id>.md` has every step's output.

## How it improves itself

1. **Retrospective** reads the trace of any job that needed retries, had warnings or failed, and proposes up to 3 short general lessons.
2. Lessons are stored per agent and injected into that agent's next prompts (top 4 by score).
3. **Outcome scoring**: lessons used in a clean job gain +1, in a bad job lose 1, and are dropped at -3. Max 6 lessons per agent.
4. **Stats**: first-pass rate per agent is tracked (`agency_status` shows it) so you can see which agent needs a better prompt.

Guardrails: lessons only change prompts. They cannot touch code, the Reviewer's rules, the held-action list or your approval
step. Lessons containing words such as skip, ignore, bypass, disable, auto-approve, "without review", keys, passwords or
tokens are rejected. The Reviewer judges with a different provider than the producer where two keys exist.

## Use it

- Voice or text: "Ultron, ek quiz app banao aur uska video script aur caption likho" -> `run_agency`.
- "Ultron, agency status" -> progress. "Approve karo" -> runs held actions.

## Not included (yet)

- Posting to YouTube or Instagram: ULTRON has no upload tool, so a job ends with ready-to-post files and text.
- The other ~200 agency-agents roles are not bundled. The 8 above cover the loop; more specialists can be added as entries in `AgencyRoster.kt`.
