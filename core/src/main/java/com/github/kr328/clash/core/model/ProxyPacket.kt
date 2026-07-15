package com.github.kr328.clash.core.model

import android.os.Parcel
import android.os.Parcelable
import com.github.kr328.clash.core.serialization.Parcels
import kotlinx.serialization.Serializable

@Serializable
data class ProxyPacket(val mode: String, val proxies: Map<Int, Proxy>): Parcelable {
    @Serializable
    data class Proxy(val name: String, val type: Type, val now: Int, val all: Set<Int>, val delay: Long)

    enum class Type {
        SELECT,
        URL_TEST,
        FALLBACK,
        DIRECT,
        REJECT,
        SHADOWSOCKS,
        SNELL,
        SOCKS5,
        HTTP,
        VMESS,
        LOAD_BALANCE,
        RELAY,
        VLESS,
        TROJAN,
        HYSTERIA,
        HYSTERIA2,
        WIRE_GUARD,
        TUIC,
        COMPATIBLE,
        PASS,
        PASS_RULE,
        REJECT_DROP,
        UNKNOWN;

        override fun toString(): String {
            return when ( this ) {
                SELECT -> "Select"
                URL_TEST -> "UrlTest"
                FALLBACK -> "Fallback"
                DIRECT -> "Direct"
                REJECT -> "Reject"
                SHADOWSOCKS -> "Shadowsocks"
                SNELL -> "Snell"
                SOCKS5 -> "Socks5"
                HTTP -> "HTTP"
                VMESS -> "Vmess"
                LOAD_BALANCE -> "LoadBalance"
                RELAY -> "Relay"
                VLESS -> "Vless"
                TROJAN -> "Trojan"
                HYSTERIA -> "Hysteria"
                HYSTERIA2 -> "Hysteria2"
                WIRE_GUARD -> "WireGuard"
                TUIC -> "Tuic"
                COMPATIBLE -> "Compatible"
                PASS -> "Pass"
                PASS_RULE -> "PassRule"
                REJECT_DROP -> "RejectDrop"
                UNKNOWN -> "Unknown"
            }
        }
    }

    companion object {
        private const val TYPE_SELECT = "Selector"
        private const val TYPE_URL_TEST = "URLTest"
        private const val TYPE_FALLBACK = "Fallback"
        private const val TYPE_DIRECT = "Direct"
        private const val TYPE_REJECT = "Reject"
        private const val TYPE_SHADOWSOCKS = "Shadowsocks"
        private const val TYPE_SNELL = "Snell"
        private const val TYPE_SOCKS5 = "Socks5"
        private const val TYPE_HTTP = "Http"
        private const val TYPE_VMESS = "Vmess"
        private const val TYPE_LOAD_BALANCE = "LoadBalance"
        private const val TYPE_RELAY = "Relay"
        private const val TYPE_VLESS = "Vless"
        private const val TYPE_TROJAN = "Trojan"
        private const val TYPE_HYSTERIA = "Hysteria"
        private const val TYPE_HYSTERIA2 = "Hysteria2"
        private const val TYPE_WIRE_GUARD = "WireGuard"
        private const val TYPE_TUIC = "Tuic"
        private const val TYPE_COMPATIBLE = "Compatible"
        private const val TYPE_PASS = "Pass"
        private const val TYPE_PASS_RULE = "PassRule"
        private const val TYPE_REJECT_DROP = "RejectDrop"
        private const val TYPE_UNKNOWN = "Unknown"

        fun fromRawProxy(rawProxy: RawProxyPacket): ProxyPacket {
            val nameToId = rawProxy.proxies.keys.withIndex().associate { it.value to it.index + 1 }

            com.github.kr328.clash.core.utils.Log.i("fromRawProxy: raw proxy count=${rawProxy.proxies.size}, mode=${rawProxy.mode}")

            val proxies = rawProxy.proxies.map { entry ->
                val proxyName = entry.key
                val proxyType = entry.value.type
                val proxyAll = entry.value.all
                val proxyNow = entry.value.now
                
                com.github.kr328.clash.core.utils.Log.i("fromRawProxy: proxy name=$proxyName, type=$proxyType, all=$proxyAll, now=$proxyNow")

                val type = when ( proxyType ) {
                    TYPE_SELECT -> Type.SELECT
                    TYPE_URL_TEST -> Type.URL_TEST
                    TYPE_FALLBACK -> Type.FALLBACK
                    TYPE_DIRECT -> Type.DIRECT
                    TYPE_REJECT -> Type.REJECT
                    TYPE_SHADOWSOCKS -> Type.SHADOWSOCKS
                    TYPE_SNELL -> Type.SNELL
                    TYPE_SOCKS5 -> Type.SOCKS5
                    TYPE_HTTP -> Type.HTTP
                    TYPE_VMESS -> Type.VMESS
                    TYPE_LOAD_BALANCE -> Type.LOAD_BALANCE
                    TYPE_RELAY -> Type.RELAY
                    TYPE_VLESS -> Type.VLESS
                    TYPE_TROJAN -> Type.TROJAN
                    TYPE_HYSTERIA -> Type.HYSTERIA
                    TYPE_HYSTERIA2 -> Type.HYSTERIA2
                    TYPE_WIRE_GUARD -> Type.WIRE_GUARD
                    TYPE_TUIC -> Type.TUIC
                    TYPE_COMPATIBLE -> Type.COMPATIBLE
                    TYPE_PASS -> Type.PASS
                    TYPE_PASS_RULE -> Type.PASS_RULE
                    TYPE_REJECT_DROP -> Type.REJECT_DROP
                    TYPE_UNKNOWN -> Type.UNKNOWN
                    else -> {
                        com.github.kr328.clash.core.utils.Log.w("Unknown proxy type: $proxyType")
                        Type.UNKNOWN
                    }
                }

                val now = nameToId[proxyNow] ?: 0
                val all = mutableSetOf<Int>()
                for (proxyNameInAll in proxyAll) {
                    val id = nameToId[proxyNameInAll]
                    if (id != null) {
                        all.add(id)
                    } else {
                        com.github.kr328.clash.core.utils.Log.w("fromRawProxy: proxy $proxyNameInAll not found in nameToId, skipping")
                    }
                }
                val delay = entry.value.history.firstOrNull()?.delay ?: 0

                val proxyId = nameToId[proxyName]
                if (proxyId == null) {
                    com.github.kr328.clash.core.utils.Log.w("fromRawProxy: proxy $proxyName not found in nameToId, skipping")
                    return@map null
                }
                
                com.github.kr328.clash.core.utils.Log.i("fromRawProxy: created proxy id=$proxyId, name=$proxyName, type=$type, now=$now, all size=${all.size}")

                proxyId to Proxy(proxyName, type, now, all, delay)
            }.filterNotNull()

            return ProxyPacket(rawProxy.mode, proxies.toMap())
        }

        @JvmField
        val CREATOR = object: Parcelable.Creator<ProxyPacket> {
            override fun createFromParcel(parcel: Parcel): ProxyPacket {
                return Parcels.load(serializer(), parcel)
            }

            override fun newArray(size: Int): Array<ProxyPacket?> {
                return arrayOfNulls(size)
            }
        }
    }

    override fun writeToParcel(parcel: Parcel, flags: Int) {
        Parcels.dump(serializer(), this, parcel)
    }

    override fun describeContents(): Int {
        return 0
    }
}