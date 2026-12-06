package com.example.jarvis

import java.io.BufferedReader
import java.io.BufferedWriter
import java.io.InputStreamReader
import java.io.OutputStreamWriter
import java.nio.charset.Charset
import javax.net.ssl.SSLSocket
import javax.net.ssl.SSLSocketFactory

/**
 * Tiny IMAP client (like OpenJarvis' gmail_imap connector) so ULTRON can read the whole
 * Gmail inbox with a Google "App password" — no OAuth app needed.
 */
class ImapClient(private val host: String = "imap.gmail.com", private val port: Int = 993) {
    data class Mail(val from: String, val subject: String, val date: String, val snippet: String, val unread: Boolean)

    private lateinit var socket: SSLSocket
    private lateinit var reader: BufferedReader
    private lateinit var writer: BufferedWriter
    private var tag = 0

    private fun cmd(c: String): List<String> {
        val t = "A${++tag}"
        writer.write("$t $c\r\n"); writer.flush()
        val lines = mutableListOf<String>()
        while (true) {
            val l = reader.readLine() ?: throw IllegalStateException("IMAP connection closed")
            lines += l
            if (l.startsWith("$t ")) {
                if (!l.startsWith("$t OK")) throw IllegalStateException("IMAP: " + l.removePrefix("$t ").take(160))
                return lines
            }
        }
    }

    fun <T> session(user: String, appPassword: String, block: ImapClient.() -> T): T {
        socket = (SSLSocketFactory.getDefault().createSocket(host, port) as SSLSocket).apply { soTimeout = 25_000 }
        reader = BufferedReader(InputStreamReader(socket.getInputStream(), Charsets.ISO_8859_1))
        writer = BufferedWriter(OutputStreamWriter(socket.getOutputStream(), Charsets.ISO_8859_1))
        try {
            reader.readLine()
            cmd("LOGIN ${quote(user)} ${quote(appPassword)}")
            return block()
        } finally {
            runCatching { cmd("LOGOUT") }
            runCatching { socket.close() }
        }
    }

    /** Latest [limit] emails from INBOX (newest first). */
    fun latest(limit: Int = 10, unreadOnly: Boolean = false, query: String = ""): List<Mail> {
        cmd("SELECT INBOX")
        val criteria = buildString {
            append(if (unreadOnly) "UNSEEN" else "ALL")
            if (query.isNotBlank()) append(" OR FROM ${quote(query)} SUBJECT ${quote(query)}")
        }
        val ids = cmd("SEARCH $criteria").firstOrNull { it.startsWith("* SEARCH") }
            ?.removePrefix("* SEARCH")?.trim()?.split(" ")?.filter { it.isNotBlank() }.orEmpty()
        val pick = ids.takeLast(limit).reversed()
        return pick.mapNotNull { id -> runCatching { fetch(id) }.getOrNull() }
    }

    private fun fetch(id: String): Mail {
        val lines = cmd("FETCH $id (FLAGS BODY.PEEK[HEADER.FIELDS (FROM SUBJECT DATE)] BODY.PEEK[TEXT]<0.1500>)")
        val all = lines.joinToString("\n")
        val unread = !Regex("FLAGS \\(([^)]*)\\)").find(all)?.groupValues?.get(1).orEmpty().contains("\\Seen")
        fun header(n: String) = Regex("(?im)^$n:\\s*(.*(?:\\n[ \\t].*)*)").find(all)?.groupValues?.get(1)
            ?.replace(Regex("\\n[ \\t]+"), " ")?.let(::decodeMime)?.trim().orEmpty()
        val textStart = all.indexOf("BODY[TEXT]")
        val body = if (textStart >= 0) all.substring(textStart).substringAfter("\n") else ""
        val snippet = cleanBody(body).take(300)
        return Mail(header("From"), header("Subject"), header("Date"), snippet, unread)
    }

    private fun quote(s: String) = "\"" + s.replace("\\", "\\\\").replace("\"", "\\\"") + "\""

    companion object {
        /** Decodes =?UTF-8?B?...?= / =?UTF-8?Q?...?= encoded words. */
        fun decodeMime(s: String): String = Regex("=\\?([^?]+)\\?([BbQq])\\?([^?]*)\\?=").replace(s) { m ->
            val cs = runCatching { Charset.forName(m.groupValues[1]) }.getOrDefault(Charsets.UTF_8)
            runCatching {
                if (m.groupValues[2].equals("B", true)) String(android.util.Base64.decode(m.groupValues[3], android.util.Base64.DEFAULT), cs)
                else String(qp(m.groupValues[3].replace('_', ' ')), cs)
            }.getOrDefault(m.value)
        }

        private fun qp(s: String): ByteArray {
            val out = java.io.ByteArrayOutputStream()
            var i = 0
            while (i < s.length) {
                val c = s[i]
                if (c == '=' && i + 1 < s.length) {
                    val hex = s.substring(i + 1, minOf(i + 3, s.length))
                    val v = hex.toIntOrNull(16)
                    if (v != null && hex.length == 2) { out.write(v); i += 3; continue }
                    if (hex.startsWith("\n") || hex.startsWith("\r")) { i += if (hex.startsWith("\r\n")) 3 else 2; continue }
                }
                out.write(c.code and 0xFF); i++
            }
            return out.toByteArray()
        }

        fun cleanBody(raw: String): String {
            var t = raw
            if (t.contains("Content-Transfer-Encoding: quoted-printable", true) || Regex("=[0-9A-F]{2}").containsMatchIn(t))
                t = String(qp(t.replace("=\r\n", "").replace("=\n", "")), Charsets.UTF_8)
            t = t.replace(Regex("(?is)<style.*?</style>|<script.*?</script>"), " ")
                .replace(Regex("<[^>]+>"), " ")
                .replace(Regex("(?m)^(--|Content-|MIME-).*$"), " ")
                .replace("&nbsp;", " ").replace("&amp;", "&")
                .replace(Regex("\\s+"), " ")
            return t.trim()
        }
    }
}
