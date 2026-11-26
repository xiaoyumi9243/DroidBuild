package com.xiaoyumi.droidbuild.ui

import android.content.Context
import android.content.Intent
import android.net.Uri
import android.provider.DocumentsContract
import java.io.File

/** Intent for ACTION_OPEN_DOCUMENT, starting inside this app's own documents provider. */
fun openDocumentIntent(mimeTypes: Array<String>): Intent {
    val initial = DocumentsContract.buildDocumentUri(
        "com.xiaoyumi.droidbuild.files", "root"
    )
    return Intent(Intent.ACTION_OPEN_DOCUMENT).apply {
        addCategory(Intent.CATEGORY_OPENABLE)
        type = mimeTypes.firstOrNull() ?: "*/*"
        putExtra(Intent.EXTRA_MIME_TYPES, mimeTypes)
        putExtra(DocumentsContract.EXTRA_INITIAL_URI, initial)
    }
}

/** Intent for selecting an output folder. */
fun openTreeIntent(): Intent = Intent(Intent.ACTION_OPEN_DOCUMENT_TREE).apply {
    addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION or Intent.FLAG_GRANT_WRITE_URI_PERMISSION)
}

/** Copies a picked content URI into [target], returning the local file. */
fun copyUriToFile(context: Context, uri: Uri, target: File): File {
    target.parentFile?.mkdirs()
    context.contentResolver.openInputStream(uri)?.use { input ->
        target.outputStream().use { output -> input.copyTo(output, 64 * 1024) }
    } ?: throw IllegalStateException("无法读取所选文件")
    return target
}

/**
 * ACTION_VIEW hand-off with a read grant, so the system chooser lists every installed app that
 * can locate/open this kind of file (file managers, archivists, the package installer...).
 */
fun viewFileIntent(context: Context, uri: Uri, fallbackMime: String): Intent {
    val mime = context.contentResolver.getType(uri) ?: fallbackMime
    val intent = Intent(Intent.ACTION_VIEW).apply {
        setDataAndType(uri, mime)
        addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
        addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        clipData = android.content.ClipData.newRawUri("APK", uri)
    }
    return Intent.createChooser(intent, null).apply {
        addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
    }
}
