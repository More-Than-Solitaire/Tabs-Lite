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
        val outputStream = contentResolver.openOutputStream(document.toUri())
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
