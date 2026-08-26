package com.edosko.wp.crypto

import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Test

class Key15ParserTest {

    private val parser = Key15Parser()

    @Test
    fun deriveBackupKey_isDeterministic() {
        val root = ByteArray(32) { it.toByte() }
        val a = parser.deriveBackupKey(root)
        val b = parser.deriveBackupKey(root)
        assertArrayEquals(a, b)
        assertEquals(32, a.size)
    }

    @Test
    fun parseRaw32ByteKey() {
        val root = ByteArray(32) { (it + 1).toByte() }
        val key = parser.parse(root)
        assertEquals(32, key.size)
    }
}
