package com.gbros.tabslite.utilities

/**
 * Folders the user picks, named like the documents of [DocumentFiles], which reads and writes the files in them.
 * Every call blocks, so call it on an IO dispatcher.
 */
interface DocumentFolders {
    /** The folder's name as the user sees it, or null if it can't be read */
    fun name(folder: String): String?

    /** What's directly in [folder], in no particular order; throws if it can't be read */
    @Throws(Exception::class)
    fun list(folder: String): List<FolderItem>

    /** Creates a folder in [parent] and returns it; one that already has [name] is kept, and the new one gets another name */
    @Throws(Exception::class)
    fun createFolder(parent: String, name: String): String

    /** Creates an empty file named [name] (with its extension) in [folder] and returns it as a document; throws if it can't */
    @Throws(Exception::class)
    fun createFile(folder: String, name: String, mimeType: String): String
}

/** A file or folder in a folder */
data class FolderItem(
    /** What [DocumentFiles] knows the file by, or [DocumentFolders] the folder */
    val document: String,
    /** Its name, with the extension if it has one */
    val name: String,
    /** Whether it's a folder */
    val isFolder: Boolean,
    /** A file's size in bytes, or 0 if it isn't known */
    val size: Long = 0,
)

/** For a device without folders to pick */
object NoDocumentFolders : DocumentFolders {
    override fun name(folder: String): String? = null
    override fun list(folder: String): List<FolderItem> = emptyList()
    override fun createFolder(parent: String, name: String): String = throw UnsupportedOperationException("No folders")
    override fun createFile(folder: String, name: String, mimeType: String): String = throw UnsupportedOperationException("No folders")
}
