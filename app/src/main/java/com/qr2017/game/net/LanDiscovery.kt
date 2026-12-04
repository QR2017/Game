package com.qr2017.game.net

import java.net.DatagramPacket
import java.net.DatagramSocket
import java.net.InetAddress
import java.net.NetworkInterface

/**
 * 局域网房间发现：主机每秒广播一次，这边听着。
 *
 * ## 为什么还需要「手动输 IP」
 *
 * 广播在三种情况下会失败，且都不是 bug：
 * - 路由器开了 **AP 隔离**（访客网络基本都开），单播都不通，别说广播；
 * - 手机连的是 **5GHz + 2.4GHz 两个 SSID**，其实不在同一子网；
 * - 部分机型默认丢广播包。
 *
 * 所以发现列表只是**方便**，不是唯一入口 —— 手动输 IP 那条路永远留着，
 * 并且发现列表为空时要把 IP 显示出来让人能念给对方。
 */
class LanDiscovery(
    private val post: (Runnable) -> Unit,
    private val onFound: (Room) -> Unit
) {

    /** 一个房间。`address` 是主机的 IP，直接拿去连。 */
    data class Room(val address: String, val gameId: String, val name: String)

    private var sock: DatagramSocket? = null

    @Volatile
    private var running = false

    fun start() {
        if (running) return
        running = true
        Thread({ loop() }, "lan-discovery").apply { isDaemon = true }.start()
    }

    private fun loop() {
        val s = try {
            DatagramSocket(LanProto.DISCOVERY_PORT).apply { broadcast = true }
        } catch (e: Exception) {
            // 端口被占（比如本机自己开着房间）：发现功能不可用，但手动输 IP 那条路还在
            return
        }
        sock = s
        val buf = ByteArray(256)
        while (running) {
            val p = DatagramPacket(buf, buf.size)
            try {
                s.receive(p)
            } catch (e: Exception) {
                break
            }
            val text = String(p.data, 0, p.length).trim()
            if (!text.startsWith(LanProto.DISCOVERY_MAGIC)) continue
            val part = text.split(' ')
            // MAGIC 端口 gameId
            if (part.size < 3) continue
            val ip = p.address?.hostAddress ?: continue
            val room = Room(ip, part[2], "五子棋房间")
            post { onFound(room) }
        }
    }

    fun stop() {
        running = false
        try { sock?.close() } catch (_: Exception) {}
        sock = null
    }

    companion object {
        /**
         * 本机的局域网 IP（可能多个：Wi-Fi、热点、USB 共享）。
         *
         * 只保留**私有网段**的 IPv4 —— 公网地址对局域网联机毫无用处，
         * 而 `fe80::` 这类链路本地地址念给对方也没法用。
         */
        fun localAddresses(): List<String> {
            val out = ArrayList<String>()
            try {
                for (nif in NetworkInterface.getNetworkInterfaces()) {
                    if (!nif.isUp || nif.isLoopback) continue
                    for (a in nif.inetAddresses) {
                        val ip = a.hostAddress ?: continue
                        if (ip.contains(':')) continue
                        if (isPrivate(ip)) out.add(ip)
                    }
                }
            } catch (_: Exception) {
            }
            return out.distinct()
        }

        private fun isPrivate(ip: String): Boolean {
            val p = ip.split('.')
            if (p.size != 4) return false
            val a = p[0].toIntOrNull() ?: return false
            val b = p[1].toIntOrNull() ?: return false
            return when (a) {
                10 -> true
                192 -> b == 168
                172 -> b in 16..31
                else -> false
            }
        }

        /** 本机 IP，拿不到返回 null（提示用户看系统设置）。 */
        fun bestLocalAddress(): String? = localAddresses().firstOrNull()
    }
}
