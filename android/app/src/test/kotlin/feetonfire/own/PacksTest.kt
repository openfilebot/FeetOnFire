package feetonfire.own

import org.junit.Test
import feetonfire.chart.FormatException

class PacksTest {
    private val blocks = mutableMapOf<String,ByteArray>()
    private val cache = object : Pieces {
        override fun clear(cid:String,most:Int) = blocks[cid]
        override fun drop(cid:String) { blocks.remove(cid) }
        override fun piece(cid:String,calibration:Boolean,most:Int):ByteArray? = error("unexpected fetch")
    }
    @Test fun verifiedTree() {
        fun reader() = PackBlocks(cache,256)
        val bytes = "dance".toByteArray()
        val child = byteArrayOf(1,85,18,32)+sha256(bytes)
        val key = reader().base32(child)
        blocks[key] = bytes
        val root = byteArrayOf(10,2,8,2,18,38,10,36)+child
        val cid = reader().base32(byteArrayOf(1,112,18,32)+sha256(root))
        blocks[cid] = root
        check(reader().read(cid).contentEquals(bytes))
        check(runCatching { PackBlocks(cache,3).read(key) }.exceptionOrNull() is FormatException)
        blocks[key] = byteArrayOf(9)
        check(runCatching { reader().read(cid) }.exceptionOrNull() is FormatException)
        check(key !in blocks)
    }
    @Test fun formatsAndOfflineGate() {
        val data = mutableMapOf<String,ByteArray?>()
        val saved = object : Saved {
            override fun write(name:String,data:ByteArray?) { store(name,data) }
            fun store(k:String,b:ByteArray?) { data[k]=b }
            override fun read(name:String) = data[name]
        }
        val payload = """{"name":"Foot.smzip","fcid":"demo","gate":{"chain":"BaseMainnet","tokenAddress":"0x1111111111111111111111111111111111111111","threshold":"1"}}"""
        val content = "cached pack".toByteArray()
        val cid = PackBlocks(cache,256).base32(byteArrayOf(1,85,18,32)+sha256(content))
        val net = object : Net {
            override fun send(url:String,post:ByteArray?,headers:Map<String,String>,most:Int):Net.Reply {
                check(data.isEmpty())
                return Net.Reply(200,"""{"result":{"data":[{"key":"demo","payload":$payload},{"key":"local","payload":{"name":"Local.zip","fcid":"$cid"}}]}}""".toByteArray())
            }
        }
        val index = Index(net,saved=saved)
        check(index.read().first().gate != null)
        val user = object : Account {
            override val address:String? = null
            override fun sign(typedData:String):String = error("unexpected signature")
        }
        val file = java.io.File.createTempFile("cached",".zip")
        val disk = object : Pieces by cache {
            override fun clear(cid:String,most:Int):ByteArray? = error("network access")
            override fun localClear(cid:String) = file
        }
        val lib = Library(net,index,user,null,disk,saved)
        lib.restore()
        val entry = lib.entries.first()
        try {
            file.writeBytes(content)
            check(lib.localPack(lib.entries.last().item,256)!!.contentEquals(content))
            check(runCatching { lib.localPack(entry.item,256) }.exceptionOrNull() is FormatException)
        } finally { file.delete() }
        check(entry.access == Access.LOCKED)
        check(runCatching { lib.open(entry.item) }.exceptionOrNull() is FormatException)
        fun parse(p:String) = Index.read(mapOf("key" to "a","attributes" to listOf(mapOf("name" to "payload","value" to p))))
        val mime = """{"mime":17,"fcid":"demo"}"""
        check(parse(mime)?.song == true)
        check(parse("0x"+mime.toByteArray().hex())?.song == true)
        check(parse(payload.replace("BaseMainnet","not-a-chain")) == null)
    }
}
