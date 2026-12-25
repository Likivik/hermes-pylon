package com.m57.hermescontrol.data.remote

import com.m57.hermescontrol.data.model.CreateCronJobRequest
import com.m57.hermescontrol.data.model.CronJob
import com.m57.hermescontrol.data.model.UpdateCronJobRequest
import com.m57.hermescontrol.data.remote.generated.CreateCronJobApiCronJobsPostResponse
import com.m57.hermescontrol.data.remote.generated.CronJobCreate
import com.m57.hermescontrol.data.remote.generated.CronJobUpdate
import com.m57.hermescontrol.data.remote.generated.GetCronJobApiCronJobsJobIdGetResponse
import com.m57.hermescontrol.data.remote.generated.ListCronJobsApiCronJobsGetResponseItem
import com.m57.hermescontrol.data.remote.generated.UpdateCronJobApiCronJobsJobIdPutResponse
import kotlinx.serialization.builtins.ListSerializer

// ── cron: typed requests ─────────────────────────────────────────────────────────────────────

/** Request parameters for `GET /api/cron/jobs/{job_id}`. */
internal data class CronJobGetRequest(
    val jobId: String,
)

/** Request parameters for `PUT /api/cron/jobs/{job_id}`. */
internal data class CronJobUpdateRequest(
    val jobId: String,
    val body: UpdateCronJobRequest,
)

/** Request parameters for the pause/resume/trigger/delete family. */
internal data class CronJobIdRequest(
    val jobId: String,
)

/** Every typed cron-domain HTTP route. */
internal object CronRoutes {
    val list =
        HttpRoute<Unit, List<ListCronJobsApiCronJobsGetResponseItem>>(
            verb = HttpVerb.GET,
            pathTemplate = "/api/cron/jobs",
            pathBuilder = { "api/cron/jobs" },
            resultSerializer = ListSerializer(ListCronJobsApiCronJobsGetResponseItem.serializer()),
        )

    val get =
        HttpRoute<CronJobGetRequest, GetCronJobApiCronJobsJobIdGetResponse>(
            verb = HttpVerb.GET,
            pathTemplate = "/api/cron/jobs/{job_id}",
            pathBuilder = { request -> cronJobPath(request.jobId) },
            resultSerializer = GetCronJobApiCronJobsJobIdGetResponse.serializer(),
        )

    val create =
        HttpRoute<CreateCronJobRequest, CreateCronJobApiCronJobsPostResponse>(
            verb = HttpVerb.POST,
            pathTemplate = "/api/cron/jobs",
            pathBuilder = { "api/cron/jobs" },
            resultSerializer = CreateCronJobApiCronJobsPostResponse.serializer(),
            bodyBuilder = { body -> HttpBody.Json(CronJobCreate.serializer(), body.toWire()) },
        )

    val update =
        HttpRoute<CronJobUpdateRequest, UpdateCronJobApiCronJobsJobIdPutResponse>(
            verb = HttpVerb.PUT,
            pathTemplate = "/api/cron/jobs/{job_id}",
            pathBuilder = { request -> cronJobPath(request.jobId) },
            resultSerializer = UpdateCronJobApiCronJobsJobIdPutResponse.serializer(),
            bodyBuilder = { request -> HttpBody.Json(CronJobUpdate.serializer(), request.body.toWire()) },
        )

    /**
     * The pause/resume/trigger/delete family answers 200 with an **empty** body,
     * which the pinned cases mock exactly; nothing is parsed.
     */
    val pause =
        HttpRoute<CronJobIdRequest, Unit>(
            verb = HttpVerb.POST,
            pathTemplate = "/api/cron/jobs/{job_id}/pause",
            pathBuilder = { request -> "${cronJobPath(request.jobId)}/pause" },
        )

    val resume =
        HttpRoute<CronJobIdRequest, Unit>(
            verb = HttpVerb.POST,
            pathTemplate = "/api/cron/jobs/{job_id}/resume",
            pathBuilder = { request -> "${cronJobPath(request.jobId)}/resume" },
        )

    val trigger =
        HttpRoute<CronJobIdRequest, Unit>(
            verb = HttpVerb.POST,
            pathTemplate = "/api/cron/jobs/{job_id}/trigger",
            pathBuilder = { request -> "${cronJobPath(request.jobId)}/trigger" },
        )

    val delete =
        HttpRoute<CronJobIdRequest, Unit>(
            verb = HttpVerb.DELETE,
            pathTemplate = "/api/cron/jobs/{job_id}",
            pathBuilder = { request -> cronJobPath(request.jobId) },
        )

    val all: List<HttpRoute<*, *>> = listOf(list, get, create, update, pause, resume, trigger, delete)
}

private fun cronJobPath(jobId: String): String = "api/cron/jobs/$jobId"

/** The cron-domain methods, kept off [HermesApi] so the facade stays a thin delegation layer. */
internal class CronDomain(
    private val executor: HttpExecutor,
) {
    suspend fun getCronJobs(): GatewayResponse<List<CronJob>> =
        executor.execute(CronRoutes.list, Unit).mapBody { items -> items.map { it.toDomain() } }

    suspend fun getCronJob(id: String): GatewayResponse<CronJob> =
        executor.execute(CronRoutes.get, CronJobGetRequest(id)).mapBody { it.toDomain() }

    suspend fun createCronJob(body: CreateCronJobRequest): GatewayResponse<CronJob> =
        executor.execute(CronRoutes.create, body).mapBody { it.toDomain() }

    suspend fun updateCronJob(
        id: String,
        body: UpdateCronJobRequest,
    ): GatewayResponse<CronJob> =
        executor.execute(CronRoutes.update, CronJobUpdateRequest(jobId = id, body = body)).mapBody { it.toDomain() }

    suspend fun pauseCronJob(id: String): GatewayResponse<Unit> =
        executor.execute(CronRoutes.pause, CronJobIdRequest(id))

    suspend fun resumeCronJob(id: String): GatewayResponse<Unit> =
        executor.execute(CronRoutes.resume, CronJobIdRequest(id))

    suspend fun triggerCronJob(id: String): GatewayResponse<Unit> =
        executor.execute(CronRoutes.trigger, CronJobIdRequest(id))

    suspend fun deleteCronJob(id: String): GatewayResponse<Unit> =
        executor.execute(CronRoutes.delete, CronJobIdRequest(id))
}
