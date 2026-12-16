package com.car.dockbar.util

import android.content.ContentResolver
import android.content.Context
import android.net.Uri
import android.os.Environment
import android.provider.DocumentsContract
import java.io.IOException
import java.io.OutputStream

/**
 * 把导出内容写入用户在系统文件选择器中选中的目录。
 *
 * Downloads 集合根目录的 createDocument 会先留下 0 字节文件，再把它登记成已完成下载，
 * 并阻塞等待媒体扫描（最多约 1 分钟）。子目录的文档 id 以 raw: 开头，不登记下载。
 * 根目录使用 raw: 绝对路径作为父文档，只创建真实文件。
 */
internal object DocumentTreeWriter {
    private const val DOWNLOADS_AUTHORITY = "com.android.providers.downloads.documents"

    fun write(
        context: Context,
        treeUri: Uri,
        displayName: String,
        mimeType: String,
        body: (OutputStream) -> Unit,
    ) {
        val resolver = context.contentResolver
        val treeDocId = DocumentsContract.getTreeDocumentId(treeUri)
        val downloadsRoot = isDownloadsCollectionRoot(treeUri, treeDocId)
        Logx.d("导出写入：${treeUri.authority}，raw=${treeDocId.startsWith("raw:")}，Downloads 根目录=$downloadsRoot")
        val document = create(resolver, treeUri, treeDocId, downloadsRoot, displayName, mimeType)
        val output = resolver.openOutputStream(document, "w") ?: throw IOException("系统未提供文档写入流")
        output.use(body)
    }

    private fun create(
        resolver: ContentResolver,
        treeUri: Uri,
        treeDocId: String,
        downloadsRoot: Boolean,
        displayName: String,
        mimeType: String,
    ): Uri {
        if (downloadsRoot) {
            try {
                return createChild(resolver, treeUri, rawDownloadDirectoryId(), displayName, mimeType)
            } catch (error: Exception) {
                Logx.w("Downloads 根目录按真实路径创建失败（${error.javaClass.simpleName}）")
            }
        }
        return createChild(resolver, treeUri, treeDocId, displayName, mimeType)
    }

    private fun createChild(
        resolver: ContentResolver,
        treeUri: Uri,
        parentDocId: String,
        displayName: String,
        mimeType: String,
    ): Uri {
        val parent = DocumentsContract.buildDocumentUriUsingTree(treeUri, parentDocId)
        return DocumentsContract.createDocument(resolver, parent, mimeType, displayName)
            ?: throw IOException("系统未创建文件")
    }

    private fun isDownloadsCollectionRoot(uri: Uri, docId: String): Boolean {
        return uri.authority == DOWNLOADS_AUTHORITY && !docId.startsWith("raw:")
    }

    private fun rawDownloadDirectoryId(): String {
        val path = Environment.getExternalStoragePublicDirectory(Environment.DIRECTORY_DOWNLOADS).absolutePath
        return "raw:$path"
    }
}
