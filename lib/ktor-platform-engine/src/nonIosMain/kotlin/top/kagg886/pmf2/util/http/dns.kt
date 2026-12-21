package top.kagg886.pmf2.util.http

import okhttp3.Dns
import java.net.InetAddress

internal fun Dns.interceptor(lookup: (String, List<InetAddress>) -> List<InetAddress>): Dns =
    Dns { hostname ->
        val result = lookup(hostname)
        return@Dns lookup(hostname, result)
    }
