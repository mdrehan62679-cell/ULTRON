package com.example.agency

import android.Manifest
import android.app.NotificationChannel
import android.app.NotificationManager
import android.content.Context
import android.content.pm.PackageManager
import android.os.Build
import androidx.core.app.NotificationCompat
import androidx.core.app.NotificationManagerCompat
import androidx.core.content.ContextCompat
import com.example.R
import com.example.agent.MiniAppStore
import com.example.agent.PhoneActions
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import org.json.JSONArray
import org.json.JSONObject
import java.io.File

// ---------------------------------------------------------------- job model

class StepState(
    val id: String, val agent: String, val title: String, val instruction: String,
    val tool: String?, var toolArgs: JSONObject, val dependsOn: List<String>, val acceptance: String
) {
    /** PENDING | DONE | BLOCKED | SKIPPED | HELD */
    var status = "PENDING"
    var attempts = 0
    var output = ""
    var score = -1
    var warning = ""
    var evidence = ""
    var firstPass = false
    var feedback = ""
}

class Job(val id: String, val goal: String) {
    /** QUEUED | RUNNING | DONE | PARTIAL | FAILED */
    var status = "QUEUED"
    val steps = mutableListOf<StepState>()
    var redoRounds = 0
    var summary = ""
    var verdict = ""
    val usedLessons = mutableSetOf<String>()
    val log = mutableListOf<String>()
}

/** One JSON file per job, rewritten after every step: this is the checkpoint that makes resume possible. */
class JobStore(context: Context) {
    private val dir = File(context.filesDir, "ultron_agency/jobs").apply { mkdirs() }

    fun save(job: Job) {
        val steps = JSONArray()
        job.steps.forEach { s ->
            steps.put(
                JSONObject().put("id", s.id).put("agent", s.agent).put("title", s.title).put("ins", s.instruction)
                    .put("tool", s.tool ?: JSONObject.NULL).put("args", s.toolArgs).put("deps", JSONArray(s.dependsOn))
                    .put("acc", s.acceptance).put("st", s.status).put("n", s.attempts).put("out", s.output.take(20000))
                    .put("sc", s.score).put("warn", s.warning).put("ev", s.evidence).put("fp", s.firstPass).put("fb", s.feedback)
            )
        }
        val o = JSONObject().put("id", job.id).put("goal", job.goal).put("status", job.status).put("redo", job.redoRounds)
            .put("summary", job.summary).put("verdict", job.verdict).put("steps", steps)
            .put("lessons", JSONArray(job.usedLessons.toList())).put("log", JSONArray(job.log.takeLast(80)))
        runCatching { File(dir, "${job.id}.json").writeText(o.toString()) }
    }

    private fun parse(f: File): Job? = runCatching {
        val o = JSONObject(f.readText())
        val job = Job(o.getString("id"), o.getString("goal"))
        job.status = o.optString("status", "QUEUED"); job.redoRounds = o.optInt("redo")
        job.summary = o.optString("summary"); job.verdict = o.optString("verdict")
        o.optJSONArray("lessons")?.let { a -> for (i in 0 until a.length()) job.usedLessons += a.getString(i) }
        o.optJSONArray("log")?.let { a -> for (i in 0 until a.length()) job.log += a.getString(i) }
        val arr = o.optJSONArray("steps") ?: JSONArray()
        for (i in 0 until arr.length()) {
            val s = arr.getJSONObject(i)
            val deps = s.optJSONArray("deps")?.let { d -> (0 until d.length()).map { d.getString(it) } } ?: emptyList()
            val st = StepState(
                s.getString("id"), s.getString("agent"), s.optString("title"), s.optString("ins"),
                if (s.isNull("tool")) null else s.optString("tool"), s.optJSONObject("args") ?: JSONObject(), deps, s.optString("acc")
            )
            st.status = s.optString("st", "PENDING"); st.attempts = s.optInt("n"); st.output = s.optString("out")
            st.score = s.optInt("sc", -1); st.warning = s.optString("warn"); st.evidence = s.optString("ev")
            st.firstPass = s.optBoolean("fp"); st.feedback = s.optString("fb")
            job.steps += st
        }
        job
    }.getOrNull()

    fun all(): List<Job> = dir.listFiles { f -> f.extension == "json" }?.sortedByDescending { it.lastModified() }?.mapNotNull { parse(it) }.orEmpty()
    fun latest(): Job? = all().firstOrNull()
    fun prune() = dir.listFiles { f -> f.extension == "json" }?.sortedByDescending { it.lastModified() }?.drop(20)?.forEach { it.delete() }
}

// ---------------------------------------------------------------- the orchestrator

/**
 * The Orchestrator is deterministic code, not a prompt (adapted from agency-agents' Agents Orchestrator):
 *   Planner -> [Researcher | Builder | Creator | Executor] -> Reviewer (per step, up to 3 tries)
 *           -> Reality Checker (whole job, one redo round) -> Retrospective (lessons).
 * It runs in the background, checkpoints after every step, and notifies the Boss at the end.
 */
class AgencyRunner private constructor(private val context: Context) {

    companion object {
        @Volatile private var instance: AgencyRunner? = null
        fun get(context: Context): AgencyRunner =
            instance ?: synchronized(this) { instance ?: AgencyRunner(context.applicationContext).also { instance = it } }

        private const val MAX_STEPS = 8
        private const val MAX_TRIES = 3
        private const val CHANNEL = "ultron_agency"
    }

    /** Set by UltronAgent: runs one ULTRON tool and returns its text result. */
    var toolRunner: (suspend (String, JSONObject) -> String)? = null

    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    private val queue = Mutex()
    private val store = JobStore(context)
    private val lessons = LessonStore(context)
    private val phone = PhoneActions(context)

    // ---------------- public API

    fun start(goal: String): String {
        val job = Job("j" + System.currentTimeMillis().toString(36), goal.trim())
        store.save(job)
        scope.launch { queue.withLock { runJob(job) } }
        return "Job ${job.id} shuru ho gaya. Planner, Researcher, Builder, Reviewer sab background mein kaam karenge; poora hone par notification aayega."
    }

    /** Called when the app starts: finish jobs that were interrupted (e.g. the process was killed). */
    fun resumeUnfinished() {
        store.all().filter { it.status == "RUNNING" || it.status == "QUEUED" }.forEach { job ->
            scope.launch { queue.withLock { runJob(job) } }
        }
    }

    fun status(): String {
        val job = store.latest() ?: return "Abhi koi agent job nahi hai."
        val lines = job.steps.joinToString("\n") { "${it.id} ${it.title} [${it.agent}] ${it.status}" + if (it.score >= 0) " ${it.score}/10" else "" }
        return "Job ${job.id} (${job.status}): ${job.goal.take(100)}\n$lines\n" +
            (if (job.summary.isNotBlank()) job.summary + "\n" else "") + "Team record: ${lessons.statsLine()}"
    }

    /** Runs the actions that were held for the Boss (messages, calls, webhooks). */
    suspend fun approveHeld(): String {
        val job = store.latest() ?: return "Koi job nahi hai."
        val held = job.steps.filter { it.status == "HELD" }
        if (held.isEmpty()) return "Approval ke liye koi action ruka hua nahi hai."
        val runner = toolRunner ?: return "ERROR: tool runner not ready"
        val out = held.map { s ->
            val r = try { runner(s.tool.orEmpty(), s.toolArgs) } catch (e: Exception) { "ERROR: ${e.message}" }
            s.status = if (r.startsWith("ERROR")) "BLOCKED" else "DONE"
            s.evidence = r.take(300)
            "${s.title}: ${r.take(120)}"
        }
        store.save(job)
        return "Approved actions done:\n" + out.joinToString("\n")
    }

    // ---------------- job lifecycle

    private suspend fun runJob(job: Job) {
        job.status = "RUNNING"; store.save(job)
        try {
            if (job.steps.isEmpty()) plan(job)
            runSteps(job)
            var gaps = realityCheck(job)
            if (gaps != null && job.redoRounds < 1) {
                job.redoRounds++
                val (stepId, text) = gaps
                resetFrom(job, stepId, text)
                runSteps(job)
                gaps = realityCheck(job)
            }
            finish(job)
        } catch (e: Exception) {
            job.status = "FAILED"
            job.summary = "Boss, job beech mein ruk gaya: ${e.message?.take(160)}. Jo ho chuka hai wo save hai."
            job.log += "FATAL ${e.message}"
            store.save(job)
            notify("ULTRON job failed", job.summary)
        }
    }

    // ---------------- Planner

    private fun plan(job: Job) {
        val spec = AgencyRoster.planner
        val ls = lessons.forAgent("planner"); job.usedLessons += ls
        var feedback = ""
        for (attempt in 1..2) {
            try {
                val o = AgencyLlm.json(spec, "GOAL: ${job.goal}$feedback", ls)
                val steps = parsePlan(o)
                job.steps += steps
                job.log += "plan: ${steps.size} steps"
                store.save(job)
                return
            } catch (e: Exception) {
                job.log += "planner attempt $attempt failed: ${e.message}"
                feedback = "\n\nYour previous plan was rejected: ${e.message}. Fix it."
            }
        }
        // Degraded mode: rule-based plan, so there is always a plan.
        job.steps += fallbackPlan(job.goal)
        job.log += "planner down: used rule-based plan"
        store.save(job)
    }

    private fun parsePlan(o: JSONObject): List<StepState> {
        val arr = o.optJSONArray("steps") ?: throw IllegalArgumentException("no steps array")
        if (arr.length() == 0 || arr.length() > MAX_STEPS) throw IllegalArgumentException("need 1-$MAX_STEPS steps")
        val seen = mutableListOf<String>()
        val out = mutableListOf<StepState>()
        for (i in 0 until arr.length()) {
            val s = arr.getJSONObject(i)
            val id = s.optString("id").ifBlank { "s${i + 1}" }
            val agent = s.optString("agent").lowercase()
            if (id in seen) throw IllegalArgumentException("duplicate id $id")
            if (agent !in setOf("researcher", "builder", "creator", "executor")) throw IllegalArgumentException("unknown agent '$agent'")
            val deps = s.optJSONArray("depends_on")?.let { d -> (0 until d.length()).map { d.getString(it) } } ?: emptyList()
            // Dependencies must point to EARLIER steps: this makes cycles impossible.
            deps.forEach { if (it !in seen) throw IllegalArgumentException("step $id depends on unknown/later step $it") }
            val tool = s.optString("tool").takeIf { it.isNotBlank() && it != "null" }
            if (agent == "executor") {
                if (tool == null || (tool !in AgencyRoster.safeTools && tool !in AgencyRoster.heldTools))
                    throw IllegalArgumentException("executor step $id has missing or disallowed tool '$tool'")
            }
            val instruction = s.optString("instruction").ifBlank { throw IllegalArgumentException("step $id has no instruction") }
            out += StepState(
                id, agent, s.optString("title", id), instruction, if (agent == "executor") tool else null,
                s.optJSONObject("tool_args") ?: JSONObject(), deps, s.optString("acceptance", "Output fully satisfies the instruction.")
            )
            seen += id
        }
        return out
    }

    private fun fallbackPlan(goal: String): List<StepState> {
        val g = goal.lowercase()
        val steps = mutableListOf<StepState>()
        val code = Regex("app|code|html|script|website|game|program").containsMatchIn(g)
        val content = Regex("video|post|reel|youtube|instagram|caption|script|blog|article|essay").containsMatchIn(g)
        steps += StepState("s1", "researcher", "Research", "Research what is needed for this goal: $goal", null, JSONObject(), emptyList(),
            "Fact sheet with sources and an Unknowns list.")
        if (code) steps += StepState("s2", "builder", "Build", "Build exactly what the goal asks: $goal", null, JSONObject(), listOf("s1"),
            "Complete working artifact, no placeholders.")
        else if (content) steps += StepState("s2", "creator", "Create", "Create the content the goal asks for: $goal", null, JSONObject(), listOf("s1"),
            "Ready-to-use content with title, caption and hashtags.")
        return steps
    }

    // ---------------- step loop

    private suspend fun runSteps(job: Job) {
        for (step in job.steps) {
            if (step.status == "DONE" || step.status == "HELD" || step.status == "BLOCKED" || step.status == "SKIPPED") continue
            val depStates = step.dependsOn.mapNotNull { id -> job.steps.firstOrNull { it.id == id } }
            if (depStates.any { it.status != "DONE" }) {
                step.status = "SKIPPED"
                step.evidence = "waiting on ${depStates.filter { it.status != "DONE" }.joinToString { it.id + "=" + it.status }}"
                store.save(job); continue
            }
            if (step.agent == "executor") runExecutor(job, step, depStates) else runProducer(job, step, depStates)
            store.save(job)
        }
    }

    private fun depInput(deps: List<StepState>): String =
        if (deps.isEmpty()) "(none)" else deps.joinToString("\n") { "[${it.title} / ${it.agent}]\n" + AgencyLlm.fence(it.output.take(6000)) }

    /** Producer -> Reviewer loop with feedback, plateau detection, and a degraded-but-honest exit. */
    private fun runProducer(job: Job, step: StepState, deps: List<StepState>) {
        val spec = AgencyRoster.byId(step.agent) ?: run { step.status = "BLOCKED"; step.evidence = "unknown agent"; return }
        val ls = lessons.forAgent(spec.id); job.usedLessons += ls
        val rls = lessons.forAgent("reviewer"); job.usedLessons += rls
        var best = ""
        var bestScore = -1
        var lastScore = -1
        var feedback = step.feedback
        var reviewerDown = false
        for (attempt in 1..MAX_TRIES) {
            step.attempts = attempt
            val prompt = buildString {
                append("OVERALL GOAL: ${job.goal}\nYOUR STEP: ${step.title}\nINSTRUCTION: ${step.instruction}\n")
                append("ACCEPTANCE (you will be judged on this): ${step.acceptance}\nINPUT FROM EARLIER STEPS:\n${depInput(deps)}")
                if (feedback.isNotBlank()) append("\n\nREVIEWER FEEDBACK on your last attempt, fix every point:\n$feedback")
            }
            val out = try { AgencyLlm.call(spec, prompt, ls) } catch (e: Exception) {
                job.log += "${step.id} attempt $attempt: producer error ${e.message?.take(80)}"; continue
            }
            if (bestScore < 0) best = out
            val verdict = try {
                review(step, out, rls)
            } catch (e: Exception) {
                job.log += "${step.id}: reviewer down ${e.message?.take(80)}"; reviewerDown = true; null
            }
            if (verdict == null) {
                // Reviewer unavailable: keep the output but flag it. The Reality Checker will see the flag.
                step.output = out; step.score = 5; step.warning = "unreviewed (reviewer unavailable)"; step.status = "DONE"
                lessons.recordRun(spec.id, false)
                return
            }
            val (pass, score, fix) = verdict
            if (score > bestScore) { best = out; bestScore = score }
            if (pass) {
                step.output = out; step.score = score; step.status = "DONE"; step.firstPass = attempt == 1
                lessons.recordRun(spec.id, attempt == 1)
                return
            }
            if (attempt >= 2 && score <= lastScore) { job.log += "${step.id}: score plateau at $score, stopping retries"; break }
            lastScore = score
            feedback = fix
        }
        lessons.recordRun(spec.id, false)
        step.output = best; step.score = bestScore
        if (best.isNotBlank() && bestScore >= 5) {
            step.status = "DONE"; step.warning = "passed with warnings (score $bestScore/10)"
        } else {
            step.status = "BLOCKED"; step.warning = if (reviewerDown) "reviewer down" else "failed review after ${step.attempts} tries"
            step.evidence = feedback.take(300)
        }
    }

    /** Returns (pass, score, fix) or throws if the Reviewer cannot be reached. */
    private fun review(step: StepState, output: String, rls: List<String>): Triple<Boolean, Int, String> {
        val producerKind = AgencyRoster.byId(step.agent)?.kind
        // A different provider than the producer judges the work, so both do not share the same blind spots.
        val kind = if (producerKind == "research") "reasoning" else "general"
        val o = AgencyLlm.json(
            AgencyRoster.reviewer,
            "STEP: ${step.title}\nINSTRUCTION: ${step.instruction}\nACCEPTANCE: ${step.acceptance}\nOUTPUT TO JUDGE:\n${AgencyLlm.fence(output.take(9000))}",
            rls, kind
        )
        val score = o.optInt("score", 0).coerceIn(0, 10)
        val pass = o.optString("verdict").equals("PASS", true) && score >= 7
        val issues = o.optJSONArray("issues")?.let { a -> (0 until a.length()).joinToString("; ") { a.getString(it) } }.orEmpty()
        return Triple(pass, score, (o.optString("fix") + " " + issues).trim())
    }

    private suspend fun runExecutor(job: Job, step: StepState, deps: List<StepState>) {
        val tool = step.tool.orEmpty()
        val args = JSONObject()
        step.toolArgs.keys().forEach { k ->
            var v = step.toolArgs.opt(k)?.toString().orEmpty()
            deps.forEach { d -> v = v.replace("{{${d.id}}}", d.output.take(8000)) }
            args.put(k, v)
        }
        step.toolArgs = args
        if (tool in AgencyRoster.heldTools) {
            step.status = "HELD"; step.evidence = "prepared, waiting for the Boss: $tool"
            return
        }
        if (tool !in AgencyRoster.safeTools) { step.status = "BLOCKED"; step.evidence = "tool not allowed: $tool"; return }
        val runner = toolRunner ?: run { step.status = "BLOCKED"; step.evidence = "tool runner not ready"; return }
        var result = ""
        for (attempt in 1..2) {
            step.attempts = attempt
            result = try { runner(tool, args) } catch (e: Exception) { "ERROR: ${e.message}" }
            if (!result.startsWith("ERROR") && !result.startsWith("Unknown tool")) break
            kotlinx.coroutines.delay(2000)
        }
        step.evidence = result.take(500); step.output = result
        val failed = result.startsWith("ERROR") || result.startsWith("Unknown tool")
        step.status = if (failed) "BLOCKED" else "DONE"
        if (!failed) step.score = 10
        lessons.recordRun("executor", !failed && step.attempts == 1)
    }

    // ---------------- Reality Checker

    /** Returns (stepIdToRedo, gaps) when the goal is not really met, else null. */
    private fun realityCheck(job: Job): Pair<String, String>? {
        val evidence = job.steps.joinToString("\n") {
            "${it.id} ${it.title} [${it.agent}] status=${it.status} score=${it.score} tries=${it.attempts} ${it.warning}\n  evidence: ${(it.evidence.ifBlank { it.output }).take(300)}"
        }
        return try {
            val ls = lessons.forAgent("reviewer")
            val o = AgencyLlm.json(AgencyRoster.realityChecker, "GOAL: ${job.goal}\nJOB EVIDENCE:\n${AgencyLlm.fence(evidence)}", ls, "reasoning")
            job.verdict = o.optString("verdict", "NEEDS_WORK").uppercase()
            val gaps = o.optJSONArray("gaps")?.let { a -> (0 until a.length()).joinToString("; ") { a.getString(it) } }.orEmpty()
            job.log += "reality: ${job.verdict} $gaps"
            val redo = o.optString("redo_step").takeIf { id -> job.steps.any { it.id == id && it.agent != "executor" } }
            if (job.verdict == "READY" || redo == null) null else redo to gaps
        } catch (e: Exception) {
            job.verdict = "UNVERIFIED"
            job.log += "reality checker down: ${e.message?.take(80)}"
            null
        }
    }

    private fun resetFrom(job: Job, stepId: String, gaps: String) {
        val reset = mutableSetOf(stepId)
        job.steps.forEach { s -> if (s.dependsOn.any { it in reset }) reset += s.id }
        job.steps.filter { it.id in reset }.forEach {
            it.status = "PENDING"; it.output = ""; it.score = -1; it.warning = ""; it.evidence = ""
            it.feedback = if (it.id == stepId) "The Reality Checker found these gaps: $gaps" else ""
        }
        job.log += "redo from $stepId"
        store.save(job)
    }

    // ---------------- finish: report, lessons, notification

    private fun finish(job: Job) {
        val done = job.steps.count { it.status == "DONE" }
        val clean = job.steps.all { it.status == "DONE" && it.warning.isBlank() } && job.verdict == "READY"
        job.status = when {
            clean -> "DONE"
            done == 0 -> "FAILED"
            else -> "PARTIAL"
        }
        val held = job.steps.filter { it.status == "HELD" }
        val blocked = job.steps.filter { it.status == "BLOCKED" || it.status == "SKIPPED" }
        val files = saveDeliverables(job)
        job.summary = buildString {
            append(when (job.status) {
                "DONE" -> "Boss, kaam poora ho gaya ($done/${job.steps.size} steps, Reality Check: READY)."
                "PARTIAL" -> "Boss, kaam zyadatar ho gaya ($done/${job.steps.size} steps), kuch cheezein adhoori hain."
                else -> "Boss, ye kaam nahi ho paya."
            })
            if (files.isNotEmpty()) append(" Files: Downloads/ULTRON/${files.joinToString(", ")}.")
            if (held.isNotEmpty()) append(" Aapki approval chahiye: ${held.joinToString { it.title }} — bolo 'approve karo'.")
            if (blocked.isNotEmpty()) append(" Atke: ${blocked.joinToString { it.title + " (" + (it.warning.ifBlank { it.evidence }).take(50) + ")" }}.")
            if (job.verdict == "UNVERIFIED") append(" Final check available nahi tha.")
        }
        store.save(job); store.prune()
        notify("ULTRON: ${job.status}", job.summary)
        learn(job)
    }

    private fun saveDeliverables(job: Job): List<String> {
        val names = mutableListOf<String>()
        val report = StringBuilder("# ULTRON job ${job.id}\n\nGoal: ${job.goal}\nStatus: ${job.status} (${job.verdict})\n\n")
        job.steps.forEach { s ->
            report.append("## ${s.title} [${s.agent}] ${s.status}${if (s.warning.isNotBlank()) " — ${s.warning}" else ""}\n\n${s.output.ifBlank { s.evidence }}\n\n")
            val html = if (s.agent == "builder") extractHtml(s.output) else null
            if (html != null) {
                val name = "ULTRON_${job.id}_${s.id}.html"
                runCatching { MiniAppStore.save(context, "${job.id}_${s.id}", html) }
                if (runCatching { phone.saveFile(html.toByteArray(), name, "text/html") }.isSuccess) names += name
            }
        }
        val rn = "ULTRON_job_${job.id}.md"
        if (runCatching { phone.saveFile(report.toString().toByteArray(), rn, "text/markdown") }.isSuccess) names += rn
        return names
    }

    private fun extractHtml(raw: String): String? {
        var h = raw.trim()
        val start = h.indexOf("<!DOCTYPE", ignoreCase = true).takeIf { it >= 0 } ?: h.indexOf("<html", ignoreCase = true)
        if (start < 0) return null
        h = h.substring(start).substringBeforeLast("```").trim()
        return h.takeIf { it.contains("</html>", true) }
    }

    /** Self-improvement: score the lessons that were used, then ask the Retrospective for new ones. */
    private fun learn(job: Job) {
        lessons.feedback(job.usedLessons, job.status == "DONE")
        val trace = buildString {
            append("GOAL: ${job.goal}\nFINAL: ${job.status} / ${job.verdict}\n")
            job.steps.forEach { append("${it.id} ${it.agent} ${it.status} tries=${it.attempts} score=${it.score} ${it.warning} ${it.evidence.take(120)}\n") }
            append("LOG:\n${job.log.takeLast(25).joinToString("\n")}")
        }
        // Only worth a model call when something went wrong or needed retries.
        val interesting = job.status != "DONE" || job.steps.any { it.attempts > 1 || it.warning.isNotBlank() }
        if (!interesting) return
        try {
            val o = AgencyLlm.json(AgencyRoster.retrospective, "JOB TRACE:\n${AgencyLlm.fence(trace)}", emptyList(), "reasoning")
            val arr = o.optJSONArray("lessons") ?: return
            for (i in 0 until minOf(3, arr.length())) {
                val l = arr.getJSONObject(i)
                lessons.add(l.optString("agent"), l.optString("text"))
            }
        } catch (_: Exception) { /* learning is best-effort, never blocks a job */ }
    }

    // ---------------- notification

    private fun notify(title: String, text: String) {
        runCatching {
            if (Build.VERSION.SDK_INT >= 33 &&
                ContextCompat.checkSelfPermission(context, Manifest.permission.POST_NOTIFICATIONS) != PackageManager.PERMISSION_GRANTED
            ) return
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
                context.getSystemService(NotificationManager::class.java)
                    ?.createNotificationChannel(NotificationChannel(CHANNEL, "ULTRON agent jobs", NotificationManager.IMPORTANCE_DEFAULT))
            }
            val n = NotificationCompat.Builder(context, CHANNEL)
                .setSmallIcon(R.mipmap.ic_launcher).setContentTitle(title).setContentText(text.take(100))
                .setStyle(NotificationCompat.BigTextStyle().bigText(text)).setAutoCancel(true).build()
            NotificationManagerCompat.from(context).notify((System.currentTimeMillis() % 100000).toInt(), n)
        }
    }
}
