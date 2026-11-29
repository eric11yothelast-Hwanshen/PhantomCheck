package com.phantom.checker.desktop

import com.google.gson.JsonDeserializationContext
import com.google.gson.JsonDeserializer
import com.google.gson.JsonElement
import com.google.gson.JsonObject
import com.google.gson.JsonSerializationContext
import com.google.gson.JsonSerializer
import com.phantom.checker.shared.ChatSendReq
import java.lang.reflect.Type

/**
 * #608 `ChatSendReq.referencedMessageIds` 空值序列化省略：
 * Gson 預設會把空集合寫成 `[]`，舊版手機端雖可忽略，但規格要求「無引用時欄位不出現」，
 * 因此以專用序列化器輸出（非空才寫入）。反序列化保留一般行為，避免未來欄位擴充被吃掉。
 */
internal object ChatSendReqJsonAdapter : JsonSerializer<ChatSendReq>, JsonDeserializer<ChatSendReq> {
    override fun serialize(src: ChatSendReq, typeOfSrc: Type, context: JsonSerializationContext): JsonElement {
        val obj = JsonObject()
        obj.addProperty("text", src.text)
        obj.addProperty("sessionId", src.sessionId)
        if (src.referencedMessageIds.isNotEmpty()) {
            obj.add("referencedMessageIds", context.serialize(src.referencedMessageIds))
        }
        if (src.imageDataUri.isNotBlank()) {
            obj.addProperty("imageDataUri", src.imageDataUri)
        }
        return obj
    }

    override fun deserialize(json: JsonElement, typeOfT: Type, context: JsonDeserializationContext): ChatSendReq {
        val obj = json.asJsonObject
        val ids = obj.getAsJsonArray("referencedMessageIds")
            ?.mapNotNull { runCatching { it.asLong }.getOrNull() }
            ?.filter { it > 0L }
            .orEmpty()
        return ChatSendReq(
            text = obj.get("text")?.takeIf { !it.isJsonNull }?.asString.orEmpty(),
            sessionId = obj.get("sessionId")?.takeIf { !it.isJsonNull }?.asLong ?: 0L,
            referencedMessageIds = ids,
            imageDataUri = obj.get("imageDataUri")?.takeIf { !it.isJsonNull }?.asString.orEmpty()
        )
    }
}
