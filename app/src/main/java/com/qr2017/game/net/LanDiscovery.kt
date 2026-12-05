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
            // 房间名按 gameId 翻译：报文里只带 id（越短越不容易被 AP 丢掉）
            val room = Room(ip, part[2], gameName(part[2]))
            // 回调本来就是从读线程发出的；界面那边自己负责切主线程
            onFound(room)
        }
    }

    fun stop() {
        running = false
        try { sock?.close() } catch (_: Exception) {}
        sock = null
    }

    companion object {
        /**
         * 本机的局域网 IP（可能多个：Wi-Fi、热点、VPN、USB 共享）。
         *
         * 只保留**私有网段**的 IPv4 —— 公网地址对局域网联机毫无用处，
         * 而 `fe80::` 这类链路本地地址念给对方也没法用。
         *
         * **顺序有意义**：`wlan`/`ap` 开头的网卡排在最前。
         * 以前是直接按枚举顺序取，装了 VPN 或开着热点的手机上
         * 会先把 `10.x` 的 VPN 地址当成本机 IP 摆出来，
         * 对方照着输当然连不上 —— 而且这个错完全无声无息。
         */
        fun localAddresses(): List<String> {
            val ranked = ArrayList<Pair<Int, String>>()
            try {
                for (nif in NetworkInterface.getNetworkInterfaces()) {
                    if (!nif.isUp || nif.isLoopback) continue
                    val n = nif.name.lowercase()
                    // 0 = 无线/热点（最可能是对的），2 = 隧道类（VPN，基本不该给用户看），其余 1
                    val rank = when {
                        n.startsWith("wlan") || n.startsWith("ap") || n.startsWith("softap") -> 0
                        n.startsWith("tun") || n.startsWith("ppp") || n.startsWith("rmnet") -> 2
                        else -> 1
                    }
                    for (a in nif.inetAddresses) {
                        val ip = a.hostAddress ?: continue
                        if (ip.contains(':')) continue
                        if (isPrivate(ip)) ranked.add(rank to ip)
                    }
                }
            } catch (_: Exception) {
            }
            return ranked.sortedBy { it.first }.map { it.second }.distinct()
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

        /** 本机 IP，优先 Wi-Fi。拿不到返回 null（提示用户看系统设置）。 */
        fun bestLocalAddress(): String? = localAddresses().firstOrNull()

        /**
         * gameId → 给用户看的名字。
         *
         * 0.2.13 只有五子棋时这里是写死的 `"五子棋房间"`，
         * 再接第二个游戏就会把黑白棋的房间也标成五子棋 ——
         * 两人看着同一个名字点进去，结果是 BYE「游戏不一致」。
         */
        fun gameName(id: String): String = when (id) {
            "gomoku" -> "五子棋"
            "othello" -> "黑白棋"
            "connect4" -> "四子棋"
            "ataxx" -> "同化棋"
            "jungle" -> "斗兽棋"
            "draughts" -> "西洋跳棋"
            "xiangqi" -> "中国象棋"
            "chess" -> "国际象棋"
            "go" -> "迷你围棋"
            "morris" -> "米字棋"
            "dots" -> "点格棋"
            "mancala" -> "播棋"
            "checkers" -> "中国跳棋"
            "connect6" -> "六子棋"
            "quoridor" -> "步步围"
            "santorini" -> "圣托里尼"
            "army" -> "陆战棋"
            "banqi" -> "暗棋"
            "tictactoe" -> "井字棋"
            "hex" -> "六角棋"
            "amazons" -> "亚马逊棋"
            "pentago" -> "五格棋"
            else -> id
        }
    }
}
