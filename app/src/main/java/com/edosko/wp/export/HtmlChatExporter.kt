package com.edosko.wp.export

import android.database.sqlite.SQLiteDatabase
import com.edosko.wp.media.MediaLink
import java.io.File
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

class HtmlChatExporter {

    fun export(dbFile: File, mediaDir: File, outputHtml: File, mediaLinks: List<MediaLink> = emptyList()) {
        outputHtml.parentFile?.mkdirs()
        val db = SQLiteDatabase.openDatabase(dbFile.path, null, SQLiteDatabase.OPEN_READONLY)
        val chats = mutableListOf<ChatRow>()
        val messagesByChat = mutableMapOf<String, MutableList<MessageRow>>()
        val contactNames = mutableMapOf<String, String>()
        val mediaByMessageId = mediaLinks.associateBy { it.messageId }
        try {
            loadContacts(db, contactNames)
            loadChats(db, chats, contactNames)
            loadMessages(db, messagesByChat, mediaByMessageId)
        } finally {
            db.close()
        }
        outputHtml.writeText(buildHtml(chats, messagesByChat, contactNames, mediaDir))
    }

    private data class ChatRow(val jid: String, val title: String)
    private data class MessageRow(
        val text: String?,
        val timestamp: Long,
        val fromMe: Boolean,
        val mediaFileName: String?
    )

    private fun loadContacts(db: SQLiteDatabase, out: MutableMap<String, String>) {
        if (!tableExists(db, "wa_contacts")) return
        db.rawQuery("SELECT jid, display_name FROM wa_contacts", null).use { c ->
            while (c.moveToNext()) {
                val jid = c.getString(0) ?: continue
                val name = c.getString(1) ?: continue
                out[jid] = name
            }
        }
    }

    private fun loadChats(db: SQLiteDatabase, out: MutableList<ChatRow>, contacts: Map<String, String>) {
        if (!tableExists(db, "chat")) return
        db.rawQuery("SELECT jid, subject FROM chat ORDER BY _id DESC", null).use { c ->
            while (c.moveToNext()) {
                val jid = c.getString(0) ?: continue
                val subject = c.getString(1)
                val title = subject?.takeIf { it.isNotBlank() } ?: contacts[jid] ?: jid
                out.add(ChatRow(jid, title))
            }
        }
    }

    private fun loadMessages(
        db: SQLiteDatabase,
        out: MutableMap<String, MutableList<MessageRow>>,
        mediaByMessageId: Map<Long, MediaLink>
    ) {
        if (!tableExists(db, "message")) return
        db.rawQuery(
            """
            SELECT _id, key_remote_jid, data, timestamp, key_from_me
            FROM message ORDER BY timestamp ASC
            """.trimIndent(), null
        ).use { c ->
            while (c.moveToNext()) {
                val msgId = c.getLong(0)
                val jid = c.getString(1) ?: continue
                val media = mediaByMessageId[msgId]?.filePath?.let { File(it).name }
                out.getOrPut(jid) { mutableListOf() }.add(
                    MessageRow(
                        text = c.getString(2),
                        timestamp = c.getLong(3),
                        fromMe = c.getInt(4) == 1,
                        mediaFileName = media
                    )
                )
            }
        }
    }

    private fun buildHtml(
        chats: List<ChatRow>,
        messages: Map<String, List<MessageRow>>,
        contacts: Map<String, String>,
        mediaDir: File
    ): String {
        val fmt = SimpleDateFormat("yyyy-MM-dd HH:mm", Locale.getDefault())
        val sb = StringBuilder()
        sb.append(
            """
            <!DOCTYPE html>
            <html lang="tr">
            <head>
            <meta charset="utf-8"/>
            <meta name="viewport" content="width=device-width, initial-scale=1"/>
            <title>Edosko WP</title>
            <style>
            body{font-family:system-ui,sans-serif;margin:0;background:#ece5dd}
            header{background:#075e54;color:#fff;padding:16px}
            .chat{border-bottom:1px solid #ddd;padding:12px;background:#fff;cursor:pointer}
            .panel{display:none;padding:16px}
            .panel.active{display:block}
            .msg{max-width:80%;margin:8px 0;padding:8px 12px;border-radius:8px;clear:both}
            .me{float:right;background:#dcf8c6}
            .them{float:left;background:#fff}
            .time{font-size:11px;color:#666;margin-top:4px}
            img,video,audio{max-width:100%;margin-top:6px}
            .loadmore{display:block;margin:12px auto;padding:8px 16px}
            </style>
            </head>
            <body>
            <header><h1>Edosko WP</h1><p>WhatsApp yedek goruntuleyici</p></header>
            <div id="list">
            """.trimIndent()
        )
        val chatList = if (chats.isNotEmpty()) chats else messages.keys.map { ChatRow(it, contacts[it] ?: it) }
        for (chat in chatList) {
            val id = escapeId(chat.jid)
            sb.append("""<div class="chat" onclick="showChat('$id')"><strong>${escape(chat.title)}</strong></div>""")
        }
        sb.append("</div>")
        for (chat in chatList) {
            val id = escapeId(chat.jid)
            val msgs = messages[chat.jid].orEmpty()
            sb.append("""<div class="panel" id="chat-$id">""")
            sb.append("""<button onclick="showList()">← Geri</button><h2>${escape(chat.title)}</h2>""")
            sb.append("""<div class="msgs" data-total="${msgs.size}">""")
            for (msg in msgs) {
                appendMessage(sb, msg, fmt, mediaDir)
            }
            sb.append("</div>")
            sb.append("</div>")
        }
        sb.append(
            """
            <script>
            function showChat(id){
              document.getElementById('list').style.display='none';
              document.querySelectorAll('.panel').forEach(p=>p.classList.remove('active'));
              document.getElementById('chat-'+id).classList.add('active');
            }
            function showList(){
              document.getElementById('list').style.display='block';
              document.querySelectorAll('.panel').forEach(p=>p.classList.remove('active'));
            }
            </script>
            </body></html>
            """.trimIndent()
        )
        return sb.toString()
    }

    private fun appendMessage(sb: StringBuilder, msg: MessageRow, fmt: SimpleDateFormat, mediaDir: File) {
        val cls = if (msg.fromMe) "me" else "them"
        sb.append("""<div class="msg $cls">""")
        if (!msg.text.isNullOrBlank()) sb.append("""<div>${escape(msg.text)}</div>""")
        if (msg.mediaFileName != null) {
            val mediaFile = File(mediaDir, msg.mediaFileName)
            if (mediaFile.exists()) {
                val rel = "media/${msg.mediaFileName}"
                when {
                    msg.mediaFileName.endsWith(".jpg", true) ||
                        msg.mediaFileName.endsWith(".jpeg", true) ||
                        msg.mediaFileName.endsWith(".png", true) ->
                        sb.append("""<img src="$rel" alt="medya"/>""")
                    msg.mediaFileName.endsWith(".mp4", true) ->
                        sb.append("""<video controls src="$rel"></video>""")
                    msg.mediaFileName.endsWith(".opus", true) ||
                        msg.mediaFileName.endsWith(".mp3", true) ->
                        sb.append("""<audio controls src="$rel"></audio>""")
                    else -> sb.append("""<a href="$rel">${escape(msg.mediaFileName)}</a>""")
                }
            } else {
                sb.append("""<div>[medya: ${escape(msg.mediaFileName)}]</div>""")
            }
        } else if (msg.text.isNullOrBlank()) {
            sb.append("""<div>[medya]</div>""")
        }
        sb.append("""<div class="time">${fmt.format(Date(msg.timestamp))}</div>""")
        sb.append("</div>")
    }

    private fun escape(s: String) = s
        .replace("&", "&amp;")
        .replace("<", "&lt;")
        .replace(">", "&gt;")
        .replace("'", "&#39;")

    private fun escapeId(s: String) = s.replace("@", "_").replace(".", "_")

    private fun tableExists(db: SQLiteDatabase, table: String): Boolean {
        db.rawQuery(
            "SELECT name FROM sqlite_master WHERE type='table' AND name=?",
            arrayOf(table)
        ).use { return it.count > 0 }
    }
}
