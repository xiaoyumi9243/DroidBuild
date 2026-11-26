package com.xiaoyumi.droidbuild.provider

import android.content.Context
import android.content.res.AssetFileDescriptor
import android.database.Cursor
import android.database.MatrixCursor
import android.graphics.Point
import android.os.CancellationSignal
import android.os.ParcelFileDescriptor
import android.provider.DocumentsContract
import android.provider.DocumentsContract.Document
import android.provider.DocumentsContract.Root
import android.provider.DocumentsProvider
import android.util.Log
import android.webkit.MimeTypeMap
import com.xiaoyumi.droidbuild.R
import java.io.File
import java.io.FileNotFoundException
import java.util.LinkedList

/**
 * Storage Access Framework provider rooted at the application private directory.
 *
 * The structure, document-id scheme and method semantics follow the mature AOSP
 * ExternalStorageProvider implementation: document ids are `root:relative/path`, every
 * entry point validates that the target exists and has the expected type, creation never
 * overwrites an existing name (it builds a unique one instead), and child queries of a
 * non-directory fail instead of returning a misleading empty cursor.
 */
class LocalDocumentsProvider : DocumentsProvider() {

    companion object {
        private const val TAG = "DroidBuildDocs"
        private const val AUTHORITY = "com.xiaoyumi.droidbuild.files"
        private const val ROOT_ID = "root"
        private const val ROOT_TITLE = "DroidBuild"
        private const val DOC_ID_SEPARATOR = ":"

        private val DEFAULT_ROOT_COLUMNS = arrayOf(
            Root.COLUMN_ROOT_ID,
            Root.COLUMN_DOCUMENT_ID,
            Root.COLUMN_TITLE,
            Root.COLUMN_SUMMARY,
            Root.COLUMN_FLAGS,
            Root.COLUMN_ICON,
            Root.COLUMN_AVAILABLE_BYTES,
            Root.COLUMN_MIME_TYPES,
        )

        private val DEFAULT_DOC_COLUMNS = arrayOf(
            Document.COLUMN_DOCUMENT_ID,
            Document.COLUMN_DISPLAY_NAME,
            Document.COLUMN_MIME_TYPE,
            Document.COLUMN_SIZE,
            Document.COLUMN_LAST_MODIFIED,
            Document.COLUMN_FLAGS,
        )

        /** Extensions the platform MimeTypeMap does not know but file managers show badly. */
        private val EXTRA_MIMES = mapOf(
            "apk" to "application/vnd.android.package-archive",
            "aab" to "application/x-authorware-bin",
            "so" to "application/x-sharedlib",
            "a" to "application/x-archive",
            "jar" to "application/java-archive",
            "dex" to "application/x-dex",
            "class" to "application/java-vm",
            "kt" to "text/x-kotlin",
            "kts" to "text/x-kotlin",
            "gradle" to "text/x-gradle",
            "properties" to "text/plain",
            "smali" to "text/plain",
            "sh" to "application/x-sh",
            "aar" to "application/zip",
            "img" to "application/octet-stream",
            "iso" to "application/x-iso9660-image",
            "xz" to "application/x-xz",
            "tgz" to "application/gzip",
            "7z" to "application/x-7z-compressed",
            "ttf" to "font/ttf",
            "otf" to "font/otf",
            "sig" to "application/octet-stream",
        )
    }

    private lateinit var rootDir: File

    override fun onCreate(): Boolean {
        val context: Context = context ?: return false
        rootDir = context.filesDir
        Log.i(TAG, "SAF provider rooted at ${rootDir.absolutePath}")
        return true
    }

    // ------------------------------------------------------------------ document ids

    private fun getDocIdForFile(file: File): String {
        if (file.canonicalFile == rootDir.canonicalFile) return ROOT_ID + DOC_ID_SEPARATOR
        return ROOT_ID + DOC_ID_SEPARATOR + file.toRelativeString(rootDir)
    }

    private fun getFileForDocId(docId: String): File {
        if (!docId.startsWith(ROOT_ID + DOC_ID_SEPARATOR)) {
            throw FileNotFoundException("Invalid document id: $docId")
        }
        val relative = docId.substring(ROOT_ID.length + 1)
        val target = if (relative.isEmpty()) rootDir else File(rootDir, relative)
        val canonicalRoot = rootDir.canonicalFile
        val canonicalTarget = target.canonicalFile
        if (canonicalTarget != canonicalRoot &&
            !canonicalTarget.path.startsWith(canonicalRoot.path + File.separator)
        ) {
            throw SecurityException("Refusing path outside the private directory: $docId")
        }
        if (!canonicalTarget.exists()) throw FileNotFoundException("Document not found: $docId")
        return canonicalTarget
    }

    private fun notifyParent(file: File) {
        val uri = DocumentsContract.buildChildDocumentsUri(
            AUTHORITY,
            getDocIdForFile(file.parentFile ?: rootDir),
        )
        runCatching { context?.contentResolver?.notifyChange(uri, null) }
    }

    // ------------------------------------------------------------------ queries

    override fun queryRoots(projection: Array<out String>?): Cursor {
        val columns = projection ?: DEFAULT_ROOT_COLUMNS
        val cursor = MatrixCursor(columns)
        runCatching {
            cursor.setNotificationUri(
                context!!.contentResolver,
                DocumentsContract.buildRootsUri(AUTHORITY),
            )
        }
        val docId = getDocIdForFile(rootDir)
        val row = columns.map { col ->
            when (col) {
                Root.COLUMN_ROOT_ID -> ROOT_ID
                Root.COLUMN_DOCUMENT_ID -> docId
                Root.COLUMN_TITLE -> ROOT_TITLE
                Root.COLUMN_SUMMARY ->
                    "DroidBuild private directory · environments, projects, build outputs"
                Root.COLUMN_FLAGS ->
                    Root.FLAG_SUPPORTS_CREATE or
                        Root.FLAG_SUPPORTS_SEARCH or
                        Root.FLAG_SUPPORTS_IS_CHILD or
                        Root.FLAG_LOCAL_ONLY
                Root.COLUMN_ICON -> R.mipmap.ic_launcher
                Root.COLUMN_AVAILABLE_BYTES -> rootDir.freeSpace
                Root.COLUMN_MIME_TYPES -> "*/*"
                else -> null
            }
        }
        cursor.addRow(row)
        return cursor
    }

    override fun queryDocument(documentId: String, projection: Array<out String>?): Cursor {
        val cursor = docCursor(projection)
        runCatching {
            cursor.setNotificationUri(
                context!!.contentResolver,
                DocumentsContract.buildDocumentUri(AUTHORITY, documentId),
            )
        }
        cursor.includeFile(getFileForDocId(documentId), documentId)
        return cursor
    }

    override fun queryChildDocuments(
        parentDocumentId: String,
        projection: Array<out String>?,
        sortOrder: String?,
    ): Cursor {
        val cursor = docCursor(projection)
        runCatching {
            cursor.setNotificationUri(
                context!!.contentResolver,
                DocumentsContract.buildChildDocumentsUri(AUTHORITY, parentDocumentId),
            )
        }
        val parent = getFileForDocId(parentDocumentId)
        // Returning an empty cursor for a regular file makes clients believe it is an empty
        // directory and then fail later when they try to create inside it.
        if (!parent.isDirectory) throw FileNotFoundException("Not a directory: $parentDocumentId")
        val children = parent.listFiles()
            ?: throw FileNotFoundException("Cannot list directory: $parentDocumentId")
        children.sortedWith(compareByDescending<File> { it.isDirectory }.thenBy { it.name })
            .forEach { cursor.includeFile(it, getDocIdForFile(it)) }
        return cursor
    }

    override fun querySearchDocuments(
        rootId: String,
        query: String,
        projection: Array<out String>?,
    ): Cursor {
        val cursor = docCursor(projection)
        val needle = query.trim().lowercase()
        val base = rootDir
        val pending = LinkedList<File>().apply { add(base) }
        var visited = 0
        val maxResults = 200
        while (pending.isNotEmpty() && cursor.count < maxResults && visited < 20_000) {
            val file = pending.removeFirst()
            visited++
            if (file != base && (needle.isEmpty() || file.name.lowercase().contains(needle))) {
                cursor.includeFile(file, getDocIdForFile(file))
            }
            if (file.isDirectory) file.listFiles()?.let { pending.addAll(it) }
        }
        return cursor
    }

    // ------------------------------------------------------------------ open

    override fun openDocument(
        documentId: String,
        mode: String,
        signal: CancellationSignal?,
    ): ParcelFileDescriptor {
        val file = getFileForDocId(documentId)
        if (file.isDirectory) throw FileNotFoundException("Is a directory: $documentId")
        val pfdMode = ParcelFileDescriptor.parseMode(mode)
        val write = (pfdMode and ParcelFileDescriptor.MODE_WRITE_ONLY) != 0 ||
            (pfdMode and ParcelFileDescriptor.MODE_READ_WRITE) != 0
        if (write) {
            val parent = file.parentFile ?: throw FileNotFoundException("No parent: $documentId")
            parent.mkdirs()
            // Editors that save atomically create temp files next to the target and rename
            // them into place, so the parent directory must be writable too.
            ensureWritable(parent, directory = true)
            // Toolchain archives often unpack read-only (0444); make the target writable
            // before handing it out, otherwise editors get EACCES and silently give up.
            ensureWritable(file, directory = false)
        }
        return ParcelFileDescriptor.open(file, pfdMode)
    }

    override fun openDocumentThumbnail(
        documentId: String,
        sizeHint: Point,
        signal: CancellationSignal?,
    ): AssetFileDescriptor {
        val file = getFileForDocId(documentId)
        val pfd = ParcelFileDescriptor.open(file, ParcelFileDescriptor.MODE_READ_ONLY)
        return AssetFileDescriptor(pfd, 0, AssetFileDescriptor.UNKNOWN_LENGTH)
    }

    override fun getDocumentType(documentId: String): String = mimeOf(getFileForDocId(documentId))

    // ------------------------------------------------------------------ mutations

    override fun createDocument(
        parentDocumentId: String,
        mimeType: String,
        displayName: String,
    ): String {
        val parent = getFileForDocId(parentDocumentId)
        if (!parent.isDirectory) throw FileNotFoundException("Not a directory: $parentDocumentId")
        ensureWritable(parent, directory = true)

        val isDir = mimeType == Document.MIME_TYPE_DIR
        val safeName = sanitizeName(displayName, isDir)
        val newFile = buildUniqueFile(parent, safeName, isDir)
        val created = if (isDir) {
            newFile.mkdirs()
        } else {
            newFile.parentFile?.mkdirs()
            newFile.createNewFile()
        }
        if (!created || !newFile.exists()) {
            throw FileNotFoundException("Failed to create document: ${newFile.absolutePath}")
        }
        ensureWritable(newFile, directory = isDir)
        notifyParent(newFile)
        return getDocIdForFile(newFile)
    }

    override fun renameDocument(documentId: String, displayName: String): String {
        val source = getFileForDocId(documentId)
        if (source.canonicalFile == rootDir.canonicalFile) {
            throw SecurityException("Cannot rename the root")
        }
        val safeName = sanitizeName(displayName, source.isDirectory)
        if (safeName == source.name) return documentId
        val target = buildUniqueFile(source.parentFile!!, safeName, source.isDirectory)
        if (!source.renameTo(target)) throw FileNotFoundException("Failed to rename: $documentId")
        notifyParent(target)
        return getDocIdForFile(target)
    }

    override fun deleteDocument(documentId: String) {
        val file = getFileForDocId(documentId)
        if (file.canonicalFile == rootDir.canonicalFile) {
            throw SecurityException("Cannot delete the root")
        }
        val parent = file.parentFile
        parent?.let { ensureWritable(it, directory = true) }
        deleteRecursive(file)
        if (file.exists()) throw FileNotFoundException("Failed to delete: $documentId")
        parent?.let(::notifyParent)
    }

    override fun moveDocument(
        sourceDocumentId: String,
        sourceParentDocumentId: String,
        targetParentDocumentId: String,
    ): String {
        val source = getFileForDocId(sourceDocumentId)
        if (source.canonicalFile == rootDir.canonicalFile) {
            throw SecurityException("Cannot move the root")
        }
        val currentParent = getFileForDocId(sourceParentDocumentId)
        if (currentParent.canonicalFile != source.parentFile?.canonicalFile) {
            throw FileNotFoundException("Source is not a child of $sourceParentDocumentId")
        }
        val targetParent = getFileForDocId(targetParentDocumentId)
        if (!targetParent.isDirectory) {
            throw FileNotFoundException("Not a directory: $targetParentDocumentId")
        }
        if (source.isDirectory &&
            targetParent.canonicalFile.path.startsWith(source.canonicalFile.path + File.separator)
        ) {
            throw FileNotFoundException("Cannot move a directory into itself")
        }
        if (currentParent.canonicalFile == targetParent.canonicalFile) return sourceDocumentId

        ensureWritable(targetParent, directory = true)
        val target = buildUniqueFile(targetParent, source.name, source.isDirectory)

        var moved = source.renameTo(target)
        if (!moved) {
            moved = if (source.isDirectory) {
                runCatching { source.copyRecursively(target, overwrite = false) }.getOrDefault(false)
            } else {
                runCatching { source.copyTo(target, overwrite = false); true }.getOrDefault(false)
            }
            if (moved) {
                if (source.isDirectory) source.deleteRecursively() else source.delete()
            }
        }
        if (!moved || !target.exists()) {
            runCatching { target.deleteRecursively() }
            throw FileNotFoundException("Failed to move $sourceDocumentId to $targetParentDocumentId")
        }
        notifyParent(target)
        notifyParent(source)
        return getDocIdForFile(target)
    }

    override fun copyDocument(sourceDocumentId: String, targetParentDocumentId: String): String {
        val source = getFileForDocId(sourceDocumentId)
        val parent = getFileForDocId(targetParentDocumentId)
        if (!parent.isDirectory) throw FileNotFoundException("Not a directory: $targetParentDocumentId")
        ensureWritable(parent, directory = true)
        if (source.isDirectory &&
            parent.canonicalFile.path.startsWith(source.canonicalFile.path + File.separator)
        ) {
            throw FileNotFoundException("Cannot copy a directory into itself")
        }
        val target = buildUniqueFile(parent, source.name, source.isDirectory)
        val copied = if (source.isDirectory) {
            runCatching { source.copyRecursively(target, overwrite = false) }.getOrDefault(false)
        } else {
            runCatching { source.copyTo(target, overwrite = false); true }.getOrDefault(false)
        }
        if (!copied || !target.exists()) {
            runCatching { target.deleteRecursively() }
            throw FileNotFoundException("Failed to copy $sourceDocumentId to $targetParentDocumentId")
        }
        notifyParent(target)
        return getDocIdForFile(target)
    }

    override fun isChildDocument(parentDocumentId: String, documentId: String): Boolean {
        val parent = getFileForDocId(parentDocumentId).canonicalFile
        val child = getFileForDocId(documentId).canonicalFile
        if (parent == child) return false
        return child.path.startsWith(parent.path + File.separator)
    }

    // ------------------------------------------------------------------ helpers

    private fun docCursor(projection: Array<out String>?): MatrixCursor =
        MatrixCursor(projection ?: DEFAULT_DOC_COLUMNS)

    private fun MatrixCursor.includeFile(file: File, docId: String) {
        val isDir = file.isDirectory
        var flags = Document.FLAG_SUPPORTS_DELETE or
            Document.FLAG_SUPPORTS_RENAME or
            Document.FLAG_SUPPORTS_COPY or
            Document.FLAG_SUPPORTS_MOVE
        if (isDir) {
            flags = flags or Document.FLAG_DIR_SUPPORTS_CREATE
        } else {
            flags = flags or Document.FLAG_SUPPORTS_WRITE
            if (mimeOf(file).startsWith("image/")) {
                flags = flags or Document.FLAG_SUPPORTS_THUMBNAIL
            }
        }
        if (file.canonicalFile == rootDir.canonicalFile) flags = 0
        val row = columnNames.map { col ->
            when (col) {
                Document.COLUMN_DOCUMENT_ID -> docId
                Document.COLUMN_DISPLAY_NAME ->
                    if (file.canonicalFile == rootDir.canonicalFile) ROOT_TITLE else file.name
                Document.COLUMN_MIME_TYPE -> mimeOf(file)
                Document.COLUMN_SIZE -> if (isDir) null else file.length()
                Document.COLUMN_LAST_MODIFIED -> file.lastModified()
                Document.COLUMN_FLAGS -> flags
                Document.COLUMN_SUMMARY -> if (isDir) null else file.absolutePath
                Document.COLUMN_ICON -> null
                else -> null
            }
        }
        addRow(row)
    }

    private fun mimeOf(file: File): String {
        if (file.isDirectory) return Document.MIME_TYPE_DIR
        val ext = file.extension.lowercase()
        if (ext.isEmpty()) return "application/octet-stream"
        EXTRA_MIMES[ext]?.let { return it }
        return MimeTypeMap.getSingleton().getMimeTypeFromExtension(ext)
            ?: "application/octet-stream"
    }

    private fun sanitizeName(name: String, isDir: Boolean): String {
        val trimmed = name.trim()
            .replace('/', '_')
            .replace('\\', '_')
            .replace('\u0000', '_')
        if (trimmed.isNotEmpty()) return trimmed
        return if (isDir) "Untitled folder" else "Untitled"
    }

    /** Never overwrites: `name.ext`, `name (1).ext`, `name (2).ext`, ... */
    private fun buildUniqueFile(parent: File, displayName: String, isDir: Boolean): File {
        var candidate = File(parent, displayName)
        if (!candidate.exists()) return candidate
        val dot = if (isDir) -1 else displayName.lastIndexOf('.')
        val stem = if (dot > 0) displayName.substring(0, dot) else displayName
        val suffix = if (dot > 0) displayName.substring(dot) else ""
        var index = 1
        while (candidate.exists()) {
            candidate = File(parent, "$stem ($index)$suffix")
            index++
        }
        return candidate
    }

    private fun ensureWritable(file: File, directory: Boolean) {
        if (file.canWrite() && (!directory || file.canExecute())) return
        runCatching {
            file.setWritable(true, true)
            file.setReadable(true, true)
            if (directory) file.setExecutable(true, true)
        }
    }

    private fun deleteRecursive(file: File) {
        ensureWritable(file, directory = file.isDirectory)
        if (!file.deleteRecursively()) {
            file.walkTopDown().forEach { ensureWritable(it, directory = it.isDirectory) }
            file.deleteRecursively()
        }
    }
}
