package com.m57.hermescontrol.data.model
import kotlinx.serialization.Serializable

data class MemoryResponse(
    val active: String? = null,
    val builtin_files: BuiltinFileSizes? = null,
)

data class BuiltinFileSizes(
    val memory: Long? = null,
    val user: Long? = null,
)

@Serializable
data class MemoryResetRequest(
    val target: String = "all",
)

@Serializable
data class MemoryResetResponse(
    val ok: Boolean = false,
    val deleted: List<String> = emptyList(),
)
