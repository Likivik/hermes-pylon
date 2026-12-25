package com.m57.hermescontrol.data.ws.rpc

import com.m57.hermescontrol.data.remote.HermesJson
import com.m57.hermescontrol.data.ws.WsMethods
import kotlinx.serialization.KSerializer
import kotlinx.serialization.descriptors.SerialDescriptor
import kotlinx.serialization.encoding.Decoder
import kotlinx.serialization.encoding.Encoder
import kotlinx.serialization.json.JsonDecoder
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonEncoder
import kotlinx.serialization.json.decodeFromJsonElement
import com.m57.hermescontrol.data.ws.rpc.generated.ClarifyRespondParams as WireClarifyRespondParams
import com.m57.hermescontrol.data.ws.rpc.generated.PromptResponseResult as WirePromptResponseResult

/**
 * Wire-facing adapter for domain-shaped endpoints: the generated endpoint owns the wire DTO and
 * serializer; the explicit mapper converts between generated wire types and hand-written domain
 * types. The serializer descriptor stays the generated wire descriptor so conformance checks see
 * the gateway shape, not a duplicate manual schema.
 */
internal fun <P, W, R, WR> mappedEndpoint(
    wire: RpcEndpoint<W, WR>,
    encode: (P) -> W,
    decode: (WR) -> R,
    paramFields: Set<String>? = null,
): RpcEndpoint<P, R> =
    RpcEndpoint(
        method = wire.method,
        paramsSerializer = mappedParamsSerializer(wire.paramsSerializer, encode),
        resultSerializer = mappedResultSerializer(wire.resultSerializer, decode),
        emittedParamFields = paramFields,
    )

/** Adapter for endpoints whose domain result is intentionally raw JSON (explicit raw seam). */
internal fun <P, W, WR> mappedRawEndpoint(
    wire: RpcEndpoint<W, WR>,
    encode: (P) -> W,
    paramFields: Set<String>? = null,
): RpcEndpoint<P, JsonElement> =
    RpcEndpoint(
        method = wire.method,
        paramsSerializer = mappedParamsSerializer(wire.paramsSerializer, encode),
        resultSerializer = JsonElement.serializer(),
        emittedParamFields = paramFields,
    )

/** clarify.respond is absent from the vendored OpenRPC methods but present on the live gateway. */
internal fun clarifyRespondEndpoint(): RpcEndpoint<ClarifyRespondParams, PromptResponseResult> =
    RpcEndpoint(
        method = WsMethods.CLARIFY_RESPOND,
        paramsSerializer =
            mappedParamsSerializer(WireClarifyRespondParams.serializer(), ClarifyRespondParams::toWire),
        resultSerializer =
            mappedResultSerializer(
                WirePromptResponseResult.serializer(),
                WirePromptResponseResult::toDomain,
            ),
        emittedParamFields = setOf("session_id", "execution_generation", "prompt_id", "answer"),
    )

internal fun <P, W> mappedParamsSerializer(
    wireSerializer: KSerializer<W>,
    encode: (P) -> W,
): KSerializer<P> =
    object : KSerializer<P> {
        override val descriptor: SerialDescriptor = wireSerializer.descriptor

        override fun serialize(
            encoder: Encoder,
            value: P,
        ) {
            val jsonEncoder = encoder as? JsonEncoder ?: error("mapped params require a JSON encoder")
            val wireValue = encode(value)
            jsonEncoder.encodeJsonElement(HermesJson.instance.encodeToJsonElement(wireSerializer, wireValue))
        }

        override fun deserialize(decoder: Decoder): P = error("mapped params are write-only")
    }

internal fun <W, R> mappedResultSerializer(
    wireSerializer: KSerializer<W>,
    decode: (W) -> R,
): KSerializer<R> =
    object : KSerializer<R> {
        override val descriptor: SerialDescriptor = wireSerializer.descriptor

        override fun serialize(
            encoder: Encoder,
            value: R,
        ) {
            error("mapped results are read-only")
        }

        override fun deserialize(decoder: Decoder): R {
            val jsonDecoder = decoder as? JsonDecoder ?: error("mapped results require a JSON decoder")
            val element = jsonDecoder.decodeJsonElement()
            return decode(HermesJson.instance.decodeFromJsonElement(wireSerializer, element))
        }
    }
