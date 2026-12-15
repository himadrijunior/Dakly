package cfd.invokeil.mail.data.remote.jmap

import cfd.invokeil.mail.core.common.AppError
import cfd.invokeil.mail.core.common.normalize
import cfd.invokeil.mail.core.network.Http
import kotlinx.coroutines.channels.awaitClose
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.callbackFlow
import okhttp3.Request
import okhttp3.Response
import okhttp3.sse.EventSource
import okhttp3.sse.EventSourceListener
import okhttp3.sse.EventSources
import javax.inject.Inject
import javax.inject.Singleton

/**
 * Foreground event source: RFC 8620 push via {eventSourceUrl} while the app is
 * visible. Server events trigger expedited sync. This is the ONLY "push" in
 * v1 — no FCM (see DECISIONS.md: push deferred by design).
 */
@Singleton
class JmapEventSource @Inject constructor(
    private val http: Http,
) {
    data class JmapEvent(val type: String, val data: String)

    /**
     * Opens an SSE stream; emits decoded events. Flow ends when the client
     * cancels it (app goes to background).
     */
    fun events(url: String, authorization: String): Flow<JmapEvent> = callbackFlow {
        val request = Request.Builder()
            .url(url)
            .header("Authorization", authorization)
            .header("Accept", "text/event-stream")
            .build()

        val es: EventSource = EventSources.createFactory(http.ok).newEventSource(request, object : EventSourceListener() {
            override fun onOpen(eventSource: EventSource, response: Response) {
                // stream open — events will follow
            }

            override fun onEvent(eventSource: EventSource, id: String?, type: String?, data: String) {
                trySend(JmapEvent(type ?: "message", data))
            }

            override fun onClosed(eventSource: EventSource) {
                trySend(JmapEvent("closed", ""))
                close()
            }

            override fun onFailure(eventSource: EventSource, t: Throwable?, response: Response?) {
                if (response?.code == 401) {
                    trySend(JmapEvent("unauthorized", ""))
                }
                close()
            }
        })

        awaitClose {
            runCatching { es.cancel() }
        }
    }
}
