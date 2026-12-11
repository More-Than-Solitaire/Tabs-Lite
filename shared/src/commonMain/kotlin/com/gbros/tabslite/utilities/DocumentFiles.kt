package com.gbros.tabslite.utilities

/**
 * Reads and writes the files (documents) the user picks to import from or export to. A document is
 * named by the string the platform's file picker gave (on Android, a content URI). Every call
 * blocks, so call it on an IO dispatcher.
 */
interface DocumentFiles {
    /**
     * The text of [document], or null if it couldn't be opened
     */
    fun readText(document: String): String?

    /**
     * Replace the content of [document] with [bytes]
     *
     * @throws Exception if it couldn't be written
     */
    @Throws(Exception::class)
    fun write(document: String, bytes: ByteArray)

    /**
     * Delete [document]
     *
     * @throws Exception if it couldn't be deleted
     */
    @Throws(Exception::class)
    fun delete(document: String)
}
