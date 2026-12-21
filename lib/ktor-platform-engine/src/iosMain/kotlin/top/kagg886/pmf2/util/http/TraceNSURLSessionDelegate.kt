package top.kagg886.pmf2.util.http

import io.ktor.client.engine.darwin.KtorNSURLSessionDelegate
import kotlinx.cinterop.ExperimentalForeignApi
import kotlinx.cinterop.UnsafeNumber
import platform.Foundation.*
import platform.darwin.*
import top.kagg886.pmf2.util.asTaggedLogger

internal class TraceNSURLSessionDelegate(private val delegate: KtorNSURLSessionDelegate) : NSObject(),
    NSURLSessionDataDelegateProtocol, NSURLSessionWebSocketDelegateProtocol {
    private val logger = "TraceNSURLSessionDelegate".asTaggedLogger

    override fun URLSession(
        session: NSURLSession,
        task: NSURLSessionTask,
        didFinishCollectingMetrics: NSURLSessionTaskMetrics,
    ) {
        collectMetric(didFinishCollectingMetrics)
    }

    override fun URLSession(
        session: NSURLSession,
        dataTask: NSURLSessionDataTask,
        didReceiveData: NSData,
    ) {
        delegate.URLSession(session, dataTask, didReceiveData)
    }

    override fun URLSession(
        session: NSURLSession,
        task: NSURLSessionTask,
        didCompleteWithError: NSError?,
    ) {
        delegate.URLSession(session, task, didCompleteWithError)
    }

    override fun URLSession(
        session: NSURLSession,
        task: NSURLSessionTask,
        willPerformHTTPRedirection: NSHTTPURLResponse,
        newRequest: NSURLRequest,
        completionHandler: (NSURLRequest?) -> Unit,
    ) {
        delegate.URLSession(session, task, willPerformHTTPRedirection, newRequest, completionHandler)
    }

    override fun URLSession(
        session: NSURLSession,
        task: NSURLSessionTask,
        didReceiveChallenge: NSURLAuthenticationChallenge,
        completionHandler: (NSURLSessionAuthChallengeDisposition, NSURLCredential?) -> Unit,
    ) {
        delegate.URLSession(session, task, didReceiveChallenge, completionHandler)
    }

    override fun URLSession(
        session: NSURLSession,
        webSocketTask: NSURLSessionWebSocketTask,
        didOpenWithProtocol: String?,
    ) {
        delegate.URLSession(session, webSocketTask, didOpenWithProtocol)
    }

    override fun URLSession(
        session: NSURLSession,
        webSocketTask: NSURLSessionWebSocketTask,
        didCloseWithCode: NSURLSessionWebSocketCloseCode,
        reason: NSData?,
    ) {
        delegate.URLSession(session, webSocketTask, didCloseWithCode, reason)
    }

    @Suppress("UNCHECKED_CAST")
    @OptIn(ExperimentalForeignApi::class, UnsafeNumber::class)
    private fun collectMetric(metrics: NSURLSessionTaskMetrics) {
        val interval = metrics.taskInterval
        val transactions = metrics.transactionMetrics as List<NSURLSessionTaskTransactionMetrics>

        fun milliseconds(seconds: Double): String = "${kotlin.math.round(seconds * 10_000) / 10}ms"

        fun offset(date: NSDate): String {
            val seconds = date.timeIntervalSinceDate(interval.startDate)
            return if (seconds < 0) milliseconds(seconds) else "+${milliseconds(seconds)}"
        }

        fun StringBuilder.property(name: String, value: Any?) {
            if (value != null) appendLine("        $name=$value")
        }

        fun StringBuilder.bytes(name: String, count: Long) {
            property(name, "${count}B")
        }

        fun StringBuilder.tlsProperties(transaction: NSURLSessionTaskTransactionMetrics) {
            val version = transaction.negotiatedTLSProtocolVersion?.unsignedIntValue?.toString(16)
            val cipherSuite = transaction.negotiatedTLSCipherSuite?.unsignedIntValue?.toString(16)
            property("negotiatedTLSProtocolVersion", version?.let { "0x$it" })
            property("negotiatedTLSCipherSuite", cipherSuite?.let { "0x$it" })
        }

        val url = transactions.firstOrNull()?.request?.URL?.absoluteString ?: "UNKNOWN"
        val status = (transactions.lastOrNull()?.response as? NSHTTPURLResponse)?.statusCode
        val result = status?.toString() ?: "FAILED"

        val message = buildString {
            appendLine("$url $result ${milliseconds(interval.duration)}")
            transactions.forEachIndexed { index, transaction ->
                appendLine("TASK $index:")
                var stageIndex = 0

                fun heading(name: String) {
                    stageIndex += 1
                    appendLine("    $stageIndex. $name")
                }

                fun stage(name: String, start: NSDate?, end: NSDate?, details: (NSDate, NSDate) -> Unit) {
                    if (start == null || end == null) return
                    val seconds = end.timeIntervalSinceDate(start)
                    if (seconds < 0) return
                    heading("$name ${milliseconds(seconds)}")
                    details(start, end)
                }

                stage("DNS OK", transaction.domainLookupStartDate, transaction.domainLookupEndDate) { start, end ->
                    property("domainLookupStartDate", offset(start))
                    property("domainLookupEndDate", offset(end))
                    property(
                        "domainResolutionProtocol",
                        transaction.domainResolutionProtocol.name.removePrefix("NSURLSessionTaskMetricsDomainResolutionProtocol"),
                    )
                }

                // Foundation's connect interval includes the TLS handshake.
                stage("CONNECT OK", transaction.connectStartDate, transaction.connectEndDate) { start, end ->
                    property("connectStartDate", offset(start))
                    property("connectEndDate", offset(end))
                }

                stage("TLS OK", transaction.secureConnectionStartDate, transaction.secureConnectionEndDate) { start, end ->
                    property("secureConnectionStartDate", offset(start))
                    property("secureConnectionEndDate", offset(end))
                    tlsProperties(transaction)
                }

                stage("REQUEST OK", transaction.requestStartDate, transaction.requestEndDate) { start, end ->
                    property("requestStartDate", offset(start))
                    property("requestEndDate", offset(end))
                    bytes("countOfRequestHeaderBytesSent", transaction.countOfRequestHeaderBytesSent)
                    bytes("countOfRequestBodyBytesBeforeEncoding", transaction.countOfRequestBodyBytesBeforeEncoding)
                    bytes("countOfRequestBodyBytesSent", transaction.countOfRequestBodyBytesSent)
                }

                stage("WAIT_FIRST_BYTE", transaction.requestEndDate, transaction.responseStartDate) { _, _ -> }

                stage("RESPONSE OK", transaction.responseStartDate, transaction.responseEndDate) { start, end ->
                    property("responseStartDate", offset(start))
                    property("responseEndDate", offset(end))
                    bytes("countOfResponseHeaderBytesReceived", transaction.countOfResponseHeaderBytesReceived)
                    bytes("countOfResponseBodyBytesReceived", transaction.countOfResponseBodyBytesReceived)
                    bytes("countOfResponseBodyBytesAfterDecoding", transaction.countOfResponseBodyBytesAfterDecoding)

                    heading("NETWORK")
                    property("networkProtocolName", transaction.networkProtocolName)
                    property("localAddress", transaction.localAddress)
                    property("localPort", transaction.localPort)
                    property("remoteAddress", transaction.remoteAddress)
                    property("remotePort", transaction.remotePort)
                    property("proxyConnection", transaction.proxyConnection)
                    property("reusedConnection", transaction.reusedConnection)
                    property("multipath", transaction.multipath)
                    property("cellular", transaction.cellular)
                    property("expensive", transaction.expensive)
                    property("constrained", transaction.constrained)
                    if (transaction.secureConnectionStartDate == null || transaction.secureConnectionEndDate == null) {
                        tlsProperties(transaction)
                    }

                    heading("TRANSACTION")
                    val request = transaction.request
                    val requestUrl = request.URL?.absoluteString
                    val method = request.HTTPMethod
                    property("request", listOfNotNull(method, requestUrl).joinToString(" ").ifEmpty { null })
                    val response = transaction.response
                    val responseStatus = (response as? NSHTTPURLResponse)?.statusCode
                    property("response", responseStatus?.let { "HTTP $it" } ?: response?.URL?.absoluteString)
                    val fetchType = transaction.resourceFetchType.name.removePrefix("NSURLSessionTaskMetricsResourceFetchType")
                    property("resourceFetchType", fetchType.replaceFirstChar { it.lowercaseChar() })
                    property("fetchStartDate", transaction.fetchStartDate?.let(::offset))
                }
            }
        }
        logger.v(message.trimEnd())
    }
}
