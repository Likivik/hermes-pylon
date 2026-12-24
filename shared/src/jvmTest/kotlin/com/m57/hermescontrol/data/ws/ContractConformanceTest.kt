package com.m57.hermescontrol.data.ws

import kotlinx.serialization.descriptors.PrimitiveKind
import kotlinx.serialization.descriptors.SerialDescriptor
import kotlinx.serialization.descriptors.SerialKind
import kotlinx.serialization.descriptors.StructureKind
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import java.io.File
import kotlin.test.Test
import kotlin.test.assertTrue

/**
 * Checks Pylon's Kotlin models against the declared part of Hermes' vendored WS contract.
 *
 * This does not replace capture decoding: OpenRPC marks some structures
 * `additionalProperties: true` and omits fields that the gateway actually emits (for example
 * the project-tree branch fields). Those undeclared fields are covered by decode tests over
 * captured payloads; this test guards declared properties, especially primitive kinds.
 */
class ContractConformanceTest {
    private val json = Json { ignoreUnknownKeys = true }

    private fun repoRoot(): File {
        var dir = File(System.getProperty("user.dir")).absoluteFile
        while (!File(dir, "settings.gradle.kts").exists()) {
            dir = dir.parentFile ?: error("cannot find repository root from ${System.getProperty("user.dir")}")
        }
        return dir
    }

    private fun openRpc(): JsonObject {
        val file = File(repoRoot(), "tools/contracts/vendor/openrpc.json")
        return json.parseToJsonElement(file.readText()).jsonObject
    }

    private fun methodSchema(
        openrpc: JsonObject,
        method: String,
        part: String,
    ): JsonObject {
        val methodObject =
            openrpc["methods"]
                ?.jsonArray
                ?.map { it.jsonObject }
                ?.firstOrNull { it["name"]?.jsonPrimitive?.content == method }
                ?: error("missing OpenRPC method $method")
        return methodObject[part]?.jsonObject?.get("schema")?.jsonObject
            ?: error("$method has no $part schema")
    }

    private fun component(
        openrpc: JsonObject,
        name: String,
    ): JsonObject =
        openrpc["components"]
            ?.jsonObject
            ?.get("schemas")
            ?.jsonObject
            ?.get(name)
            ?.jsonObject
            ?: error("missing OpenRPC component schema $name")

    private fun resolve(
        openrpc: JsonObject,
        schema: JsonObject,
        path: String,
    ): JsonObject {
        val ref = schema["\$ref"]?.jsonPrimitive?.content ?: return schema
        val prefix = "#/components/schemas/"
        assertTrue(ref.startsWith(prefix), "$path: unsupported \$ref $ref")
        return component(openrpc, ref.removePrefix(prefix))
    }

    private fun nonNullSchema(schema: JsonObject): JsonObject {
        val branches = schema["anyOf"] as? JsonArray ?: return schema
        val nonNull =
            branches
                .map { it.jsonObject }
                .filterNot { it["type"]?.jsonPrimitive?.content == "null" }
        return when (nonNull.size) {
            1 -> nonNull.single()
            else -> error("expected one non-null anyOf branch, got ${nonNull.size}")
        }
    }

    private fun schemaTypes(schema: JsonObject): Set<String> {
        val type = schema["type"]?.jsonPrimitive?.content
        if (type != null) return setOf(type)
        val primitiveTypes = mutableSetOf<String>()
        for (branch in schema["anyOf"] as? JsonArray ?: return emptySet()) {
            val branchObject = branch.jsonObject
            branchObject["type"]?.jsonPrimitive?.content?.takeIf { it != "null" }?.let {
                primitiveTypes.add(it)
            }
            if (branchObject["\$ref"] != null) primitiveTypes.add("ref")
        }
        return primitiveTypes
    }

    private fun assertKindMatches(
        descriptor: SerialDescriptor,
        schema: JsonObject,
        path: String,
    ) {
        if (descriptor.kind == SerialKind.CONTEXTUAL) return
        val types = schemaTypes(schema)
        val primitive = descriptor.kind as? PrimitiveKind
        if (primitive != null) {
            val expected =
                when (primitive) {
                    PrimitiveKind.STRING -> "string"
                    PrimitiveKind.INT, PrimitiveKind.LONG, PrimitiveKind.BYTE, PrimitiveKind.SHORT -> "integer"
                    PrimitiveKind.DOUBLE, PrimitiveKind.FLOAT -> "number"
                    PrimitiveKind.BOOLEAN -> "boolean"
                    PrimitiveKind.CHAR -> "string"
                }
            assertTrue(
                expected in types,
                "$path: descriptor primitive $primitive expects $expected, schema has $types",
            )
        }
    }

    private fun assertDescriptorMatches(
        openrpc: JsonObject,
        descriptor: SerialDescriptor,
        schema: JsonObject,
        path: String,
    ) {
        val resolved = nonNullSchema(resolve(openrpc, schema, path))
        when (descriptor.kind) {
            is PrimitiveKind -> assertKindMatches(descriptor, resolved, path)
            is StructureKind.LIST -> {
                assertTrue("array" in schemaTypes(resolved), "$path: expected array, schema $resolved")
                val items = resolved["items"]?.jsonObject ?: return
                val element = descriptor.getElementDescriptor(0)
                assertDescriptorMatches(openrpc, element, items, "$path[]")
            }
            is StructureKind.CLASS, is StructureKind.OBJECT -> {
                val properties = resolved["properties"]?.jsonObject ?: return
                val allowsExtra = resolved["additionalProperties"]?.jsonPrimitive?.content != "false"
                for (index in 0 until descriptor.elementsCount) {
                    val name = descriptor.getElementName(index)
                    val property = properties[name]
                    if (property == null) {
                        assertTrue(
                            allowsExtra,
                            "$path.$name: Pylon has field absent from OpenRPC and schema forbids extras",
                        )
                        continue
                    }
                    assertDescriptorMatches(
                        openrpc,
                        descriptor.getElementDescriptor(index),
                        property.jsonObject,
                        "$path.$name",
                    )
                }
            }
            else -> Unit
        }
    }

    @Test
    fun `projects tree model matches declared OpenRPC schema types`() {
        val openrpc = openRpc()
        val schema = methodSchema(openrpc, "projects.tree", "result")
        assertDescriptorMatches(
            openrpc,
            ProjectTree.serializer().descriptor,
            schema,
            "projects.tree.result",
        )
    }
}
