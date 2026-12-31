package feetonfire.app

import android.app.AlertDialog
import android.graphics.*
import android.content.Intent
import android.net.Uri
import android.widget.ImageView
import feetonfire.model.*
import feetonfire.own.*
import kotlin.math.*

internal fun MainActivity.pairing(url: String) {
    val qrCode = Qr(url)
    val side = qrCode.size + 8
    val bitmap = Bitmap.createBitmap(side,side,Bitmap.Config.ARGB_8888)
    bitmap.eraseColor(Color.WHITE)
    for (y in 0 until qrCode.size) for (x in 0 until qrCode.size)
        if (qrCode.dark(x,y)) bitmap.setPixel(x+4,y+4,Color.BLACK)
    val image = ImageView(this).apply { setImageBitmap(Bitmap.createScaledBitmap(bitmap,side*8,side*8,false)); adjustViewBounds = true }
    qr = AlertDialog.Builder(this).setTitle("Scan with your wallet").setView(image)
        .setNegativeButton("Cancel") { _,_ -> wallet.stop(); home() }
        .setPositiveButton("Open wallet") { _,_ ->
            runCatching { startActivity(Intent(Intent.ACTION_VIEW,Uri.parse(url))) }.onFailure { note("No wallet app found"); pairing(url) }
        }.setOnCancelListener { wallet.stop(); home() }.show()
}

internal fun MainActivity.savedPacks(): List<Track> {
    val known = prefs.getStringSet("openedPacks",emptySet()).orEmpty()
    return library.entries.flatMap { entry ->
        val item = entry.item
        if (!item.song || item.id !in known || entry.access !in setOf(Access.SAMPLE,Access.OPEN)) emptyList()
        else try {
            val zip = library.localPack(item,files.limit.toInt()) ?: return@flatMap emptyList()
            files.unpack(item.id,item.title,{ library.open(item) },zip)
        } catch (_: Exception) { emptyList() }
    }
}
internal fun MainActivity.replaceRemote(songs: List<Track>) {
    tracks.keys.removeAll(remote)
    remote.clear()
    songs.forEach { tracks[it.id] = it; remote += it.id }
}

internal fun MainActivity.shared(refresh: Boolean = false) {
    qr?.dismiss()
    if (refresh || library.entries.isEmpty()) {
        load("Shared packs",{ home() },{
            val status = runCatching { library.refresh() }.exceptionOrNull()?.let { if (library.entries.isEmpty()) throw it else "Offline · showing saved records" }
            status to savedPacks()
        }) { (message,songs) ->
            replaceRemote(songs)
            showEntries(message)
        }
    } else showEntries(null)
}
private fun MainActivity.showEntries(message: String?) {
    page("Shared packs").apply {
        line(message ?: wallet.address ?: "Connect to open packs your wallet owns.",15,muted)
        row {
            action("Refresh") { shared(true) }
            if (wallet.address == null) action("Connect wallet",true) {
                load("Waiting for wallet",{ wallet.stop(); home() },{ wallet.connect() }) { shared(true) }
            } else action("Disconnect") {
                load("Removing unlocked songs",{ home() },{ library.leave(); unlock.forget(); wallet.leave() }) {
                    tracks.keys.removeAll(remote); remote.clear(); gear.clear(); home()
                }
            }
        }
        if (gear.isNotEmpty()) action("Reset stage and gear") { gear.clear(); showEntries(message) }
        if (library.entries.isEmpty()) line("No dance packs are available.",16,muted)
        for (entry in library.entries.sortedBy { it.access !in setOf(Access.OPEN,Access.SAMPLE) }) {
            val item = entry.item
            val allowed = entry.access == Access.OPEN || entry.access == Access.SAMPLE
            val type = if (item.song) "Pack" else "Gear"
            action(type+"   /   "+item.title+"   ·   "+entry.access.name.lowercase()) {
                if (!allowed) note("Connect a wallet that meets this record's gate.")
                else if (item.song) load("Opening "+item.title,{ showEntries(message) },{
                    files.unpack(item.id,item.title,{ library.open(item) })
                }) { songs ->
                    val known = prefs.getStringSet("openedPacks",emptySet()).orEmpty()
                    prefs.edit().putStringSet("openedPacks",known + item.id).apply()
                    songs.forEach { tracks[it.id] = it; remote += it.id }
                    page(item.title,{ showEntries(message) }).apply {
                        line(songs.size.toString()+" songs   ·   Added to this library",16,cyan)
                        for (t in songs) action(t.song.title+"   /   "+t.song.artist) { details(t) }
                    }
                } else load("Opening gear",{ showEntries(message) },{ portrait(Gltf.load(library.open(item))) }) { art ->
                    AlertDialog.Builder(this@showEntries).setTitle("Use as").setItems(arrayOf("Stage","Dancer","Pad","Note")) { _,i ->
                        gear[listOf("Stage","Dancer","Pad","Note")[i]] = art; showEntries(message)
                    }.setOnCancelListener { showEntries(message) }.show()
                }
            }
        }
    }
}

/** Rasterize a bounded front view once, not on every play frame. */
private fun portrait(model: Gltf): Bitmap {
    val pose = Pose(model)
    pose.set(model.clips.firstOrNull(),0f)
    val picture = Bitmap.createBitmap(768,768,Bitmap.Config.ARGB_8888)
    val canvas = Canvas(picture)
    val paint = Paint(Paint.ANTI_ALIAS_FLAG)
    val triangles = mutableListOf<Pair<FloatArray,Int>>()
    var left = Float.POSITIVE_INFINITY; var right = -left
    var bottom = left; var top = right
    for ((i,node) in model.nodes.withIndex()) {
        val m = pose.worlds[i]
        for (mesh in model.meshes.getOrNull(node.mesh).orEmpty()) {
            val colour = model.materials.getOrNull(mesh.material)?.colour ?: floatArrayOf(.4f,.8f,1f)
            val rgb = Color.rgb(colour[0].coerceIn(0f,1f),colour[1].coerceIn(0f,1f),colour[2].coerceIn(0f,1f))
            for (k in 0 until mesh.indices.size-2 step 3) {
                require(triangles.size < 150000)
                val v = FloatArray(7)
                for (j in 0..2) {
                    val p = mesh.indices[k+j]*Gltf.STRIDE
                    val a = mesh.vertices[p]; val b = mesh.vertices[p+1]; val c = mesh.vertices[p+2]
                    val x = m[0]*a+m[4]*b+m[8]*c+m[12]
                    val y = m[1]*a+m[5]*b+m[9]*c+m[13]
                    v[j*2] = x; v[j*2+1] = y; v[6] += m[2]*a+m[6]*b+m[10]*c+m[14]
                    left = min(left,x); right = max(right,x); bottom = min(bottom,y); top = max(top,y)
                }
                triangles += v to rgb
            }
        }
    }
    require(triangles.isNotEmpty() && right>left && top>bottom) { "No visible model faces" }
    val scale = 720f/max(right-left,top-bottom)
    canvas.translate(384f,384f); canvas.scale(scale,-scale); canvas.translate(-(right+left)/2,-(top+bottom)/2)
    val path = Path()
    for ((v,rgb) in triangles.sortedBy { it.first[6] }) {
        paint.color = rgb
        path.rewind(); path.moveTo(v[0],v[1]); path.lineTo(v[2],v[3]); path.lineTo(v[4],v[5]); path.close()
        canvas.drawPath(path,paint)
    }
    return picture
}
