package com.edosko.wp.media

import android.database.sqlite.SQLiteDatabase
import java.io.File

data class MediaLink(val messageId: Long, val filePath: String, val mimeType: String?)

class MediaLinkResolver {

    fun resolveMessages(dbFile: File, backupMediaRoot: File): List<MediaLink> {
        if (!dbFile.exists()) return emptyList()
        val db = SQLiteDatabase.openDatabase(dbFile.path, null, SQLiteDatabase.OPEN_READONLY)
        val links = mutableListOf<MediaLink>()
        try {
            if (tableExists(db, "message_media")) {
                db.rawQuery(
                    """
                    SELECT message_row_id, file_path, mime_type FROM message_media
                    WHERE file_path IS NOT NULL
                    """.trimIndent(), null
                ).use { c ->
                    while (c.moveToNext()) {
                        val path = c.getString(1) ?: continue
                        val resolved = resolveMediaPath(backupMediaRoot, path)
                        links.add(MediaLink(c.getLong(0), resolved, c.getString(2)))
                    }
                }
            }
            if (tableExists(db, "message") && links.isEmpty()) {
                db.rawQuery(
                    "SELECT _id, media_url FROM message WHERE media_url IS NOT NULL",
                    null
                ).use { c ->
                    while (c.moveToNext()) {
                        val path = c.getString(1) ?: continue
                        links.add(MediaLink(c.getLong(0), resolveMediaPath(backupMediaRoot, path), null))
                    }
                }
            }
        } finally {
            db.close()
        }
        return links
    }

    fun copyLinkedMedia(links: List<MediaLink>, backupRoot: File, exportMediaDir: File): Int {
        exportMediaDir.mkdirs()
        var copied = 0
        for (link in links) {
            val src = File(link.filePath)
            val candidate = if (src.exists()) src else findByFileName(backupRoot, File(link.filePath).name)
            if (candidate != null && candidate.exists()) {
                val dest = File(exportMediaDir, candidate.name)
                candidate.copyTo(dest, overwrite = true)
                copied++
            }
        }
        return copied
    }

    private fun resolveMediaPath(backupRoot: File, dbPath: String): String {
        val direct = File(backupRoot, dbPath)
        if (direct.exists()) return direct.absolutePath
        val byName = findByFileName(backupRoot, File(dbPath).name)
        return byName?.absolutePath ?: direct.absolutePath
    }

    private fun findByFileName(root: File, name: String): File? =
        root.walkTopDown().firstOrNull { it.isFile && it.name == name }

    private fun tableExists(db: SQLiteDatabase, table: String): Boolean {
        db.rawQuery(
            "SELECT name FROM sqlite_master WHERE type='table' AND name=?",
            arrayOf(table)
        ).use { return it.count > 0 }
    }
}
