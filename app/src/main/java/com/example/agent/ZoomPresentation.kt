package com.example.agent

import android.util.Base64
import com.example.data.ai.KeylessAi
import org.json.JSONArray
import org.json.JSONObject

/**
 * Prezi-style zooming presentations, generated 100% free and keyless: the built-in brain
 * writes the outline, and ULTRON renders a self-contained HTML deck that flies and zooms
 * between topic cards (CSS transforms) like Prezi. It opens inside ULTRON as a mini app.
 */
object ZoomPresentation {

    data class Node(val title: String, val bullets: List<String>, val color: String)

    private val PALETTE = listOf("#00e5ff", "#7850ff", "#ff5fa2", "#ffb74d", "#4dd0e1", "#9ccc65", "#ff8a65", "#ba68c8")

    /** Asks the keyless brain for an outline; falls back to a simple topic grid. */
    private fun outline(topic: String, nodeCount: Int): List<Node> {
        val system = "You design presentations. Reply with ONLY the JSON object."
        val prompt = """
            Design a Prezi-style zooming presentation about: $topic
            Reply with ONLY JSON:
            {"title":"...","subtitle":"...","nodes":[{"title":"...","bullets":["...","...","..."]}]}
            Exactly $nodeCount nodes, 3-4 short bullets each, no filler, correct grammar,
            language of the topic (English by default).
        """.trimIndent()
        val raw = runCatching { KeylessAi.ask(prompt, system, kind = "writing") }.getOrElse { "" }
        val json = runCatching {
            val start = raw.indexOf('{')
            val end = raw.lastIndexOf('}')
            if (start >= 0 && end > start) JSONObject(raw.substring(start, end + 1)) else JSONObject()
        }.getOrDefault(JSONObject())
        val arr = json.optJSONArray("nodes") ?: JSONArray()
        val nodes = (0 until arr.length()).take(nodeCount).mapNotNull { i ->
            val o = arr.optJSONObject(i) ?: return@mapNotNull null
            val t = o.optString("title").trim()
            if (t.isBlank()) return@mapNotNull null
            val bl = o.optJSONArray("bullets") ?: JSONArray()
            Node(t, (0 until bl.length()).map { bl.optString(it) }.filter { it.isNotBlank() }.take(4),
                PALETTE[i % PALETTE.size])
        }
        if (nodes.isNotEmpty()) return nodes
        return (1..nodeCount).map { i ->
            Node("$topic — part $i", listOf("Point $i.1 (keyless fallback outline)", "Point $i.2"), PALETTE[i % PALETTE.size])
        }
    }

    private fun esc(s: String) = s.replace("&", "&amp;").replace("<", "&lt;").replace(">", "&gt;").replace("\"", "&quot;")

    /** Builds the complete self-contained HTML (Prezi-style pan & zoom). */
    fun buildHtml(topic: String, subtitle: String, nodes: List<Node>): String {
        // Lay the nodes out on a big plane in a smooth pseudo-random path (Prezi vibe).
        val pos = StringBuilder()
        val cards = StringBuilder()
        nodes.forEachIndexed { i, n ->
            val angle = i * 2.39996 // golden-angle spiral: an organic Prezi-like path
            val radius = 520 * (i + 1)
            val x = (radius * kotlin.math.cos(angle)).toInt()
            val y = (radius * 0.62 * kotlin.math.sin(angle)).toInt()
            val rot = ((i % 3) - 1) * 2.5
            pos.append("""{x:$x,y:$y,z:0.9,i:$i},""")
            val bullets = n.bullets.joinToString("") { "<li>${esc(it)}</li>" }
            cards.append(
                """<div class="card" id="n$i" style="border-color:${n.color}">
                     <div class="badge" style="background:${n.color}">${i + 1}</div>
                     <h2>${esc(n.title)}</h2><ul>$bullets</ul>
                   </div>"""
            )
        }
        val path = pos.toString().trimEnd(',')
        val titleCard = """<div class="card big" id="nT">
              <h1>${esc(topic)}</h1>
              <p class="sub">${esc(subtitle)}</p>
              <p class="hint">Tap / arrow keys se navigate • ULTRON Zoom Deck</p>
            </div>"""
        return """<!DOCTYPE html>
<html><head><meta charset="utf-8">
<meta name="viewport" content="width=device-width,initial-scale=1,user-scalable=no">
<title>${esc(topic)}</title>
<style>
 html,body{margin:0;height:100%;background:radial-gradient(1200px 800px at 30% 20%,#0b2545,#020b18 70%);
   color:#eaf6ff;font-family:-apple-system,'Segoe UI',Roboto,sans-serif;overflow:hidden;touch-action:none}
 #stage{position:fixed;inset:0}
 #world{position:absolute;left:50%;top:50%;transform-origin:0 0;transition:transform .8s cubic-bezier(.4,0,.2,1)}
 .card{position:absolute;width:520px;min-height:300px;transform:translate(-50%,-50%);
   background:rgba(8,20,38,.92);border:3px solid #00e5ff;border-radius:22px;padding:26px 30px;
   box-shadow:0 18px 60px rgba(0,0,0,.55)}
 .card h2{margin:6px 0 14px;font-size:40px;color:#fff}
 .card ul{margin:0;padding-left:22px;font-size:24px;line-height:1.5;color:#bfe3ff}
 .card.big{width:640px;text-align:center;padding:44px 36px}
 .card.big h1{font-size:56px;margin:0 0 10px}
 .sub{font-size:26px;color:#9fc6e8;margin:0}
 .hint{margin-top:26px;font-size:15px;color:#5f7f9d}
 .badge{position:absolute;top:-18px;left:-14px;width:44px;height:44px;border-radius:50%;
   color:#020b18;font-weight:800;font-size:22px;display:flex;align-items:center;justify-content:center}
 #bar{position:fixed;right:12px;bottom:12px;display:flex;gap:8px;z-index:9}
 #bar button{width:46px;height:46px;border-radius:12px;border:1px solid #23415f;background:#0a1c33;
   color:#bfe3ff;font-size:20px}
 #prog{position:fixed;left:50%;bottom:16px;transform:translateX(-50%);color:#5f7f9d;font-size:14px;z-index:9}
</style></head>
<body>
<div id="stage"><div id="world">
  $titleCard
  $cards
</div></div>
<div id="bar"><button id="ov">&#x1F310;</button><button id="prev">&#8592;</button><button id="next">&#8594;</button></div>
<div id="prog"></div>
<script>
var P=[{x:0,y:0,z:1.0,i:'T'},$path];
var cur=0;
function show(k){
  cur=Math.max(0,Math.min(P.length-1,k));
  var p=P[cur];
  document.getElementById('world').style.transform=
    'translate('+(-p.x)+'px,'+(-p.y)+'px) scale('+p.z+')';
  document.getElementById('prog').textContent=
    (cur+1)+' / '+P.length+(p.i==='T'?' • Title':'');
}
function goTo(i){
  for(var k=0;k<P.length;k++){ if(P[k].i===i){ show(k); return; } }
}
document.getElementById('next').onclick=function(){show(cur+1)};
document.getElementById('prev').onclick=function(){show(cur-1)};
document.getElementById('ov').onclick=function(){show(0)};
window.addEventListener('keydown',function(e){
  if(e.key==='ArrowRight'||e.key===' ') show(cur+1);
  if(e.key==='ArrowLeft') show(cur-1);
});
var sx=0;
document.getElementById('stage').addEventListener('touchstart',function(e){sx=e.touches[0].clientX});
document.getElementById('stage').addEventListener('touchend',function(e){
  var dx=e.changedTouches[0].clientX-sx;
  if(dx<-40) show(cur+1); else if(dx>40) show(cur-1);
});
show(0);
</script></body></html>"""
    }

    /** Generates and saves the deck; returns the report for the Boss. */
    fun create(context: android.content.Context, topic: String, nodeCount: Int, withCover: Boolean): String {
        if (topic.isBlank()) return "ERROR: topic khali hai"
        val outlineNodes = outline(topic, nodeCount.coerceIn(3, 8))
        val (subtitle, _) = splitTitle(topic)
        var html = buildHtml(topic, subtitle, outlineNodes)
        if (withCover) {
            runCatching {
                val bytes = KeylessAi.imageBytes(
                    "Cinematic wide background artwork for a futuristic presentation titled '${topic.take(60)}', " +
                        "no text, no letters, dark blue cinematic lighting", 1024, 1024
                )
                if (bytes.first.isNotEmpty()) {
                    val b64 = Base64.encodeToString(bytes.first, Base64.NO_WRAP)
                    html = html.replaceFirst("</style>", """
                        .cover{position:fixed;inset:0;z-index:-1;opacity:.18;background:url(data:image/jpeg;base64,$b64) center/cover no-repeat}
                        </style>""")
                    html = html.replaceFirst("<body>", "<body>\n<div class=\"cover\"></div>")
                }
            }
        }
        val name = safeName("$topic Zoom Deck")
        MiniAppStore.save(context, name, html)
        context.startActivity(
            android.content.Intent(context, MiniAppActivity::class.java)
                .putExtra(MiniAppActivity.EXTRA_NAME, name)
                .addFlags(android.content.Intent.FLAG_ACTIVITY_NEW_TASK)
        )
        runCatching { PhoneActions(context).saveFile(html.toByteArray(), "$name.html", "text/html") }
        return "Prezi-style Zoom Deck '$name' taiyar: ${outlineNodes.size} zoomable topics, cover image ke saath. " +
            "ULTRON mein khul gaya — swipe/tap se zoom karo. Downloads/ULTRON/$name.html mein bhi saved hai."
    }

    private fun splitTitle(topic: String): Pair<String, String> {
        val parts = topic.split(" - ", " | ", " — ", limit = 2)
        return if (parts.size == 2) parts[0].trim() to parts[1].trim() else topic.trim() to "ULTRON Zoom Deck"
    }

    private fun safeName(name: String): String =
        name.replace(Regex("[^A-Za-z0-9\\- ]"), "").trim().take(40).ifBlank { "ULTRON Zoom Deck" }
}
