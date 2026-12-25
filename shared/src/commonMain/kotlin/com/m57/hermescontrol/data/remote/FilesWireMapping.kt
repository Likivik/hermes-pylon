package com.m57.hermescontrol.data.remote

import com.m57.hermescontrol.data.model.ManagedFileActionResponse
import com.m57.hermescontrol.data.model.ManagedFileEntry
import com.m57.hermescontrol.data.model.ManagedFileRead
import com.m57.hermescontrol.data.model.ManagedFilesListResponse
import com.m57.hermescontrol.data.remote.generated.CreateManagedDirectoryApiFilesMkdirPostResponse
import com.m57.hermescontrol.data.remote.generated.CreateManagedDirectoryApiFilesMkdirPostResponseEntry
import com.m57.hermescontrol.data.remote.generated.DeleteManagedFileApiFilesDeleteResponse
import com.m57.hermescontrol.data.remote.generated.ListManagedFilesApiFilesGetResponse
import com.m57.hermescontrol.data.remote.generated.ListManagedFilesApiFilesGetResponseEntriesItem
import com.m57.hermescontrol.data.remote.generated.ReadManagedFileApiFilesReadGetResponse
import com.m57.hermescontrol.data.remote.generated.UploadManagedFileApiFilesUploadPostResponse
import com.m57.hermescontrol.data.remote.generated.UploadManagedFileApiFilesUploadPostResponseEntry
import com.m57.hermescontrol.data.remote.generated.UploadManagedFileStreamApiFilesUploadStreamPostResponse
import com.m57.hermescontrol.data.remote.generated.UploadManagedFileStreamApiFilesUploadStreamPostResponseEntry
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonNull
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.contentOrNull
import kotlinx.serialization.json.doubleOrNull
import kotlinx.serialization.json.longOrNull

/** Explicit wire → domain boundary for managed-files responses. */
internal fun ListManagedFilesApiFilesGetResponse.toDomain(): ManagedFilesListResponse =
    ManagedFilesListResponse(
        path = path.orEmpty(),
        parent = parent.asStringOrNull(),
        entries = entries.orEmpty().map { it.toDomain() },
        root = root,
        lockedRoot = lockedRoot,
        canChangePath = canChangePath ?: false,
    )

private fun ListManagedFilesApiFilesGetResponseEntriesItem.toDomain(): ManagedFileEntry =
    ManagedFileEntry(
        name = name.orEmpty(),
        path = path.orEmpty(),
        isDirectory = isDirectory ?: false,
        size = size,
        mtime = mtime,
        mimeType = mimeType,
    )

internal fun ReadManagedFileApiFilesReadGetResponse.toDomain(): ManagedFileRead =
    ManagedFileRead(
        name = name.orEmpty(),
        path = path.orEmpty(),
        size = size ?: 0,
        mimeType = mimeType ?: "application/octet-stream",
        dataUrl = dataUrl.orEmpty(),
        root = root,
        lockedRoot = lockedRoot,
        canChangePath = canChangePath ?: false,
    )

internal fun UploadManagedFileApiFilesUploadPostResponse.toDomain(): ManagedFileActionResponse =
    ManagedFileActionResponse(
        ok = ok ?: false,
        path = path,
        entry = entry?.toDomain(),
        root = root,
        lockedRoot = lockedRoot,
        canChangePath = canChangePath ?: false,
    )

private fun UploadManagedFileApiFilesUploadPostResponseEntry.toDomain(): ManagedFileEntry =
    ManagedFileEntry(
        name = name.orEmpty(),
        path = path.orEmpty(),
        isDirectory = isDirectory ?: false,
        size = size,
        mtime = mtime,
        mimeType = mimeType,
    )

internal fun CreateManagedDirectoryApiFilesMkdirPostResponse.toDomain(): ManagedFileActionResponse =
    ManagedFileActionResponse(
        ok = ok ?: false,
        path = path,
        entry = entry?.toDomain(),
        root = root,
        lockedRoot = lockedRoot,
        canChangePath = canChangePath ?: false,
    )

private fun CreateManagedDirectoryApiFilesMkdirPostResponseEntry.toDomain(): ManagedFileEntry =
    ManagedFileEntry(
        name = name.orEmpty(),
        path = path.orEmpty(),
        isDirectory = isDirectory ?: false,
        size = size.asLongOrNull(),
        mtime = mtime,
        mimeType = mimeType.asStringOrNull(),
    )

internal fun DeleteManagedFileApiFilesDeleteResponse.toDomain(): ManagedFileActionResponse =
    ManagedFileActionResponse(
        ok = ok ?: false,
        path = path,
        root = root,
        lockedRoot = lockedRoot,
        canChangePath = canChangePath ?: false,
    )

internal fun UploadManagedFileStreamApiFilesUploadStreamPostResponse.toDomain(): ManagedFileActionResponse =
    ManagedFileActionResponse(
        ok = ok ?: false,
        path = path,
        entry = entry?.toDomain(),
        root = root,
        lockedRoot = lockedRoot,
        canChangePath = canChangePath ?: false,
    )

private fun UploadManagedFileStreamApiFilesUploadStreamPostResponseEntry.toDomain(): ManagedFileEntry =
    ManagedFileEntry(
        name = name.orEmpty(),
        path = path.orEmpty(),
        isDirectory = isDirectory ?: false,
        size = size,
        mtime = mtime,
        mimeType = mimeType,
    )

private fun JsonElement?.asStringOrNull(): String? =
    when (this) {
        null, JsonNull -> null
        is JsonPrimitive -> if (isString) content else contentOrNull
        else -> null
    }

private fun JsonElement?.asLongOrNull(): Long? =
    when (this) {
        null, JsonNull -> null
        is JsonPrimitive -> longOrNull ?: doubleOrNull?.toLong()
        else -> null
    }
