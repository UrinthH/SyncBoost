package com.syncboost.app

import android.content.Context
import android.content.Intent
import android.net.Uri
import android.os.Build
import android.provider.DocumentsContract
import androidx.documentfile.provider.DocumentFile
import java.io.File
import kotlin.math.min

/**
 * Reads and edits a game's own settings files (for example PUBG Mobile's UserCustom.ini and
 * Active.sav). Android only lets an app into another app's data folder through the system
 * folder picker, so the user grants that once; this works on Android 11 and 12, and on older
 * versions. Android 13 and newer block it.
 *
 * Every write is preceded by a backup copy kept inside SyncBoost, so changes can be undone.
 */
object GameFiles {

    data class Entry(val label: String, val doc: DocumentFile, val size: Long)

    private class Node(val dir: DocumentFile, val path: String, val depth: Int)

    private val EXTENSIONS = setOf("ini", "sav", "json", "txt", "cfg")
    private val SKIP = setOf("Logs", "Crashes", "webcache")
    private val SAVED_PATH = listOf("files", "UE4Game", "ShadowTrackerExtra", "ShadowTrackerExtra", "Saved")
    private const val PREFS = "syncboost"
    private const val MAX_FILES = 120
    private const val MAX_VISITED = 400

    /** Android 13+ no longer lets any app pick another app's data folder. */
    fun supported(): Boolean = Build.VERSION.SDK_INT < Build.VERSION_CODES.TIRAMISU

    fun pickerIntent(pkg: String): Intent {
        val intent = Intent(Intent.ACTION_OPEN_DOCUMENT_TREE)
        val start = Uri.parse(
            "content://com.android.externalstorage.documents/document/primary%3AAndroid%2Fdata%2F$pkg"
        )
        intent.putExtra(DocumentsContract.EXTRA_INITIAL_URI, start)
        intent.addFlags(
            Intent.FLAG_GRANT_READ_URI_PERMISSION or Intent.FLAG_GRANT_WRITE_URI_PERMISSION or
                Intent.FLAG_GRANT_PERSISTABLE_URI_PERMISSION or Intent.FLAG_GRANT_PREFIX_URI_PERMISSION
        )
        return intent
    }

    fun saveTree(context: Context, pkg: String, uri: Uri) {
        try {
            context.contentResolver.takePersistableUriPermission(
                uri, Intent.FLAG_GRANT_READ_URI_PERMISSION or Intent.FLAG_GRANT_WRITE_URI_PERMISSION
            )
        } catch (e: Exception) {
            // Some pickers don't offer a persistable grant; it still works for this session.
        }
        context.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
            .edit().putString("tree_$pkg", uri.toString()).apply()
    }

    fun root(context: Context, pkg: String): DocumentFile? {
        val saved = context.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
            .getString("tree_$pkg", null) ?: return null
        return DocumentFile.fromTreeUri(context, Uri.parse(saved))
    }

    /** Blocking. Finds the game's "Saved" folder inside the folder the user granted. */
    fun findSaved(root: DocumentFile): DocumentFile? {
        var current: DocumentFile? = root
        for (name in SAVED_PATH) {
            current = current?.findFile(name)
            if (current == null) break
        }
        if (current != null) return current

        // The user may have picked a different level, so look for a folder called "Saved".
        if (root.name == "Saved") return root
        val queue = ArrayDeque<DocumentFile>()
        queue.add(root)
        var visited = 0
        while (queue.isNotEmpty() && visited < MAX_VISITED) {
            val dir = queue.removeFirst()
            for (child in dir.listFiles()) {
                visited++
                if (!child.isDirectory) continue
                if (child.name == "Saved") return child
                queue.add(child)
            }
        }
        return null
    }

    /** Blocking. Lists the settings and save files under "Saved". */
    fun scan(saved: DocumentFile): List<Entry> {
        val out = ArrayList<Entry>()
        val queue = ArrayDeque<Node>()
        queue.add(Node(saved, "", 0))
        while (queue.isNotEmpty() && out.size < MAX_FILES) {
            val node = queue.removeFirst()
            for (child in node.dir.listFiles()) {
                val name = child.name ?: continue
                if (child.isDirectory) {
                    if (node.depth < 3 && name !in SKIP) {
                        queue.add(Node(child, node.path + name + "/", node.depth + 1))
                    }
                } else if (name.substringAfterLast('.', "").lowercase() in EXTENSIONS) {
                    out.add(Entry(node.path + name, child, child.length()))
                }
            }
        }
        return out.sortedBy { it.label.lowercase() }
    }

    fun read(context: Context, entry: Entry): ByteArray? = try {
        context.contentResolver.openInputStream(entry.doc.uri)?.use { it.readBytes() }
    } catch (e: Exception) {
        null
    }

    fun write(context: Context, entry: Entry, data: ByteArray): Boolean = try {
        context.contentResolver.openOutputStream(entry.doc.uri, "wt")?.use { it.write(data) } != null
    } catch (e: Exception) {
        false
    }

    // ---- Backups ---------------------------------------------------------------------

    private fun backupDir(context: Context, pkg: String) =
        File(context.filesDir, "backups/$pkg").apply { mkdirs() }

    private fun safeName(entry: Entry) = entry.label.replace('/', '_')

    fun backup(context: Context, pkg: String, entry: Entry): Boolean {
        val bytes = read(context, entry) ?: return false
        return try {
            File(backupDir(context, pkg), "${safeName(entry)}.${System.currentTimeMillis()}.bak")
                .writeBytes(bytes)
            true
        } catch (e: Exception) {
            false
        }
    }

    fun latestBackup(context: Context, pkg: String, entry: Entry): File? {
        val prefix = safeName(entry) + "."
        return backupDir(context, pkg).listFiles { f -> f.name.startsWith(prefix) && f.name.endsWith(".bak") }
            ?.maxByOrNull { it.lastModified() }
    }

    // ---- Byte helpers ----------------------------------------------------------------

    /** True for files that are mostly not text (like Active.sav), so they are shown read-only. */
    fun looksBinary(data: ByteArray): Boolean {
        val n = min(data.size, 4000)
        if (n == 0) return false
        var odd = 0
        for (i in 0 until n) {
            val v = data[i].toInt() and 0xFF
            if (v < 9 || v in 14..31) odd++
        }
        return odd * 50 > n
    }

    /** Shows bytes as text, with a dot in place of anything that isn't printable. */
    fun printable(data: ByteArray): String {
        val sb = StringBuilder(data.size)
        for (b in data) {
            val v = b.toInt() and 0xFF
            sb.append(if (v == 10 || v == 13 || v == 9 || v in 32..126) v.toChar() else '·')
        }
        return sb.toString()
    }

    fun parseHex(text: String): ByteArray? {
        val clean = text.filter { !it.isWhitespace() }.removePrefix("0x")
        if (clean.isEmpty() || clean.length % 2 != 0) return null
        val out = ByteArray(clean.length / 2)
        for (i in out.indices) {
            val value = clean.substring(i * 2, i * 2 + 2).toIntOrNull(16) ?: return null
            out[i] = value.toByte()
        }
        return out
    }

    /** Replaces every occurrence of [find] with [replacement] (same length). Returns the count. */
    fun replaceBytes(data: ByteArray, find: ByteArray, replacement: ByteArray): Int {
        if (find.isEmpty() || find.size != replacement.size) return 0
        var count = 0
        var i = 0
        while (i <= data.size - find.size) {
            var match = true
            for (j in find.indices) {
                if (data[i + j] != find[j]) {
                    match = false
                    break
                }
            }
            if (match) {
                for (j in replacement.indices) data[i + j] = replacement[j]
                i += find.size
                count++
            } else {
                i++
            }
        }
        return count
    }
}
