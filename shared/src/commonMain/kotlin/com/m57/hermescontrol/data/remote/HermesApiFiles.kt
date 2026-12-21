package com.m57.hermescontrol.data.remote

import com.m57.hermescontrol.data.model.ManagedDirectoryCreate
import com.m57.hermescontrol.data.model.ManagedFileActionResponse
import com.m57.hermescontrol.data.model.ManagedFileDelete
import com.m57.hermescontrol.data.model.ManagedFileRead
import com.m57.hermescontrol.data.model.ManagedFileUpload
import com.m57.hermescontrol.data.model.ManagedFilesListResponse
import io.ktor.client.request.forms.MultiPartFormDataContent
import io.ktor.client.request.forms.formData
import io.ktor.http.ContentType
import io.ktor.http.Headers
import io.ktor.http.HttpHeaders

// ── managed files: typed requests ────────────────────────────────────────────────────────────

/** Request parameters for `GET /api/files`. */
internal data class ManagedFilesListRequest(
    val path: String? = null,
)

/** Request parameters for the single-path read/download routes. */
internal data class ManagedFilePathRequest(
    val path: String,
)

/** Request parameters for the multipart `POST /api/files/upload-stream` route. */
internal data class ManagedFileStreamUpload(
    val path: String,
    val overwrite: Boolean,
    val fileName: String,
    val content: ByteArray,
    val mimeType: String? = null,
)

/** Every typed managed-files-domain HTTP route. */
internal object FilesRoutes {
    val list =
        HttpRoute<ManagedFilesListRequest, ManagedFilesListResponse>(
            verb = HttpVerb.GET,
            pathTemplate = "/api/files",
            pathBuilder = { request -> queryPath("api/files", "path" to request.path) },
            resultSerializer = ManagedFilesListResponse.serializer(),
        )

    val read =
        HttpRoute<ManagedFilePathRequest, ManagedFileRead>(
            verb = HttpVerb.GET,
            pathTemplate = "/api/files/read",
            pathBuilder = { request -> queryPath("api/files/read", "path" to request.path) },
            resultSerializer = ManagedFileRead.serializer(),
        )

    /**
     * Raw bytes — the backend may send `application/octet-stream`, and parsing it as JSON would
     * corrupt the response. The whole file is buffered in memory; console clients should switch
     * to `bodyAsChannel()` for multi-hundred-MB media.
     */
    val download =
        HttpRoute<ManagedFilePathRequest, ByteArray>(
            verb = HttpVerb.GET,
            pathTemplate = "/api/files/download",
            pathBuilder = { request -> queryPath("api/files/download", "path" to request.path) },
            resultKind = HttpResultKind.BYTES,
        )

    val upload =
        HttpRoute<ManagedFileUpload, ManagedFileActionResponse>(
            verb = HttpVerb.POST,
            pathTemplate = "/api/files/upload",
            pathBuilder = { "api/files/upload" },
            resultSerializer = ManagedFileActionResponse.serializer(),
            bodyBuilder = { body -> HttpBody.Json(ManagedFileUpload.serializer(), body) },
        )

    val uploadStream =
        HttpRoute<ManagedFileStreamUpload, ManagedFileActionResponse>(
            verb = HttpVerb.POST,
            pathTemplate = "/api/files/upload-stream",
            pathBuilder = { "api/files/upload-stream" },
            resultSerializer = ManagedFileActionResponse.serializer(),
            bodyBuilder = { request -> HttpBody.Multipart(request.toMultipart()) },
        )

    val mkdir =
        HttpRoute<ManagedDirectoryCreate, ManagedFileActionResponse>(
            verb = HttpVerb.POST,
            pathTemplate = "/api/files/mkdir",
            pathBuilder = { "api/files/mkdir" },
            resultSerializer = ManagedFileActionResponse.serializer(),
            bodyBuilder = { body -> HttpBody.Json(ManagedDirectoryCreate.serializer(), body) },
        )

    /** Retrofit `@HTTP(method = "DELETE", hasBody = true)`. */
    val delete =
        HttpRoute<ManagedFileDelete, ManagedFileActionResponse>(
            verb = HttpVerb.DELETE,
            pathTemplate = "/api/files",
            pathBuilder = { "api/files" },
            resultSerializer = ManagedFileActionResponse.serializer(),
            bodyBuilder = { body -> HttpBody.Json(ManagedFileDelete.serializer(), body) },
        )

    val all: List<HttpRoute<*, *>> = listOf(list, read, download, upload, uploadStream, mkdir, delete)
}

/**
 * Multipart upload, mirroring `@Multipart` with `@Part("path")`, `@Part("overwrite")` and the file
 * part.
 *
 * The Retrofit types were JVM-only (`okhttp3.RequestBody`, `okhttp3.MultipartBody.Part`), so the
 * multiplatform port takes the bytes directly. That buffers the whole file; a streaming variant
 * would pass an `InputProvider` over a channel instead. `io.ktor.client.request.forms` ships inside
 * ktor-client-core, so no extra dependency is involved.
 */
private fun ManagedFileStreamUpload.toMultipart(): MultiPartFormDataContent =
    MultiPartFormDataContent(
        formData {
            append("path", path)
            append("overwrite", overwrite.toString())
            append(
                "file",
                content,
                Headers.build {
                    append(
                        HttpHeaders.ContentType,
                        mimeType ?: ContentType.Application.OctetStream.toString(),
                    )
                    append(HttpHeaders.ContentDisposition, "filename=\"$fileName\"")
                },
            )
        },
    )

/** The managed-files-domain methods, kept off [HermesApi] so the facade stays a thin delegation layer. */
internal class FilesDomain(
    private val executor: HttpExecutor,
) {
    suspend fun listManagedFiles(path: String?): GatewayResponse<ManagedFilesListResponse> =
        executor.execute(FilesRoutes.list, ManagedFilesListRequest(path))

    suspend fun readManagedFile(path: String): GatewayResponse<ManagedFileRead> =
        executor.execute(FilesRoutes.read, ManagedFilePathRequest(path))

    suspend fun downloadManagedFile(path: String): GatewayResponse<ByteArray> =
        executor.execute(FilesRoutes.download, ManagedFilePathRequest(path))

    suspend fun uploadManagedFile(body: ManagedFileUpload): GatewayResponse<ManagedFileActionResponse> =
        executor.execute(FilesRoutes.upload, body)

    suspend fun uploadManagedFileStream(request: ManagedFileStreamUpload): GatewayResponse<ManagedFileActionResponse> =
        executor.execute(FilesRoutes.uploadStream, request)

    suspend fun createManagedDirectory(body: ManagedDirectoryCreate): GatewayResponse<ManagedFileActionResponse> =
        executor.execute(FilesRoutes.mkdir, body)

    suspend fun deleteManagedFile(body: ManagedFileDelete): GatewayResponse<ManagedFileActionResponse> =
        executor.execute(FilesRoutes.delete, body)
}
