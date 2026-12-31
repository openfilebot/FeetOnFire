package feetonfire.app

import android.app.*
import android.content.*
import android.content.pm.PackageManager
import android.graphics.*
import android.graphics.drawable.GradientDrawable
import android.media.MediaPlayer
import android.net.Uri
import android.os.Bundle
import android.text.*
import android.view.*
import android.widget.*
import feetonfire.dance.*
import feetonfire.own.*
import java.io.File
import java.util.concurrent.Executors
import kotlin.math.*

class MainActivity : Activity() {
    internal val prefs by lazy { getSharedPreferences("dance", MODE_PRIVATE) }
    internal val files by lazy { Tracks(this) }
    internal val tracks = linkedMapOf<String,Track>()
    internal val gear = mutableMapOf<String,Bitmap>()
    internal val cabinet by lazy { Cabinet(this) }
    internal var arcade = false
    internal fun showCabinet() {
        generation++; panel=null; axes.fill(false); bind=-1
        preview?.release(); preview=null
        active?.release(); active=null
        arcade=true
        back={ cabinet.cancel() }
        setContentView(cabinet)
        window.insetsController?.hide(WindowInsets.Type.systemBars())
        panel={ lane,down -> cabinet.step(lane,down) }
        cabinet.requestFocus()
    }
    internal fun sample(track:Track, key:Int, music:Boolean) {
        worker.execute {
            if (cabinet.request!=key) return@execute
            if (!music) {
                val img=track.art()
                runOnUiThread { if (arcade && cabinet.request==key) cabinet.jacket=img }
            } else {
                val audio=runCatching { player(track.audio()) }.getOrNull() ?: return@execute
                runOnUiThread {
                    if (!visible || !arcade || cabinet.request!=key || isDestroyed) audio.release()
                    else {
                        stopSample()
                        preview=audio
                        val v=num("Volume",90)/130f
                        audio.setVolume(v,v)
                        val start=(track.song.sample*1000).toInt().coerceIn(0,max(0,audio.duration-1000))
                        audio.seekTo(start); audio.start()
                        if(cabinet.screen==Cabinet.Screen.TITLE){
                            cabinet.demoAt=cabinet.now;cabinet.demoStart=start/1000.0
                        }
                        cabinet.postDelayed({ if(preview===audio) stopSample() },15000)
                    }
                }
            }
        }
    }
    internal fun stopSample(){ preview?.release(); preview=null }
    private val worker = Executors.newSingleThreadExecutor()
    private var generation = 0
    private var preview: MediaPlayer? = null
    private var active: Floor? = null
    private var paused: AlertDialog? = null
    private var back: () -> Unit = { finish() }
    private var visible = false
    internal var learning = false // The first human run verifies all four lanes.
    private var bind = -1
    private var search = ""
    internal val cyan = 0xff68ebff.toInt()
    internal val muted = 0xffadb9d3.toInt()
    internal val gold = 0xffffc857.toInt()
    private fun config(name: String) = packageManager.getApplicationInfo(packageName, PackageManager.GET_META_DATA)
        .metaData?.getString("feetonfire." + name).orEmpty()
    internal val wallet by lazy { WalletLink(Prefs(this),config("walletProject"),show = { url ->
        runOnUiThread { if (!isDestroyed) pairing(url) }
    },wake = { url -> try { startActivity(Intent(Intent.ACTION_VIEW,Uri.parse(url))) } catch (_: android.content.ActivityNotFoundException) { note("Open a compatible wallet to continue.") } }) }
    private val kept by lazy { Kept(File(noBackupFilesDir,"index")) }
    internal val unlock by lazy { Unlocker(SystemNet,NativeVetkeys,config("unlockCanister"),saved = Locked(kept)) }
    internal val library by lazy {
        val url = config("indexUrl")
        Library(SystemNet,Index(SystemNet,url,config("indexKey"),saved = kept),wallet,unlock,
            FocPieces(this,"testnet" in url),kept,Vault(32 shl 20),UnlockedStore(File(noBackupFilesDir,"songs")))
    }
    internal var qr: AlertDialog? = null
    internal val remote = mutableSetOf<String>()
    internal fun dp(n: Int) = (n * resources.displayMetrics.density).roundToInt()
    internal fun note(s: String) = Toast.makeText(this,s,Toast.LENGTH_LONG).show()
    internal fun box(horizontal: Boolean = false) = LinearLayout(this).apply {
        orientation = if (horizontal) LinearLayout.HORIZONTAL else LinearLayout.VERTICAL
        gravity = Gravity.CENTER_VERTICAL
    }
    internal fun LinearLayout.line(s: String, size: Int = 16, colour: Int = Color.WHITE) = TextView(this@MainActivity).also {
        it.text = s; it.setTextColor(colour); it.textSize = size.toFloat()
        if (size >= 20 || colour == cyan) it.typeface = Typeface.DEFAULT_BOLD
        it.setPadding(dp(6),dp(6),dp(6),dp(6)); addView(it)
    }
    internal fun LinearLayout.action(s: String, primary: Boolean = false, click: () -> Unit): Button {
        val b = Button(this@MainActivity).apply {
            text = s; isAllCaps = false; textSize = 16f; gravity = Gravity.CENTER_VERTICAL or Gravity.START
            setTextColor(if (primary) 0xff091529.toInt() else Color.WHITE)
            minHeight = dp(50); setPadding(dp(16),dp(10),dp(16),dp(10))
            background = GradientDrawable().apply { cornerRadius = dp(13).toFloat(); setColor(if (primary) cyan else 0xff19253f.toInt()) }
            setOnFocusChangeListener { v, focus -> (v.background as GradientDrawable).setStroke(if (focus) dp(3) else 0,gold) }
            setOnClickListener { click() }
        }
        addView(b,LinearLayout.LayoutParams(if (orientation == LinearLayout.HORIZONTAL) 0 else -1,-2,
            if (orientation == LinearLayout.HORIZONTAL) 1f else 0f).apply { setMargins(dp(4),dp(4),dp(4),dp(4)) })
        return b
    }
    internal fun LinearLayout.row(block: LinearLayout.() -> Unit) { addView(box(true).apply(block)) }
    internal fun page(title: String, up: (() -> Unit)? = { home() }): LinearLayout {
        if(arcade){ cabinet.leave(); arcade=false }
        generation++
        panel = null
        axes.fill(false)
        bind = -1
        preview?.release(); preview = null
        active?.release(); active = null
        back = up ?: { finish() }
        val content = box().apply {
            gravity = Gravity.TOP
            setPadding(dp(14),dp(12),dp(14),dp(32))
            if (up != null) line ("‹   FEET ON FIRE",15,cyan).apply { minHeight = dp(44); setOnClickListener { up() }; isFocusable = true }
            line(title,30)
        }
        val scroll = ScrollView(this).apply {
            setBackgroundColor(0xff090f20.toInt()); addView(content)
            setOnApplyWindowInsetsListener { v, insets ->
                val a = insets.getInsets(WindowInsets.Type.systemBars() or WindowInsets.Type.displayCutout())
                v.setPadding(a.left,a.top,a.right,a.bottom); insets
            }
        }
        setContentView(scroll)
        window.insetsController?.show(WindowInsets.Type.systemBars())
        return content
    }
    internal fun <T> load(label: String, up: () -> Unit, work: () -> T, ready: (T) -> Unit) {
        page(label,up).line("Please wait…",16,muted)
        val token = generation
        worker.execute {
            val result = runCatching(work)
            runOnUiThread {
                if (token != generation || isDestroyed || isFinishing) { (result.getOrNull() as? MediaPlayer)?.release(); return@runOnUiThread }
                result.fold(ready) { error -> qr?.dismiss(); page("Could not finish",up).apply {
                    line(error.message ?: "Try again.",16,gold); action("Back") { up() }
                } }
            }
        }
    }
    override fun onCreate(state: Bundle?) {
        super.onCreate(state)
        @Suppress("DEPRECATION")
        window.setDecorFitsSystemWindows(false)
        onBackInvokedDispatcher.registerOnBackInvokedCallback(0) { back() }
        load("FeetOnFire",{ finish() },{ library.restore(); (listOf(files.demo()) + files.local()) to savedPacks() }) { (all,saved) ->
            all.forEach { tracks[it.id] = it }; replaceRemote(saved); cabinet.open()
        }
    }
    internal fun home() {
        val root = page("Library",{ cabinet.open(Cabinet.Screen.MODE) })
        root.apply {
            action("Song wheel",true) { cabinet.open(Cabinet.Screen.WHEEL) }
            row {
                action("Shared packs") { shared() }
                action("Import") {
                    AlertDialog.Builder(this@MainActivity).setTitle("Import dance songs")
                        .setItems(arrayOf("StepMania ZIP","Song or pack folder")) { _,which ->
                            if (which == 0) startActivityForResult(Intent(Intent.ACTION_OPEN_DOCUMENT).setType("*/*").addCategory(Intent.CATEGORY_OPENABLE),10)
                            else startActivityForResult(Intent(Intent.ACTION_OPEN_DOCUMENT_TREE),11)
                        }.show()
                }
                action("Settings") { settings() }
            }
            val field = EditText(this@MainActivity).apply {
                hint = "Find a song, artist or pack"; setText(search); setSingleLine(); setTextColor(Color.WHITE); setHintTextColor(muted)
            }
            addView(field)
            val orders = listOf("Title","Most played","Favorites","Due")
            val list = box()
            fun refresh() {
                list.removeAllViews()
                val sort = prefs.getInt("sort",0)
                val found = tracks.values.filter { t ->
                    val all = t.song.title + " " + t.song.artist + " " + t.pack
                    all.contains(search,true) && (sort != 2 || liked(t)) && (sort != 3 || t.song.charts.any { c ->
                        c.sections.keys.any { review(t,c,it).due in 1..System.currentTimeMillis() }
                    })
                }.sortedWith(compareBy<Track> { if (sort == 1) -plays(it) else 0 }.thenBy { it.song.title.lowercase() })
                if (found.isEmpty()) list.line("No matching songs. Try another filter.",16,muted)
                for (t in found) list.action((if (liked(t)) "♥  " else "") + t.song.title + "   ·   " + t.song.artist +
                    "\n" + t.pack + "   /   " + t.song.charts.size + " charts   /   " + plays(t) + " plays") { details(t) }
            }
            row { for ((i,s) in orders.withIndex()) action(s,prefs.getInt("sort",0) == i) { prefs.edit().putInt("sort",i).apply(); home() } }
            addView(list)
            field.addTextChangedListener(object : TextWatcher {
                override fun beforeTextChanged(s: CharSequence?,start: Int,count: Int,after: Int) {}
                override fun onTextChanged(s: CharSequence?,start: Int,before: Int,count: Int) {}
                override fun afterTextChanged(s: Editable?) { search = s.toString(); refresh() }
            })
            refresh()
            row { action("Free step") { checkedPad { freeStep() } }; action("Pad check") { padCheck { learning = true; home() } } }
        }
    }
    private fun liked(t: Track) = prefs.getBoolean("heart:"+t.id,false)
    private fun plays(t: Track) = prefs.getInt("plays:"+t.id,0)
    internal fun details(t: Track) {
        val root = page(t.song.title)
        root.apply {
            line(t.song.artist+"   /   "+t.pack,17,muted)
            row {
                action(if (liked(t)) "♥ Saved" else "♡ Favorite") { prefs.edit().putBoolean("heart:"+t.id,!liked(t)).apply(); details(t) }
                action("Preview") {
                    load("Preparing preview",{ details(t) },{ player(t.audio()) }) { p ->
                        details(t); preview = p
                        p.seekTo((t.song.sample*1000).toInt()); if (visible) p.start()
                        window.decorView.postDelayed({ if (preview === p) { p.release(); preview = null } },15000)
                    }
                }
            }
            line("CHOOSE A CHART",14,cyan)
            for (chart in t.song.charts) {
                action(chart.name+"   ·   "+chart.meter+"     /     "+chart.bpm.roundToInt()+" BPM    /    "+chart.steps.size+" steps") { chartPage(t,chart) }
            }
            val id = t.id.substringBefore(':')
            if (id.matches(Regex("[0-9a-f]{64}"))) action("Remove imported pack") {
                AlertDialog.Builder(this@MainActivity).setMessage("Remove this pack from this device? Scores will stay.")
                    .setPositiveButton("Remove") { _,_ -> File(files.dir,id+".zip").delete(); tracks.keys.removeAll { it.startsWith(id+":") }; home() }
                    .setNegativeButton("Cancel",null).show()
            }
        }
    }
    private fun player(bytes: ByteArray) = MediaPlayer().apply {
        try { setDataSource(Music(bytes)); prepare() } catch (e: Exception) { release(); throw e }
    }
    private fun checkedPad(ready: () -> Unit) {
        if (learning) ready() else padCheck { learning = true; ready() }
    }
    internal fun play(t: Track,c: Chart, section: Int? = null, speed: Int = 100, watch: Boolean = false, cabinetRun:Boolean=false) {
        if (!learning && !watch) { padCheck { learning = true; play(t,c,section,speed,watch) }; return }
        val options = Options(flag("Reverse"),num("Timing",0),num("Visual lead",0),num("Scroll",200),
            num("Background",30),num("Volume",90),flag("No fail") || section != null,watch,!flag("Hide pad"))
        val run = Run(if (section == null) c.steps else c.sections.getValue(section),watch,options.noFail)
        val again = { play(t,c,section,speed,watch,cabinetRun) }
        val exit = { if(cabinetRun) cabinet.open(Cabinet.Screen.WHEEL) else chartPage(t,c) }
        var art: Bitmap? = null
        fun begin(p:MediaPlayer){
            if (!visible) { p.release(); exit(); return }
            if (arcade){cabinet.leave();arcade=false;panel=null;axes.fill(false)}
            active?.release();active=null
            if (!watch && section == null) prefs.edit().putInt("plays:"+t.id,plays(t)+1).apply()
            val floor = Floor(this,run,p,options,speed/100f,section != null,art,gear,{ pause(again,exit) },
                { if(cabinetRun) cabinet.evaluate(t,c,run,section,speed) else results(t,c,run,section,speed,again) },t.song.title,c.name+" / "+c.meter)
            active = floor
            back = { pause(again,exit) }
            setContentView(floor)
            window.insetsController?.hide(WindowInsets.Type.systemBars())
            floor.requestFocus(); floor.resumeGame()
        }
        if(!cabinetRun || !arcade){
            load("Loading "+t.song.title,exit,{ art=t.art();player(t.audio()) },::begin)
            return
        }
        val token=cabinet.request
        worker.execute {
            if(token!=cabinet.request)return@execute
            val made=runCatching { art=cabinet.jacket ?: t.art();player(t.audio()) }
            runOnUiThread {
                if(token!=cabinet.request || !arcade || !visible || isDestroyed)made.getOrNull()?.release()
                else made.fold({ p ->
                    val delay=(2300L-cabinet.age).coerceAtLeast(0)
                    android.os.Handler(mainLooper).postDelayed({
                        if(token==cabinet.request && arcade && visible && !isDestroyed) begin(p) else p.release()
                    },delay)
                },{ cabinet.errorMessage=it.message ?: "Unable to load song. Go back and try again." })
            }
        }
    }
    private fun pause(again: () -> Unit,exit: () -> Unit) {
        val floor = active ?: return
        if (paused != null) return
        axes.fill(false)
        floor.freeze()
        paused = AlertDialog.Builder(this).setTitle("Paused").setCancelable(false)
            .setPositiveButton("Resume") { _,_ -> paused = null; floor.resumeGame() }
            .setNeutralButton("Restart") { _,_ -> paused = null; again() }
            .setNegativeButton("Song list") { _,_ -> paused = null; exit() }.show()
    }
    internal fun launch(t: Track,c: Chart,section: Int? = null,speed: Int = 100,watch: Boolean = false) = play(t,c,section,speed,watch)
    internal var panel: ((Int,Boolean) -> Unit)? = null
    internal fun rebind(lane: Int) { bind = lane }
    private val axes = BooleanArray(4)
    internal fun axisStep(x: Float,y: Float,at: Long) {
        val screen = generation
        for (i in axes.indices) {
            val down = when (i) { 0 -> -x; 1 -> y; 2 -> -y; else -> x } > if (axes[i]) .35f else .65f
            if (down == axes[i]) continue
            axes[i] = down
            active?.key(i,down,at)
            panel?.invoke(i,down)
            if (screen != generation) break
        }
    }
    override fun dispatchGenericMotionEvent(e: MotionEvent): Boolean {
        if (paused == null && (active != null || panel != null) &&
            e.isFromSource(InputDevice.SOURCE_JOYSTICK) && e.actionMasked == MotionEvent.ACTION_MOVE) {
            val hx = e.getAxisValue(MotionEvent.AXIS_HAT_X)
            val hy = e.getAxisValue(MotionEvent.AXIS_HAT_Y)
            if (hx != 0f || hy != 0f) axisStep(hx,hy,e.eventTime)
            else axisStep(e.x,e.y,e.eventTime)
            return true
        }
        return super.dispatchGenericMotionEvent(e)
    }
    override fun dispatchKeyEvent(e: KeyEvent): Boolean {
        if (e.keyCode == KeyEvent.KEYCODE_BACK) return super.dispatchKeyEvent(e)
        if (bind >= 0 && e.action == KeyEvent.ACTION_DOWN) {
            if ((0..5).any { it != bind && num("key"+it,defaults[it]) == e.keyCode }) note("Already mapped")
            else prefs.edit().putInt("key"+bind,e.keyCode).apply()
            bind = -1; settings(); return true
        }
        if (arcade && cabinet.button(e)) return true
        if (paused == null && (active != null || panel != null)) {
            if (!arcade && (e.keyCode == KeyEvent.KEYCODE_ESCAPE || e.keyCode == num("key4",defaults[4]))) {
                if (e.action == KeyEvent.ACTION_DOWN && e.repeatCount == 0) back()
                return true
            }
            val lane = (0..3).firstOrNull { num("key"+it,defaults[it]) == e.keyCode }
                ?: listOf(29,47,51,32).indexOf(e.keyCode)
            if (lane >= 0) {
                if (e.repeatCount == 0) {
                    val down = e.action == KeyEvent.ACTION_DOWN
                    active?.key(lane,down,e.eventTime); panel?.invoke(lane,down)
                }
                return true
            }
        }
        return super.dispatchKeyEvent(e)
    }
    internal val defaults = intArrayOf(KeyEvent.KEYCODE_DPAD_LEFT,KeyEvent.KEYCODE_DPAD_DOWN,KeyEvent.KEYCODE_DPAD_UP,KeyEvent.KEYCODE_DPAD_RIGHT,KeyEvent.KEYCODE_BUTTON_START,KeyEvent.KEYCODE_BUTTON_SELECT)
    internal fun flag(name: String) = prefs.getBoolean(name,false)
    internal fun num(name: String,default: Int) = prefs.getInt(name,default)
    override fun onActivityResult(code: Int,result: Int,data: Intent?) {
        super.onActivityResult(code,result,data)
        if (result != RESULT_OK) return
        val uri = data?.data ?: return
        if (code == 10 || code == 11) load("Reading pack",{ home() },{
            if (code == 11) files.folder(uri) else contentResolver.openInputStream(uri)!!.use { files.import(it) }
        }) { added ->
            added.forEach { tracks[it.id] = it }; search = ""; prefs.edit().putInt("sort",0).apply(); home(); note("Imported "+added.size+" songs")
        }
    }
    override fun onPause() {
        visible = false; if(arcade) cabinet.suspendMenu() else preview?.pause()
        if (active != null && !isFinishing) back()
        super.onPause()
    }
    override fun onResume() { super.onResume(); visible = true; if(arcade) cabinet.resumeMenu() }
    override fun onDestroy() {
        if(arcade) cabinet.leave(); generation++; worker.shutdownNow(); active?.release(); preview?.release(); wallet.stop(); qr?.dismiss(); paused?.dismiss()
        super.onDestroy()
    }
}
