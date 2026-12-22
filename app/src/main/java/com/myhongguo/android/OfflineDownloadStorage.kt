// SPDX-License-Identifier: GPL-3.0-only
package com.myhongguo.android

import android.content.Intent
import android.net.Uri
import android.os.SystemClock
import android.provider.DocumentsContract
import androidx.core.net.toUri
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.runInterruptible
import kotlinx.coroutines.withContext
import java.io.File
import java.io.FileNotFoundException
import java.io.IOException
import java.nio.file.Files
import java.nio.file.StandardCopyOption

// SPDX-License-Identifier: GPL-3.0-only

    internal fun OfflineDownloadManager.folderName(tree: Uri): String {
        val document = OfflineDownloadManager.treeDocument(tree)
        val columns = arrayOf(DocumentsContract.Document.COLUMN_DISPLAY_NAME, DocumentsContract.Document.COLUMN_FLAGS)
        return resolver.query(document, columns, null, null, null)?.use { cursor ->
            if (!cursor.moveToFirst() || (cursor.getInt(1) and DocumentsContract.Document.FLAG_DIR_SUPPORTS_CREATE) == 0) {
                throw IOException("目录不支持创建文件。")
            }
            cursor.getString(0)?.takeIf(String::isNotBlank) ?: "已选目录"
        } ?: throw IOException("无法读取下载目录。")
    }
    internal fun OfflineDownloadManager.grantedTreeAccess(uri: Uri): Int {
        val grant = resolver.persistedUriPermissions.firstOrNull { it.uri == uri } ?: return 0
        val read = if (grant.isReadPermission) Intent.FLAG_GRANT_READ_URI_PERMISSION else 0
        val write = if (grant.isWritePermission) Intent.FLAG_GRANT_WRITE_URI_PERMISSION else 0
        return read or write
    }
    internal suspend fun OfflineDownloadManager.publish(
        record: OfflineDownload,
        output: File,
        onCopyProgress: (Long, Long) -> Unit,
    ): String {
        if (record.sharedDownloads) {
            return sharedStorage.publish(
                record,
                output,
                { path -> onStateThread { trackFile(record, path) } },
                { file, uri -> copyToDocument(file, uri, onCopyProgress) },
            )
        }
        val tree = record.directoryUri?.let(Uri::parse)
        if (tree == null) {
            val targetDir = if (record.subDirectory.isNotEmpty()) {
                File(storageRoot, record.subDirectory).apply { mkdirs() }
            } else storageRoot
            val destination = uniquePrivateDestination(targetDir, record)
            Files.move(output.toPath(), destination.toPath(), StandardCopyOption.ATOMIC_MOVE, StandardCopyOption.REPLACE_EXISTING)
            return destination.absolutePath
        }
        val rootFolder = OfflineDownloadManager.treeDocument(tree)
        val folder = if (record.subDirectory.isNotEmpty()) {
            findOrCreateSafSubdirectory(tree, rootFolder, record.subDirectory) ?: rootFolder
        } else rootFolder
        val targetName = if (folder == rootFolder && record.subDirectory.isNotEmpty()) {
            "${record.subDirectory}-${record.fileName}"
        } else record.fileName

        val temporary = createDocument(record, folder, "._${record.id}.${record.format.extension}")
        copyToDocument(output, temporary, onCopyProgress)
        val final = runCatching { DocumentsContract.renameDocument(resolver, temporary, targetName) }.getOrNull()
        if (final != null) {
            withContext(stateDispatcher) { trackFile(record, final.toString()) }
            return final.toString()
        }
        withContext(stateDispatcher) { removeFile(record, temporary.toString()) }
        val direct = createDocument(record, folder, targetName)
        copyToDocument(output, direct, onCopyProgress)
        return direct.toString()
    }
    internal fun OfflineDownloadManager.uniquePrivateDestination(folder: File, record: OfflineDownload): File {
        val ext = ".${record.format.extension}"
        val stem = record.fileName.removeSuffix(ext)
        val base = File(folder, record.fileName)
        if (!base.exists()) return base
        for (i in 1..99) {
            val candidate = File(folder, "$stem ($i)$ext")
            if (!candidate.exists()) return candidate
        }
        return File(folder, "$stem-${record.id.take(8)}$ext")
    }
    internal fun OfflineDownloadManager.findOrCreateSafSubdirectory(tree: Uri, rootFolder: Uri, subName: String): Uri? = runCatching {
        val children = DocumentsContract.buildChildDocumentsUriUsingTree(tree, DocumentsContract.getTreeDocumentId(tree))
        val cols = arrayOf(
            DocumentsContract.Document.COLUMN_DOCUMENT_ID,
            DocumentsContract.Document.COLUMN_DISPLAY_NAME,
            DocumentsContract.Document.COLUMN_MIME_TYPE,
        )
        resolver.query(children, cols, null, null, null)?.use { cursor ->
            while (cursor.moveToNext()) {
                if (cursor.getString(1) == subName && cursor.getString(2) == DocumentsContract.Document.MIME_TYPE_DIR) {
                    return@runCatching DocumentsContract.buildDocumentUriUsingTree(tree, cursor.getString(0))
                }
            }
        }
        DocumentsContract.createDocument(resolver, rootFolder, DocumentsContract.Document.MIME_TYPE_DIR, subName)
    }.getOrNull()
    internal suspend fun OfflineDownloadManager.createDocument(record: OfflineDownload, folder: Uri, name: String): Uri {
        val result = DocumentsContract.createDocument(resolver, folder, record.format.mimeType, name)
            ?: throw DownloadFailure("无法在所选目录创建文件。")
        withContext(stateDispatcher) { trackFile(record, result.toString()) }
        return result
    }
    internal suspend fun OfflineDownloadManager.copyToDocument(output: File, uri: Uri, onProgress: (Long, Long) -> Unit = { _, _ -> }) {
        val context = currentCoroutineContext()
        val total = output.length().coerceAtLeast(1L)
        runInterruptible(Dispatchers.IO) {
            var copied = 0L
            var lastEmit = 0L
            (resolver.openOutputStream(uri, "wt") ?: throw DownloadFailure("无法写入所选下载目录。"))
                .use { destination ->
                    output.inputStream().use { source ->
                        val bytes = ByteArray(64 * 1024)
                        while (true) {
                            context.ensureActive()
                            val read = source.read(bytes)
                            if (read < 0) break
                            destination.write(bytes, 0, read)
                            copied += read
                            val now = SystemClock.elapsedRealtime()
                            if (now - lastEmit >= OfflineDownloadManager.PROGRESS_THROTTLE_MS) {
                                lastEmit = now
                                onProgress(copied, total)
                            }
                        }
                    }
                }
            onProgress(total, total)
            resolver.openAssetFileDescriptor(uri, "r")?.use { file ->
                if (file.length >= 0 && file.length != output.length()) throw DownloadFailure("保存的文件不完整，请重试。")
            } ?: throw DownloadFailure("无法读取保存的文件。")
        }
    }
    internal fun OfflineDownloadManager.cleanInterrupted(record: OfflineDownload) {
        record.path?.let { removeFile(record, it) }
        if (record.sharedDownloads) {
            sharedStorage.cleanInterrupted(record)
        } else if (record.directoryUri == null) {
            val target = if (record.subDirectory.isNotEmpty()) File(File(storageRoot, record.subDirectory), record.fileName)
            else File(storageRoot, record.fileName)
            if (target.exists()) removeFile(record, target.absolutePath)
        }
        removePending(record)
    }
    internal fun OfflineDownloadManager.removePending(record: OfflineDownload) = record.pendingPaths.forEach { removeFile(record, it) }
    internal fun OfflineDownloadManager.removeFile(record: OfflineDownload, path: String) {
        if (record.sharedDownloads) {
            sharedStorage.remove(record, path)
        } else if (OfflineDownloadManager.isContentPath(path)) {
            val uri = path.toUri()
            try {
                if (!DocumentsContract.deleteDocument(resolver, uri)) {
                    val exists = resolver.query(uri, arrayOf(DocumentsContract.Document.COLUMN_DOCUMENT_ID), null, null, null)
                        ?.use { it.moveToFirst() } ?: false
                    if (exists) throw IOException("无法删除文件。")
                }
            } catch (_: FileNotFoundException) {
                // 文件已经不在了：删除是幂等操作，这里按成功处理，不再是"吞异常"。
            }
        } else {
            val file = File(path).canonicalFile
            if (!isOwnedPrivateFile(file)) throw IOException("下载路径无效。")
            Files.deleteIfExists(file.toPath())
            val parent = file.parentFile
            if (parent != null && parent != storageRoot.canonicalFile && parent.list()?.isEmpty() == true) {
                runCatching { parent.delete() }
            }
        }
    }
    internal fun OfflineDownloadManager.releaseUnusedFolder(old: String?) {
        if (old == null || settings.value.directoryUri == old || downloads.value.any { it.directoryUri == old }) return
        runCatching { resolver.releasePersistableUriPermission(old.toUri(), OfflineDownloadManager.TREE_ACCESS) }
    }
    /** A provider may change the document URI on rename just before an interrupted index write. */
    internal fun OfflineDownloadManager.removeInterruptedDocuments(tree: Uri, row: OfflineDownload) {
        val documentId = DocumentsContract.getTreeDocumentId(tree)
        val children = DocumentsContract.buildChildDocumentsUriUsingTree(tree, documentId)
        val columns =
            arrayOf(DocumentsContract.Document.COLUMN_DOCUMENT_ID, DocumentsContract.Document.COLUMN_DISPLAY_NAME)
        val tempName = "._${row.id}.${row.format.extension}"
        val interrupted = resolver.query(children, columns, null, null, null)?.use { cursor ->
            buildList {
                while (cursor.moveToNext()) {
                    val name = cursor.getString(1)
                    if (name == row.fileName || name == tempName) {
                        add(DocumentsContract.buildDocumentUriUsingTree(tree, cursor.getString(0)).toString())
                    }
                }
            }
        }.orEmpty()
        interrupted.forEach { removeFile(row, it) }
    }
