package com.gbros.tabslite.platform

import com.gbros.tabslite.utilities.DocumentFiles
import android.content.ContentResolver
import android.provider.DocumentsContract
import androidx.core.net.toUri

/**
 * [DocumentFiles] for the content URIs Android's file pickers return
 */
class ContentResolverDocumentFiles(private val contentResolver: ContentResolver) : DocumentFiles {
    override fun readText(document: String): String? =
        contentResolver.openInputStream(document.toUri())?.use { it.reader().readText() }

    override fun write(document: String, bytes: ByteArray) {
        // "wt", as the default "w" keeps the end of a longer file that is overwritten (Android 10+)
        val outputStream = contentResolver.openOutputStream(document.toUri(), "wt")
            ?: throw IllegalStateException("Couldn't open $document for writing")
        outputStream.use {
            it.write(bytes)
            it.flush()
        }
    }

    override fun delete(document: String) {
        DocumentsContract.deleteDocument(contentResolver, document.toUri())
    }
}
