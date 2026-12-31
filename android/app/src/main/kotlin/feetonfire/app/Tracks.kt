package feetonfire.app

import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.media.MediaDataSource
import feetonfire.chart.Zip
import feetonfire.dance.*
import java.io.File
import java.io.InputStream
import java.security.MessageDigest

class Music(private val bytes: ByteArray) : MediaDataSource() {
    override fun getSize() = bytes.size.toLong()
    override fun readAt(position: Long, buffer: ByteArray, offset: Int, size: Int): Int {
        if (position !in 0 until getSize()) return -1
        val n = minOf(size, bytes.size - position.toInt())
        bytes.copyInto(buffer, offset, position.toInt(), position.toInt() + n)
        return n
    }
    override fun close() {}
}

data class Track(val id: String, val pack: String, val song: Song, val audio: () -> ByteArray, val image: () -> ByteArray?) {
    fun art(): Bitmap? = runCatching {
        val bytes = image() ?: return null
        val options = BitmapFactory.Options().apply { inJustDecodeBounds = true }
        BitmapFactory.decodeByteArray(bytes, 0, bytes.size, options)
        while (maxOf(options.outWidth,options.outHeight) / options.inSampleSize.coerceAtLeast(1) > 1280)
            options.inSampleSize = options.inSampleSize.coerceAtLeast(1) * 2
        options.inJustDecodeBounds = false
        BitmapFactory.decodeByteArray(bytes, 0, bytes.size, options)
    }.getOrNull()
}

class Tracks(private val context: Context) {
    val dir = File(context.noBackupFilesDir, "imports").apply { mkdirs() }
    fun demo(): Track {
        val folder = "demo/StepMania 5/Goin' Under/"
        fun bytes(name: String) = context.assets.open(folder + name).use { it.readBytes() }
        val song = Simfile.parse(bytes("Goin' Under.ssc").decodeToString())
        return Track("demo", "StepMania 5", song, { bytes(song.music) }, { bytes(song.cover) })
    }
    fun local() = dir.listFiles().orEmpty().filter { it.extension == "zip" }.flatMap { file ->
        runCatching { unpack(file.nameWithoutExtension, "Imported", { file.readBytes() }) }.getOrDefault(emptyList())
    }
    /** Only walk the tree the player selected. No storage permission or persistent URI grants. */
    fun folder(tree: android.net.Uri): List<Track> {
        val resolver = context.contentResolver
        val temp = File.createTempFile("folder-", ".part", dir)
        var total = 0L
        val seen = mutableSetOf<String>()
        try {
            java.util.zip.ZipOutputStream(temp.outputStream().buffered()).use { zip ->
                val columns = arrayOf("document_id","_display_name","mime_type")
                fun walk(parent: String, prefix: String, depth: Int) {
                    require(depth <= 12 && seen.size < 20000) { "Folder is too large" }
                    val uri = android.provider.DocumentsContract.buildChildDocumentsUriUsingTree(tree,parent)
                    resolver.query(uri,columns,null,null,null)?.use { cursor ->
                        while (cursor.moveToNext()) {
                            val id = cursor.getString(0)
                            val name = cursor.getString(1) ?: continue
                            if (name.startsWith('.') || '/' in name || !seen.add(id)) continue
                            if (cursor.getString(2) == android.provider.DocumentsContract.Document.MIME_TYPE_DIR) {
                                walk(id,prefix+name+"/",depth+1); continue
                            }
                            if (name.substringAfterLast('.').lowercase() !in listOf("ssc","sm","ogg","mp3","wav","m4a","jpg","jpeg","webp","png")) continue
                            val source = android.provider.DocumentsContract.buildDocumentUriUsingTree(tree,id)
                            resolver.openInputStream(source)?.use { input ->
                                zip.putNextEntry(java.util.zip.ZipEntry(prefix+name))
                                val buf = ByteArray(65536)
                                while (true) {
                                    val n = input.read(buf)
                                    if (n < 0) break
                                    total += n
                                    require(total <= limit) { "Choose a smaller folder" }
                                    zip.write(buf,0,n)
                                }
                                zip.closeEntry()
                            }
                        }
                    }
                }
                walk(android.provider.DocumentsContract.getTreeDocumentId(tree),"",0)
            }
            return temp.inputStream().use { import(it) }
        } finally { temp.delete() }
    }

    fun import(input: InputStream): List<Track> {
        val tmp = File.createTempFile("import-", ".part", dir)
        try {
            val digest = MessageDigest.getInstance("SHA-256")
            tmp.outputStream().use { out ->
                val buffer = ByteArray(65536)
                while (true) {
                    val n = input.read(buffer)
                    if (n < 0) break
                    require(tmp.length() + n <= limit) { "Pack exceeds device limit" }
                    digest.update(buffer,0,n)
                    out.write(buffer,0,n)
                }
            }
            val id = digest.digest().joinToString("") { "%02x".format(it) }
            val dest = File(dir, "$id.zip")
            val songs = unpack(id, "Imported", { dest.readBytes() }, tmp.readBytes())
            check(dest.exists() || tmp.renameTo(dest)) { "Could not save pack" }
            return songs
        } finally { tmp.delete() }
    }
    val limit = minOf(256L shl 20, Runtime.getRuntime().maxMemory()/3)
    fun unpack(id: String, title: String, read: () -> ByteArray, initial: ByteArray = read()): List<Track> {
        require(initial.size <= limit) { "Pack exceeds device limit" }
        val zip = Zip.open(initial)
        val files = zip.names.filterNot { it.startsWith("__MACOSX/") }.associateBy { it.lowercase() }
        val charts = files.keys.filter { it.endsWith(".ssc") || it.endsWith(".sm") }.sortedBy { !it.endsWith(".ssc") }
        require(charts.size <= 1500) { "Too many songs in pack" }
        val songs = mutableListOf<Track>()
        val dirs = mutableSetOf<String>()
        for (name in charts) {
            val dir = name.substringBeforeLast('/', "")
            val file = files.getValue(name)
            if (dir in dirs || zip.size(file) !in 1..8388608L) continue
            val song = runCatching { Simfile.parse(zip.read(file).decodeToString()) }.getOrNull() ?: continue
            fun resolve(ref: String) = files[(if (dir.isEmpty()) "" else "$dir/") + ref.lowercase().removePrefix("./")]
            val audio = resolve(song.music) ?: files.entries.firstOrNull {
                it.key.substringBeforeLast('/', "") == dir && it.key.substringAfterLast('.') in listOf("ogg","mp3","wav","m4a")
            }?.value ?: continue
            if (zip.size(audio) !in 1..minOf(limit, 96L shl 20)) continue
            val art = resolve(song.cover)?.takeIf { zip.size(it) in 1..(16L shl 20) }
            dirs.add(dir)
            songs += Track("$id:$dir", title, song, { Zip.open(read()).read(audio) }, { art?.let { Zip.open(read()).read(it) } })
        }
        require(songs.isNotEmpty()) { "No supported dance-single charts with music in this ZIP" }
        return songs
    }
}
