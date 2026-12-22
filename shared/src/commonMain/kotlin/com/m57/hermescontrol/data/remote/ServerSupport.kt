package com.m57.hermescontrol.data.remote

import com.m57.hermescontrol.util.HermesLog
import kotlinx.coroutines.CancellationException
import kotlinx.serialization.Serializable

/**
 * Server identity self-reported by `GET /api/health`.
 *
 * `version` + `commit` are the authoritative server identity. Packaging metadata is
 * untrustworthy: container and nix-env packages both report `0.0.0`.
 */
@Serializable
data class HealthResponse(
    val ok: Boolean? = null,
    val version: String? = null,
    val commit: String? = null,
    val authRequired: Boolean? = null,
)

/**
 * Semver-tolerant ordering for gateway versions.
 *
 * Accepts `major.minor` (patch defaults to 0) and `major.minor.patch`. Anything else —
 * pre-release/build suffixes, fewer or more than two/three parts, non-numeric parts, the
 * placeholder `0.0.0` — parses to null so callers take the unknown branch instead of failing.
 */
data class ServerVersion(
    val major: Int,
    val minor: Int,
    val patch: Int,
) : Comparable<ServerVersion> {
    override fun compareTo(other: ServerVersion): Int =
        when {
            major != other.major -> major.compareTo(other.major)
            minor != other.minor -> minor.compareTo(other.minor)
            else -> patch.compareTo(other.patch)
        }

    override fun toString(): String = "$major.$minor.$patch"

    companion object {
        private val NUMERIC_PART = Regex("[0-9]+")

        fun parse(raw: String?): ServerVersion? {
            val text = raw?.trim().orEmpty()
            if (text.isEmpty()) return null
            val parts = text.split('.')
            if (parts.size !in 2..3) return null
            if (parts.any { !NUMERIC_PART.matches(it) }) return null
            val major = parts[0].toIntOrNull() ?: return null
            val minor = parts[1].toIntOrNull() ?: return null
            val patch = if (parts.size == 3) parts[2].toIntOrNull() ?: return null else 0
            if (major == 0 && minor == 0 && patch == 0) return null
            return ServerVersion(major, minor, patch)
        }
    }
}

/** Classified position of a server version relative to [SupportedServers]. */
enum class SupportStatus {
    BelowFloor,
    Supported,
    AboveTested,
    Unknown,
}

/**
 * Connect-time support decision.
 *
 * This is a coarse preflight only; real guards stay capability-based (drift tests and
 * route/verb probes). Unknown must never block login.
 */
sealed interface SupportDecision {
    data object Ok : SupportDecision

    data class WarnOnce(val message: String) : SupportDecision

    data class Refuse(val message: String) : SupportDecision

    data object Unknown : SupportDecision
}

/** The decision matrix over the generated [SupportedServers] range. */
object ServerSupportPolicy {
    fun status(version: String?): SupportStatus {
        val parsed = ServerVersion.parse(version) ?: return SupportStatus.Unknown
        val floor = ServerVersion.parse(SupportedServers.MIN_SERVER_VERSION) ?: return SupportStatus.Unknown
        val testedThrough =
            ServerVersion.parse(SupportedServers.TESTED_THROUGH_VERSION) ?: return SupportStatus.Unknown
        return when {
            parsed < floor -> SupportStatus.BelowFloor
            parsed <= testedThrough -> SupportStatus.Supported
            else -> SupportStatus.AboveTested
        }
    }

    /**
     * Below floor: refuse with an actionable message. Within [floor..tested-through]: silent.
     * Above tested-through: connect and warn once (never brick against unseen future servers).
     * Unknown/unparseable/missing (including `0.0.0`): unknown, non-blocking.
     */
    fun decide(
        version: String?,
        commit: String? = null,
    ): SupportDecision {
        val shown = version?.trim().orEmpty()
        return when (status(version)) {
            SupportStatus.BelowFloor ->
                SupportDecision.Refuse(
                    "server $shown, pylon supports >= ${SupportedServers.MIN_SERVER_VERSION}",
                )

            SupportStatus.Supported -> SupportDecision.Ok

            SupportStatus.AboveTested ->
                SupportDecision.WarnOnce(
                    "server $shown is newer than the tested-through " +
                        "${SupportedServers.TESTED_THROUGH_VERSION}; connecting best-effort",
                )

            SupportStatus.Unknown -> SupportDecision.Unknown
        }
    }

    /** True when the server's commit matches the recorded tested-through commit. */
    fun matchesTestedCommit(commit: String?): Boolean =
        !commit.isNullOrBlank() && commit.trim() == SupportedServers.TESTED_COMMIT
}

/**
 * Single connect-time entry point: reads `/api/health` and computes the policy decision.
 * HTTP or decode failures degrade to [SupportDecision.Unknown] and never throw.
 */
object ServerSupport {
    private const val TAG = "ServerSupport"

    suspend fun check(api: HermesApi): SupportDecision {
        val response =
            try {
                api.getHealth()
            } catch (cancellation: CancellationException) {
                throw cancellation
            } catch (error: Exception) {
                HermesLog.w(TAG, "health probe failed; server support unknown (${error::class.simpleName})")
                return SupportDecision.Unknown
            }
        val health = response.body()
        if (!response.isSuccessful || health == null) {
            HermesLog.w(TAG, "health probe returned HTTP ${response.code}; server support unknown")
            return SupportDecision.Unknown
        }
        val decision = decide(health)
        HermesLog.i(
            TAG,
            "server ${health.version ?: "unknown"} commit=${health.commit ?: "unknown"} -> $decision",
        )
        return decision
    }

    /** Pure form over an already-decoded health response. */
    fun decide(health: HealthResponse?): SupportDecision = ServerSupportPolicy.decide(health?.version, health?.commit)
}
