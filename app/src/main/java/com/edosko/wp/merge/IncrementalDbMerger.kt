package com.edosko.wp.merge

import android.database.sqlite.SQLiteDatabase
import java.io.File

class IncrementalDbMerger {

    fun merge(baseDb: File, incrementDbs: List<File>, outputDb: File) {
        outputDb.parentFile?.mkdirs()
        if (outputDb.exists()) outputDb.delete()
        baseDb.copyTo(outputDb, overwrite = true)

        val sorted = incrementDbs.sortedBy { it.name }
        val main = SQLiteDatabase.openDatabase(outputDb.path, null, SQLiteDatabase.OPEN_READWRITE)
        try {
            for (inc in sorted) {
                main.execSQL("ATTACH DATABASE '${inc.absolutePath}' AS inc")
                mergeTable(main, "message")
                mergeTable(main, "chat")
                mergeTable(main, "media_refs")
                mergeTable(main, "message_media")
                main.execSQL("DETACH DATABASE inc")
            }
        } finally {
            main.close()
        }
    }

    private fun mergeTable(db: SQLiteDatabase, table: String) {
        if (!tableExists(db, table) || !tableExistsAttached(db, table)) return
        val cols = getColumns(db, table)
        if (cols.isEmpty()) return
        val colList = cols.joinToString(", ")
        db.execSQL(
            """
            INSERT OR IGNORE INTO main.$table ($colList)
            SELECT $colList FROM inc.$table
            """.trimIndent()
        )
    }

    private fun tableExists(db: SQLiteDatabase, table: String): Boolean {
        db.rawQuery(
            "SELECT name FROM sqlite_master WHERE type='table' AND name=?",
            arrayOf(table)
        ).use { return it.count > 0 }
    }

    private fun tableExistsAttached(db: SQLiteDatabase, table: String): Boolean {
        db.rawQuery(
            "SELECT name FROM inc.sqlite_master WHERE type='table' AND name=?",
            arrayOf(table)
        ).use { return it.count > 0 }
    }

    private fun getColumns(db: SQLiteDatabase, table: String): List<String> {
        db.rawQuery("PRAGMA table_info($table)", null).use { cursor ->
            val cols = mutableListOf<String>()
            while (cursor.moveToNext()) {
                cols.add(cursor.getString(1))
            }
            return cols
        }
    }
}
