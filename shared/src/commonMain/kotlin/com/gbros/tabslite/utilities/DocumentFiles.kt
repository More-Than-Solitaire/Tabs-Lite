package com.gbros.tabslite.utilities

/**
 * A document is named by the string the platform's file picker gave (on Android, a content URI).
 * Every call blocks, so call it on an IO dispatcher.
 */
interface DocumentFiles {
    /** Null if [document] couldn't be opened. */
    fun readText(document: String): String?

    /** Writes [bytes] to [document]; throws if it couldn't be written */
    @Throws(Exception::class)
    fun write(document: String, bytes: ByteArray)

    /** Deletes [document]; throws if it couldn't be deleted */
    @Throws(Exception::class)
    fun delete(document: String)
}
