package com.thisara.arduel
import org.junit.Assert.*
import org.junit.Test
import java.net.*
import java.util.concurrent.*

class NetTest {
    private object Local : Route { override fun targets() = listOf(InetAddress.getByName("127.0.0.1")) }
    @Test fun findConnectTalkLeave() {
        val sockets = LinkedBlockingQueue<Socket>(); val found = LinkedBlockingQueue<Found>()
        Host("Amal") { sockets.add(it) }.open()
        val finder = Finder({ listOf(Local) }) { found.add(it) }; finder.open()
        val f = found.poll(5, TimeUnit.SECONDS)!!; finder.close(); assertEquals("Amal", f.name)
        val a = LinkedBlockingQueue<String>(); val b = LinkedBlockingQueue<String>()
        val joined = Link(dial(f.address, listOf(f.route)), "Nimal", { a.add("ready $it") }, { a.add(it) }, { a.add("lost") })
        val hosted = Link(sockets.poll(5, TimeUnit.SECONDS)!!, "Amal", { b.add("ready $it") }, { b.add(it) }, { b.add("lost") })
        joined.open(); hosted.open()
        assertEquals("ready Amal", a.poll(5, TimeUnit.SECONDS)); assertEquals("ready Nimal", b.poll(5, TimeUnit.SECONDS))
        joined.send("HIT H"); assertEquals("HIT H", b.poll(5, TimeUnit.SECONDS))
        hosted.send("HP 50"); assertEquals("HP 50", a.poll(5, TimeUnit.SECONDS))
        joined.close(); assertEquals("lost", b.poll(5, TimeUnit.SECONDS))
        Host("Again") {}.run { open(); close() }                       // ports are free again
    }
}
