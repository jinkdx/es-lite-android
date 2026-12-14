package com.eslite.android.util

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/** 局域网发现的纯逻辑单测（不依赖 Android 运行时） */
class LanDiscoveryTest {

    @Test
    fun encodeParse_roundTrip() {
        val frame = DiscoveryFrame.encode("小米手机", "192.168.1.20", 8977)
        val peer = DiscoveryFrame.parse(frame, now = 1000L)
        assertEquals("小米手机", peer?.name)
        assertEquals("192.168.1.20", peer?.ip)
        assertEquals(8977, peer?.port)
        assertEquals(1000L, peer?.lastSeenMillis)
    }

    @Test
    fun encode_sanitizesSeparatorsAndLength() {
        val frame = DiscoveryFrame.encode("a|b\nc", "10.0.0.2", 1234)
        // 分隔符被替换为空格，字段仍是 4 段
        assertEquals(4, frame.split("|").size)
        val peer = DiscoveryFrame.parse(frame)
        assertEquals("a b c", peer?.name)
        val long = DiscoveryFrame.encode("x".repeat(200), "10.0.0.2", 1234)
        assertTrue(DiscoveryFrame.parse(long)!!.name.length <= 64)
    }

    @Test
    fun parse_rejectsInvalidFrames() {
        assertNull(DiscoveryFrame.parse("WRONG|name|1.2.3.4|8977"))
        assertNull(DiscoveryFrame.parse("ESLITE1|name|1.2.3.4"))          // 少字段
        assertNull(DiscoveryFrame.parse("ESLITE1|name|1.2.3.4|not-int"))  // 端口非法
        assertNull(DiscoveryFrame.parse("ESLITE1|name|1.2.3.4|0"))        // 端口 0
        assertNull(DiscoveryFrame.parse("ESLITE1|name||8977"))           // 空 IP
    }

    @Test
    fun peerTable_deduplicatesByIpKeepsLatest() {
        val table = PeerTable(timeoutMs = 1000)
        table.update(PeerDevice("A-old", "192.168.1.5", 1, lastSeenMillis = 100))
        table.update(PeerDevice("A-new", "192.168.1.5", 2, lastSeenMillis = 200))
        table.update(PeerDevice("B", "192.168.1.6", 3, lastSeenMillis = 300))
        val snap = table.pruneAndSnapshot(now = 300)
        assertEquals(2, snap.size)
        assertEquals("A-new", snap.first { it.ip == "192.168.1.5" }.name)
        assertEquals(2, snap.first { it.ip == "192.168.1.5" }.port)
    }

    @Test
    fun peerTable_prunesStaleEntries() {
        val table = PeerTable(timeoutMs = 1000)
        table.update(PeerDevice("fresh", "192.168.1.5", 1, lastSeenMillis = 900))
        table.update(PeerDevice("stale", "192.168.1.6", 2, lastSeenMillis = 100))
        val snap = table.pruneAndSnapshot(now = 1200)
        assertEquals(1, snap.size)
        assertEquals("fresh", snap[0].name)
        assertTrue(snap[0].baseUrl.startsWith("http://192.168.1.5:1/"))
        table.clear()
        assertTrue(table.pruneAndSnapshot(now = 1000).isEmpty())
    }
}
