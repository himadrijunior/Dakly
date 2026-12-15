package cfd.invokeil.mail.data.remote.mcp

import cfd.invokeil.mail.core.common.AppError
import cfd.invokeil.mail.core.common.HttpCodeException
import cfd.invokeil.mail.core.network.Http
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.contentOrNull
import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import kotlinx.serialization.json.put
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.Request
import okhttp3.RequestBody.Companion.toRequestBody
import java.util.concurrent.atomic.AtomicInteger
import javax.inject.Inject
import javax.inject.Singleton

/**
 * Lightweight MCP (Model Context Protocol) Streamable HTTP client for
 * Mailflare's `/mcp` endpoint. Handles both `application/json` and
 * `text/event-stream` (SSE) JSON-RPC 2.0 responses, plus `Mcp-Session-Id`.
 */
@Singleton
class McpClient @Inject constructor(
    private val http: Http,
) {
    private val json = Http.json
    private val nextId = AtomicInteger(1)

    data class McpTool(
        val name: String,
        val description: String,
    )

    data class McpSession(
        val serverName: String,
        val serverVersion: String,
        val sessionId: String?,
        val tools: List<McpTool>,
    )

    suspend fun connectAndListTools(mcpUrl: String, bearerToken: String): McpSession {
        val cleanUrl = mcpUrl.trim().trimEnd('/')
        if (!cleanUrl.startsWith("https://")) {
            throw AppError.Validation("MCP server URL must start with https://")
        }
        if (bearerToken.isBlank()) {
            throw AppError.Validation("Enter your Admin MCP API key.")
        }

        val initPayload = buildJsonObject {
            put("jsonrpc", "2.0")
            put("id", nextId.getAndIncrement())
            put("method", "initialize")
            put(
                "params",
                buildJsonObject {
                    put("protocolVersion", "2025-03-26")
                    put("capabilities", buildJsonObject {})
                    put(
                        "clientInfo",
                        buildJsonObject {
                            put("name", "Dakly")
                            put("version", "0.1.5")
                        },
                    )
                },
            )
        }

        val (initObj, sessionId) = postJsonRpc(cleanUrl, bearerToken, sessionId = null, payload = initPayload)
        val result = initObj["result"]?.jsonObject
        val serverInfo = result?.get("serverInfo")?.jsonObject
        val serverName = serverInfo?.get("name")?.jsonPrimitive?.contentOrNull ?: "Mailflare MCP"
        val serverVersion = serverInfo?.get("version")?.jsonPrimitive?.contentOrNull ?: ""

        // Send notifications/initialized (best-effort per MCP spec)
        runCatching {
            val notif = buildJsonObject {
                put("jsonrpc", "2.0")
                put("method", "notifications/initialized")
            }
            postNotification(cleanUrl, bearerToken, sessionId, notif)
        }

        val toolsPayload = buildJsonObject {
            put("jsonrpc", "2.0")
            put("id", nextId.getAndIncrement())
            put("method", "tools/list")
            put("params", buildJsonObject {})
        }
        val (toolsObj, _) = postJsonRpc(cleanUrl, bearerToken, sessionId, toolsPayload)
        val toolsArr = toolsObj["result"]?.jsonObject?.get("tools")?.jsonArray ?: JsonArray(emptyList())
        val tools = toolsArr.mapNotNull { el ->
            val o = el as? JsonObject ?: return@mapNotNull null
            val name = o["name"]?.jsonPrimitive?.contentOrNull ?: return@mapNotNull null
            val desc = o["description"]?.jsonPrimitive?.contentOrNull ?: ""
            McpTool(name = name, description = desc)
        }

        return McpSession(
            serverName = serverName,
            serverVersion = serverVersion,
            sessionId = sessionId,
            tools = tools,
        )
    }

    suspend fun callTool(
        mcpUrl: String,
        bearerToken: String,
        sessionId: String?,
        toolName: String,
        arguments: JsonObject = buildJsonObject {},
    ): String {
        val cleanUrl = mcpUrl.trim().trimEnd('/')
        val payload = buildJsonObject {
            put("jsonrpc", "2.0")
            put("id", nextId.getAndIncrement())
            put("method", "tools/call")
            put(
                "params",
                buildJsonObject {
                    put("name", toolName)
                    put("arguments", arguments)
                },
            )
        }
        val (respObj, _) = postJsonRpc(cleanUrl, bearerToken, sessionId, payload)
        respObj["error"]?.jsonObject?.let { err ->
            val msg = err["message"]?.jsonPrimitive?.contentOrNull ?: "MCP tool error"
            throw AppError.UnexpectedResponse(msg)
        }
        val contentArr = respObj["result"]?.jsonObject?.get("content")?.jsonArray
        if (contentArr != null && contentArr.isNotEmpty()) {
            return contentArr.joinToString("\n") { item ->
                val o = item as? JsonObject
                o?.get("text")?.jsonPrimitive?.contentOrNull ?: item.toString()
            }
        }
        return respObj["result"]?.toString() ?: "{}"
    }

    private suspend fun postNotification(
        url: String,
        bearer: String,
        sessionId: String?,
        payload: JsonObject,
    ) = withContext(Dispatchers.IO) {
        val builder = Request.Builder()
            .url(url)
            .header("Authorization", "Bearer $bearer")
            .header("Content-Type", "application/json")
            .header("Accept", "application/json, text/event-stream")
            .post(payload.toString().toRequestBody("application/json".toMediaType()))
        if (!sessionId.isNullOrBlank()) {
            builder.header("Mcp-Session-Id", sessionId)
        }
        http.ok.newCall(builder.build()).execute().close()
    }

    private suspend fun postJsonRpc(
        url: String,
        bearer: String,
        sessionId: String?,
        payload: JsonObject,
    ): Pair<JsonObject, String?> = withContext(Dispatchers.IO) {
        val builder = Request.Builder()
            .url(url)
            .header("Authorization", "Bearer $bearer")
            .header("Content-Type", "application/json")
            .header("Accept", "application/json, text/event-stream")
            .post(payload.toString().toRequestBody("application/json".toMediaType()))
        if (!sessionId.isNullOrBlank()) {
            builder.header("Mcp-Session-Id", sessionId)
        }

        http.ok.newCall(builder.build()).execute().use { resp ->
            val respSession = resp.header("Mcp-Session-Id") ?: sessionId
            val rawBody = resp.body?.string().orEmpty()

            if (resp.code == 403 &&
                (resp.header("cf-mitigated")?.equals("challenge", ignoreCase = true) == true ||
                    (resp.header("server")?.equals("cloudflare", ignoreCase = true) == true &&
                        rawBody.contains("Just a moment")))
            ) {
                throw AppError.CloudflareBlocked(
                    "Cloudflare WAF blocked /mcp. Add /mcp to your WAF Skip rule alongside /jmap and /api/auth/device."
                )
            }
            if (resp.code == 401 || resp.code == 403) {
                throw AppError.Unauthorized("Admin MCP key was rejected (HTTP ${resp.code}). Check that the key is active.")
            }
            if (!resp.isSuccessful) {
                throw HttpCodeException(resp.code, rawBody)
            }

            val jsonText = extractJsonRpcBody(rawBody)
            val parsed = try {
                json.parseToJsonElement(jsonText).jsonObject
            } catch (_: Exception) {
                throw AppError.UnexpectedResponse("MCP server returned non-JSON response.")
            }
            parsed["error"]?.jsonObject?.let { err ->
                val msg = err["message"]?.jsonPrimitive?.contentOrNull ?: "MCP error"
                throw AppError.UnexpectedResponse(msg)
            }
            parsed to respSession
        }
    }

    private fun extractJsonRpcBody(raw: String): String {
        val trimmed = raw.trim()
        if (trimmed.startsWith("{")) return trimmed
        // Streamable HTTP may reply as SSE (`event: message\ndata: {...}`)
        val dataLines = trimmed.lines()
            .filter { it.startsWith("data:") }
            .map { it.removePrefix("data:").trim() }
            .filter { it.startsWith("{") }
        return dataLines.lastOrNull() ?: trimmed
    }
}
