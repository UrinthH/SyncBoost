package com.syncboost.app

import android.content.ActivityNotFoundException
import android.content.Context
import android.os.Bundle
import android.text.method.KeyListener
import android.view.View
import android.view.ViewGroup
import android.widget.ArrayAdapter
import android.widget.CheckBox
import android.widget.EditText
import android.widget.LinearLayout
import android.widget.ListView
import android.widget.TextView
import android.widget.Toast
import androidx.activity.result.contract.ActivityResultContracts
import androidx.appcompat.app.AppCompatActivity
import androidx.core.view.ViewCompat
import androidx.core.view.WindowInsetsCompat
import androidx.documentfile.provider.DocumentFile
import com.google.android.material.button.MaterialButton
import com.google.android.material.dialog.MaterialAlertDialogBuilder
import java.util.concurrent.Executors
import kotlin.math.max

/**
 * Lets the user look at and change a game's own settings files (UserCustom.ini, Active.sav ...).
 * Every change is backed up first and can be restored.
 */
class ConfigActivity : AppCompatActivity() {

    private val executor = Executors.newSingleThreadExecutor()
    private val prefs by lazy { getSharedPreferences(BoostFlow.PREFS, Context.MODE_PRIVATE) }
    private val latin1 = Charsets.ISO_8859_1

    private lateinit var pkg: String
    private lateinit var label: String
    private lateinit var state: TextView
    private lateinit var fileTitle: TextView
    private lateinit var editor: EditText
    private lateinit var list: ListView
    private lateinit var btnConnect: MaterialButton
    private lateinit var btnSave: MaterialButton
    private lateinit var btnReplace: MaterialButton
    private lateinit var btnBackup: MaterialButton
    private lateinit var btnRestore: MaterialButton
    private var textKeys: KeyListener? = null

    private var entries: List<GameFiles.Entry> = emptyList()
    private var current: GameFiles.Entry? = null
    private var currentBytes: ByteArray? = null
    private var binary = false

    private val picker = registerForActivityResult(ActivityResultContracts.StartActivityForResult()) { result ->
        val uri = result.data?.data
        if (uri != null) {
            GameFiles.saveTree(this, pkg, uri)
            reload()
        }
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setContentView(R.layout.activity_config)
        Fullscreen.enter(this)

        pkg = intent.getStringExtra(EXTRA_PKG) ?: run { finish(); return }
        label = intent.getStringExtra(EXTRA_LABEL) ?: pkg

        state = findViewById(R.id.cfgState)
        fileTitle = findViewById(R.id.cfgFile)
        editor = findViewById(R.id.cfgEditor)
        list = findViewById(R.id.cfgList)
        btnConnect = findViewById(R.id.cfgConnect)
        btnSave = findViewById(R.id.cfgSave)
        btnReplace = findViewById(R.id.cfgReplace)
        btnBackup = findViewById(R.id.cfgBackup)
        btnRestore = findViewById(R.id.cfgRestore)
        textKeys = editor.keyListener
        findViewById<TextView>(R.id.cfgTitle).text = "$label · game files"

        val base = (8 * resources.displayMetrics.density).toInt()
        val content = findViewById<View>(R.id.cfgContent)
        ViewCompat.setOnApplyWindowInsetsListener(findViewById(R.id.cfgRoot)) { _, insets ->
            val bars = insets.getInsets(
                WindowInsetsCompat.Type.systemBars() or WindowInsetsCompat.Type.displayCutout()
            )
            content.setPadding(
                max(base, bars.left), max(base, bars.top), max(base, bars.right), max(base, bars.bottom)
            )
            insets
        }

        findViewById<View>(R.id.cfgBack).setOnClickListener { finish() }
        btnConnect.setOnClickListener { connect() }
        btnSave.setOnClickListener { save() }
        btnReplace.setOnClickListener { askReplace() }
        btnBackup.setOnClickListener { backupAll() }
        btnRestore.setOnClickListener { restore() }
        list.setOnItemClickListener { _, _, position, _ -> entries.getOrNull(position)?.let { open(it) } }

        setFileButtons(false)
        warnOnce()
        reload()
    }

    override fun onWindowFocusChanged(hasFocus: Boolean) {
        super.onWindowFocusChanged(hasFocus)
        if (hasFocus) Fullscreen.hideBars(this)
    }

    override fun onDestroy() {
        executor.shutdownNow()
        super.onDestroy()
    }

    private fun gone() = isFinishing || isDestroyed

    private fun warnOnce() {
        if (prefs.getBoolean("cfg_warned", false)) return
        MaterialAlertDialogBuilder(this)
            .setTitle("Before you edit")
            .setMessage(
                "Changing a game's files is not supported by the game's makers and can get an " +
                    "account restricted. SyncBoost backs up every file before it writes to it, so " +
                    "you can always restore. Only edit settings files, never game data.\n\n" +
                    "The game can also reset changed values the next time it starts."
            )
            .setPositiveButton("I understand") { _, _ -> prefs.edit().putBoolean("cfg_warned", true).apply() }
            .setNegativeButton("Leave") { _, _ -> finish() }
            .setCancelable(false)
            .show()
    }

    // ---- Connecting and listing ------------------------------------------------------

    private fun connect() {
        try {
            picker.launch(GameFiles.pickerIntent(pkg))
        } catch (e: ActivityNotFoundException) {
            toast("This phone has no folder picker.")
        }
    }

    private fun reload() {
        entries = emptyList()
        list.adapter = null
        clearEditor()

        if (!GameFiles.supported()) {
            state.text = "Android 13 and newer stop apps from opening other apps' data folders, " +
                "so this can't work on this phone."
            btnConnect.isEnabled = false
            return
        }
        val root = GameFiles.root(this, pkg)
        if (root == null) {
            state.text = "Not connected. Tap the button, open Android > data > $pkg, " +
                "then choose \"Use this folder\"."
            return
        }
        state.text = "Looking for files…"
        executor.execute {
            val saved = GameFiles.findSaved(root)
            val found = if (saved != null) GameFiles.scan(saved) else emptyList()
            runOnUiThread {
                if (gone()) return@runOnUiThread
                showEntries(saved, found)
            }
        }
    }

    private fun showEntries(saved: DocumentFile?, found: List<GameFiles.Entry>) {
        entries = found
        state.text = when {
            saved == null -> "Connected, but the game's settings folder wasn't found. " +
                "Open the game once, then try again."
            found.isEmpty() -> "Connected, but no settings files were found."
            else -> "${found.size} files found"
        }
        val names = found.map { "${it.label}\n${it.size} bytes" }
        list.adapter = object : ArrayAdapter<String>(
            this, android.R.layout.simple_list_item_1, names
        ) {
            override fun getView(position: Int, convertView: View?, parent: ViewGroup): View {
                val row = super.getView(position, convertView, parent) as TextView
                row.textSize = 10f
                row.setTextColor(Palette.TEXT)
                row.setPadding(0, 10, 0, 10)
                return row
            }
        }
    }

    // ---- Viewing and editing ---------------------------------------------------------

    private fun clearEditor() {
        current = null
        currentBytes = null
        fileTitle.text = "No file selected"
        editor.keyListener = textKeys
        editor.setText("")
        setFileButtons(false)
    }

    private fun setFileButtons(on: Boolean) {
        btnSave.isEnabled = on && !binary
        btnReplace.isEnabled = on
        btnRestore.isEnabled = on
    }

    private fun open(entry: GameFiles.Entry) {
        fileTitle.text = entry.label
        executor.execute {
            val bytes = GameFiles.read(this, entry)
            runOnUiThread {
                if (gone()) return@runOnUiThread
                if (bytes == null) {
                    toast("Couldn't read that file.")
                    return@runOnUiThread
                }
                current = entry
                currentBytes = bytes
                binary = GameFiles.looksBinary(bytes)
                if (binary) {
                    editor.keyListener = null // view only
                    editor.setText(GameFiles.printable(bytes).take(MAX_SHOWN))
                    fileTitle.text = "${entry.label}  (binary, view only. Use Find & replace)"
                } else {
                    editor.keyListener = textKeys
                    editor.setText(String(bytes, latin1).take(MAX_SHOWN))
                }
                setFileButtons(true)
            }
        }
    }

    private fun save() {
        val entry = current ?: return
        if (binary) return
        val data = editor.text.toString().toByteArray(latin1)
        executor.execute {
            val backedUp = GameFiles.backup(this, pkg, entry)
            val ok = backedUp && GameFiles.write(this, entry, data)
            runOnUiThread {
                if (gone()) return@runOnUiThread
                if (ok) currentBytes = data
                toast(if (ok) "Saved. A backup was kept." else "Couldn't save. Nothing was changed.")
            }
        }
    }

    private fun askReplace() {
        val entry = current ?: return
        val d = resources.displayMetrics.density
        val box = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding((20 * d).toInt(), (8 * d).toInt(), (20 * d).toInt(), 0)
        }
        val find = EditText(this).apply { hint = "Find"; setSingleLine() }
        val repl = EditText(this).apply { hint = "Replace with"; setSingleLine() }
        val hex = CheckBox(this).apply { text = "These are hex bytes (like 0A 00 00 00)" }
        box.addView(find)
        box.addView(repl)
        box.addView(hex)

        val note = "For binary files and hex, both sides must be the same length."
        MaterialAlertDialogBuilder(this)
            .setTitle("Find & replace")
            .setMessage(note)
            .setView(box)
            .setPositiveButton("Replace") { _, _ ->
                doReplace(entry, find.text.toString(), repl.text.toString(), hex.isChecked)
            }
            .setNegativeButton("Cancel", null)
            .show()
    }

    private fun doReplace(entry: GameFiles.Entry, findText: String, replText: String, asHex: Boolean) {
        if (findText.isEmpty()) return
        val findBytes = if (asHex) GameFiles.parseHex(findText) else findText.toByteArray(latin1)
        val replBytes = if (asHex) GameFiles.parseHex(replText) else replText.toByteArray(latin1)
        if (findBytes == null || replBytes == null) {
            toast("That isn't valid hex.")
            return
        }
        val sameLength = findBytes.size == replBytes.size

        if (!binary && !asHex) {
            // Plain text file: replace in the editor, then the user presses Save.
            val text = editor.text.toString()
            if (!text.contains(findText)) {
                toast("Not found.")
                return
            }
            editor.setText(text.replace(findText, replText))
            toast("Replaced in the editor. Press Save to keep it.")
            return
        }
        if (!sameLength) {
            toast("Both sides must be the same length.")
            return
        }

        val source = if (binary) currentBytes else editor.text.toString().toByteArray(latin1)
        val data = source?.copyOf() ?: return
        val count = GameFiles.replaceBytes(data, findBytes, replBytes)
        if (count == 0) {
            toast("Not found.")
            return
        }
        if (!binary) {
            editor.setText(String(data, latin1))
            toast("Replaced $count in the editor. Press Save to keep it.")
            return
        }
        executor.execute {
            val ok = GameFiles.backup(this, pkg, entry) && GameFiles.write(this, entry, data)
            runOnUiThread {
                if (gone()) return@runOnUiThread
                if (ok) {
                    currentBytes = data
                    editor.setText(GameFiles.printable(data).take(MAX_SHOWN))
                }
                toast(if (ok) "Replaced $count. A backup was kept." else "Couldn't write. Nothing was changed.")
            }
        }
    }

    // ---- Backups ---------------------------------------------------------------------

    private fun backupAll() {
        val all = entries
        if (all.isEmpty()) {
            toast("Nothing to back up yet.")
            return
        }
        executor.execute {
            val done = all.count { GameFiles.backup(this, pkg, it) }
            runOnUiThread {
                if (!gone()) toast("Backed up $done of ${all.size} files.")
            }
        }
    }

    private fun restore() {
        val entry = current ?: return
        val backup = GameFiles.latestBackup(this, pkg, entry)
        if (backup == null) {
            toast("No backup of this file yet.")
            return
        }
        MaterialAlertDialogBuilder(this)
            .setTitle("Restore ${entry.label}?")
            .setMessage("This puts back the most recent backup and replaces the current file.")
            .setPositiveButton("Restore") { _, _ ->
                executor.execute {
                    val ok = GameFiles.write(this, entry, backup.readBytes())
                    runOnUiThread {
                        if (gone()) return@runOnUiThread
                        toast(if (ok) "Restored." else "Couldn't restore.")
                        if (ok) open(entry)
                    }
                }
            }
            .setNegativeButton("Cancel", null)
            .show()
    }

    private fun toast(text: String) = Toast.makeText(this, text, Toast.LENGTH_SHORT).show()

    companion object {
        const val EXTRA_PKG = "pkg"
        const val EXTRA_LABEL = "label"
        private const val MAX_SHOWN = 300_000
    }
}
