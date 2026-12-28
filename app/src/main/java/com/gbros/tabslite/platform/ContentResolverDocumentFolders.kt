package com.gbros.tabslite.platform

import android.content.ContentResolver
import android.net.Uri
import android.provider.DocumentsContract
import android.provider.DocumentsContract.Document
import androidx.core.net.toUri
import com.gbros.tabslite.utilities.DocumentFolders
import com.gbros.tabslite.utilities.FolderItem

/** [DocumentFolders] for the tree URIs Android's folder picker returns, and the documents in them */
class ContentResolverDocumentFolders(private val contentResolver: ContentResolver) : DocumentFolders {
    override fun name(folder: String): String? =
        contentResolver.query(documentUri(folder), arrayOf(Document.COLUMN_DISPLAY_NAME), null, null, null)?.use { cursor ->
            if (cursor.moveToFirst()) cursor.getString(0) else null
        }

    override fun list(folder: String): List<FolderItem> {
        val parent = documentUri(folder)
        val children = DocumentsContract.buildChildDocumentsUriUsingTree(parent, DocumentsContract.getDocumentId(parent))
        val columns = arrayOf(Document.COLUMN_DOCUMENT_ID, Document.COLUMN_DISPLAY_NAME, Document.COLUMN_MIME_TYPE, Document.COLUMN_SIZE)
        val cursor = contentResolver.query(children, columns, null, null, null) ?: throw IllegalStateException("Couldn't list a folder")
        return cursor.use {
            buildList {
                while (it.moveToNext()) {
                    val document = DocumentsContract.buildDocumentUriUsingTree(parent, it.getString(0))
                    // the size is null if the provider doesn't know it, which reads as 0
                    add(FolderItem(document.toString(), it.getString(1).orEmpty(), isFolder = it.getString(2) == Document.MIME_TYPE_DIR, size = it.getLong(3)))
                }
            }
        }
    }

    // the provider adds a number to a name that's taken
    override fun createFolder(parent: String, name: String): String = create(parent, Document.MIME_TYPE_DIR, name)

    override fun createFile(folder: String, name: String, mimeType: String): String = create(folder, mimeType, name)

    /** Creates a document in [folder] and returns its URI */
    private fun create(folder: String, mimeType: String, name: String): String =
        DocumentsContract.createDocument(contentResolver, documentUri(folder), mimeType, name)?.toString()
            ?: throw IllegalStateException("Couldn't create a document")

    /** The URI of [folder] as a document: the picker's names the tree itself, while folders listed or created in one are documents already */
    private fun documentUri(folder: String): Uri {
        val uri = folder.toUri()
        val isDocument = uri.pathSegments.let { it.size >= 4 && it[0] == "tree" && it[2] == "document" }
        return if (isDocument) uri else DocumentsContract.buildDocumentUriUsingTree(uri, DocumentsContract.getTreeDocumentId(uri))
    }
}
