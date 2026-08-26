package com.edosko.wp.local

import java.io.File
import java.io.FileOutputStream
import java.util.zip.ZipEntry
import java.util.zip.ZipOutputStream

object ZipBuilder {
    fun createZip(files: List<File>, outputZip: File) {
        outputZip.parentFile?.mkdirs()
        ZipOutputStream(FileOutputStream(outputZip)).use { zipOut ->
            for (file in files) {
                zipOut.putNextEntry(ZipEntry(file.name))
                file.inputStream().use { it.copyTo(zipOut) }
                zipOut.closeEntry()
            }
        }
    }

    fun createZipFromDirectory(sourceDir: File, outputZip: File, prefix: String = "") {
        outputZip.parentFile?.mkdirs()
        val files = sourceDir.walkTopDown().filter { it.isFile }.toList()
        ZipOutputStream(FileOutputStream(outputZip)).use { zipOut ->
            for (file in files) {
                val rel = file.relativeTo(sourceDir).path.replace('\\', '/')
                val entryName = if (prefix.isBlank()) rel else "$prefix/$rel"
                zipOut.putNextEntry(ZipEntry(entryName))
                file.inputStream().use { it.copyTo(zipOut) }
                zipOut.closeEntry()
            }
        }
    }
}
