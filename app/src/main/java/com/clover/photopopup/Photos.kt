package com.clover.photopopup

import android.content.Context
import android.net.Uri
import android.provider.DocumentsContract
import android.provider.DocumentsContract.Document

class Photo(val uri: Uri, val key: String)

object Photos {
    fun list(ctx: Context, tree: Uri, withSub: Boolean): List<Photo> {
        val out = ArrayList<Photo>()
        val rootId = DocumentsContract.getTreeDocumentId(tree)
        walk(ctx, tree, rootId, withSub, 0, out)
        out.sortWith(Comparator { a, b -> a.key.compareTo(b.key, ignoreCase = true) })
        return out
    }

    private fun walk(
        ctx: Context,
        tree: Uri,
        docId: String,
        withSub: Boolean,
        depth: Int,
        out: ArrayList<Photo>
    ) {
        val children = DocumentsContract.buildChildDocumentsUriUsingTree(tree, docId)
        val proj = arrayOf(
            Document.COLUMN_DOCUMENT_ID,
            Document.COLUMN_DISPLAY_NAME,
            Document.COLUMN_MIME_TYPE
        )
        val dirs = ArrayList<String>()
        val cursor = ctx.contentResolver.query(children, proj, null, null, null)
        if (cursor != null) {
            cursor.use { c ->
                while (c.moveToNext()) {
                    val id = c.getString(0) ?: continue
                    val name = c.getString(1) ?: ""
                    val mime = c.getString(2) ?: ""
                    if (mime == Document.MIME_TYPE_DIR) {
                        dirs.add(id)
                    } else if (mime.startsWith("image/") && !name.startsWith(".")) {
                        out.add(Photo(DocumentsContract.buildDocumentUriUsingTree(tree, id), id))
                    }
                }
            }
        }
        if (withSub && depth < 6) {
            for (d in dirs) {
                walk(ctx, tree, d, withSub, depth + 1, out)
            }
        }
    }
}
