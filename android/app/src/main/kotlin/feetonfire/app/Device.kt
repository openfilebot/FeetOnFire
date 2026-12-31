package feetonfire.app

import android.content.Context
import java.io.ByteArrayOutputStream
import java.io.IOException
import java.net.HttpURLConnection
import feetonfire.chart.FormatException
import feetonfire.own.Keep
import feetonfire.own.Net

/** Settings, scores and the wallet's session, in the app's own private store. Nothing else is written. */
class Prefs(context: Context) : Keep {
    private val p = context.getSharedPreferences("feetonfire", Context.MODE_PRIVATE)
    override fun read(name: String): String? = p.getString(name, null)
    override fun write(name: String, text: String?) { p.edit().run { if (text == null) remove(name) else putString(name, text); apply() } }
}

object SystemNet : Net {
    override fun send(url: String, post: ByteArray?, headers: Map<String, String>, most: Int): Net.Reply {
        if (!url.startsWith("https://")) throw IOException("only safe connections are used")
        val c = java.net.URI(url).toURL().openConnection() as HttpURLConnection
        try {
            c.connectTimeout = 15_000
            c.readTimeout = 30_000
            c.useCaches = false
            for ((k, v) in headers) c.setRequestProperty(k, v)
            if (post != null) { c.requestMethod = "POST"; c.doOutput = true; c.setFixedLengthStreamingMode(post.size); c.outputStream.use { it.write(post) } }
            val status = c.responseCode
            if (c.contentLengthLong > most) throw IOException("the answer is too large")
            val out = ByteArrayOutputStream()
            (if (status in 200..299) c.inputStream else c.errorStream)?.use { s ->
                val b = ByteArray(65_536)
                while (true) { val n = s.read(b); if (n < 0) break; if (out.size() + n > most) throw IOException("the answer is too large"); out.write(b, 0, n) }
            }
            return Net.Reply(status, out.toByteArray())
        } finally { c.disconnect() }
    }
}
