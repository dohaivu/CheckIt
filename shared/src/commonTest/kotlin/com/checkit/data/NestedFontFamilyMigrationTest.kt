package com.checkit.data

import androidx.sqlite.SQLiteConnection
import androidx.sqlite.SQLiteStatement
import kotlinx.coroutines.test.runTest
import kotlin.test.Test
import kotlin.test.assertEquals

class NestedFontFamilyMigrationTest {

    @Test
    fun migration20To21AddsNonNullFontFamilyColumnWithDefault() = runTest {
        val connection = RecordingConnection()

        NestedItemFontFamilyMigration20To21.migrate(connection)

        assertEquals(
            listOf(
                "ALTER TABLE nested_list_items ADD COLUMN fontFamily TEXT NOT NULL DEFAULT 'Default'"
            ),
            connection.executedSql
        )
    }

    private class RecordingConnection : SQLiteConnection {
        val executedSql = mutableListOf<String>()

        override fun prepare(sql: String): SQLiteStatement {
            executedSql += sql
            return NoOpStatement
        }

        override fun inTransaction(): Boolean = false
        override fun close() {}
    }

    private object NoOpStatement : SQLiteStatement {
        override fun bindBlob(index: Int, value: ByteArray) {}
        override fun bindDouble(index: Int, value: Double) {}
        override fun bindLong(index: Int, value: Long) {}
        override fun bindText(index: Int, value: String) {}
        override fun bindNull(index: Int) {}
        override fun getBlob(index: Int): ByteArray = ByteArray(0)
        override fun getDouble(index: Int): Double = 0.0
        override fun getLong(index: Int): Long = 0L
        override fun getText(index: Int): String = ""
        override fun isNull(index: Int): Boolean = true
        override fun getColumnCount(): Int = 0
        override fun getColumnName(index: Int): String = ""
        override fun getColumnType(index: Int): Int = 0
        override fun step(): Boolean = false
        override fun reset() {}
        override fun clearBindings() {}
        override fun close() {}
    }
}
