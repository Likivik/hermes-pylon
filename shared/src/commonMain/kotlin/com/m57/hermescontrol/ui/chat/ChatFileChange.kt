package com.m57.hermescontrol.ui.chat

import com.m57.hermescontrol.data.remote.HermesJson
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonNull
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive

enum class FileChangeKind { MODIFIED, CREATED, DELETED, RENAMED, WRITTEN, UNKNOWN }

data class FileChange(
    val path: String,
    val kind: FileChangeKind,
    val added: Int? = null,
    val removed: Int? = null,
    val editCount: Int = 1,
    val stepKey: String? = null,
    val status: ToolStatus? = null,
    val oldPath: String? = null,
)

/**
 * Projects authoritative file-mutation payloads into turn-level change facts.
 *
 * The projector is pure and intentionally narrow: only `patch` and `write_file` payloads are
 * trusted, and only when their result proves the mutation landed. Shell output is never parsed for
 * file changes. Repeated edits to one path coalesce to the latest successful state plus an edit
 * count; intermediate diffs are never summed into a fake net diff.
 */
fun parseFileChanges(steps: List<ActivityStep>): List<FileChange> {
    val ordered =
        steps
            .sortedWith(
                compareBy<ActivityStep>(
                    { it.timestamp },
                    { it.key },
                    { it.status?.name.orEmpty() },
                    { it.rawPayload.orEmpty() },
                ),
            ).distinctBy { it.key }

    val accumulators = mutableListOf<FileChangeAccumulator>()
    for (step in ordered) {
        val payload = parsePayload(step.rawPayload) ?: continue
        val toolName = (step.toolName ?: payload.name)?.lowercase()
        val changes =
            when (toolName) {
                "patch" -> patchChanges(step, payload)
                "write_file" -> writeFileChanges(step, payload)
                else -> emptyList()
            }
        for (change in changes) {
            mergeChange(accumulators, change, step)
        }
    }
    return accumulators.map { it.toFileChange() }
}

private data class StepPayload(
    val name: String?,
    val args: JsonObject?,
    val data: JsonObject,
)

private fun parsePayload(rawPayload: String?): StepPayload? {
    val trimmed = rawPayload?.trim().orEmpty()
    if (trimmed.isEmpty()) return null
    return try {
        val element = HermesJson.instance.parseToJsonElement(trimmed)
        val obj = element as? JsonObject ?: return null
        val name = obj.string("name")
        val args = obj.objectOrNull("args") ?: obj.takeIf { it.hasAny("path", "old_string", "new_string") }
        val result = obj.objectOrNull("result")
        StepPayload(name = name, args = args, data = result ?: obj)
    } catch (_: Exception) {
        null
    }
}

private fun patchChanges(
    step: ActivityStep,
    payload: StepPayload,
): List<FileChange> {
    if (step.status == ToolStatus.RUNNING) {
        return runningChange(step, payload, FileChangeKind.MODIFIED, "path")
    }
    if (step.status != ToolStatus.COMPLETED) return emptyList()
    val data = payload.data
    if (data.bool("success") != true) return emptyList()
    if (data.string("error") != null) return emptyList()
    if (data.bool("no_change") == true) return emptyList()

    val modified = data.stringList("files_modified").map(::cleanPath).filter { it.isNotBlank() }
    val created = data.stringList("files_created").map(::cleanPath).filter { it.isNotBlank() }
    val deleted = data.stringList("files_deleted").map(::cleanPath).filter { it.isNotBlank() }
    val allListed = (modified + created + deleted).distinct()

    val rows = mutableListOf<FileChange>()
    val diffFiles = parseDiffFiles(data.string("diff") ?: data.string("patch"))
    for (diff in diffFiles) {
        val matched =
            allListed.firstOrNull { listed ->
                pathsEquivalent(listed, diff.path) ||
                    (diff.oldPath != null && pathsEquivalent(listed, diff.oldPath))
            }
        val path = matched ?: diff.path
        val kind =
            diff.kindHint ?: when {
                created.any { pathsEquivalent(it, path) } -> FileChangeKind.CREATED
                deleted.any { pathsEquivalent(it, path) } -> FileChangeKind.DELETED
                diff.oldPath != null && diff.oldPath != diff.path -> FileChangeKind.RENAMED
                else -> FileChangeKind.MODIFIED
            }
        rows +=
            FileChange(
                path = path,
                kind = kind,
                added = diff.added,
                removed = diff.removed,
                stepKey = step.key,
                status = ToolStatus.COMPLETED,
                oldPath = diff.oldPath?.takeIf { it != path },
            )
    }

    for (path in allListed) {
        if (rows.any { pathsEquivalent(it.path, path) || (it.oldPath != null && pathsEquivalent(it.oldPath, path)) }) {
            continue
        }
        val kind =
            when {
                created.any { pathsEquivalent(it, path) } -> FileChangeKind.CREATED
                deleted.any { pathsEquivalent(it, path) } -> FileChangeKind.DELETED
                else -> FileChangeKind.MODIFIED
            }
        rows +=
            FileChange(
                path = path,
                kind = kind,
                stepKey = step.key,
                status = ToolStatus.COMPLETED,
            )
    }

    if (rows.isEmpty()) {
        val fallback = payload.args?.string("path") ?: data.string("resolved_path")
        if (fallback != null) {
            rows +=
                FileChange(
                    path = cleanPath(fallback),
                    kind = FileChangeKind.MODIFIED,
                    stepKey = step.key,
                    status = ToolStatus.COMPLETED,
                )
        }
    }
    return rows.distinctBy { cleanPath(it.path) }
}

private fun writeFileChanges(
    step: ActivityStep,
    payload: StepPayload,
): List<FileChange> {
    if (step.status == ToolStatus.RUNNING) {
        return runningChange(step, payload, FileChangeKind.WRITTEN, "path")
    }
    if (step.status != ToolStatus.COMPLETED) return emptyList()
    val data = payload.data
    if (data.string("error") != null) return emptyList()
    if (!data.containsKey("bytes_written")) return emptyList()

    val paths =
        (data.stringList("files_modified") + data.stringList("files_created"))
            .map(::cleanPath)
            .filter { it.isNotBlank() }
            .distinct()
    val fallback =
        listOfNotNull(
            payload.args?.string("path")?.let(::cleanPath),
            data.string("resolved_path")?.let(::cleanPath),
        ).filter { it.isNotBlank() }
    return (paths.ifEmpty { fallback }).distinct().map { path ->
        FileChange(
            path = path,
            kind = FileChangeKind.WRITTEN,
            stepKey = step.key,
            status = ToolStatus.COMPLETED,
        )
    }
}

private fun runningChange(
    step: ActivityStep,
    payload: StepPayload,
    kind: FileChangeKind,
    pathKey: String,
): List<FileChange> {
    val path = payload.args?.string(pathKey)?.let(::cleanPath) ?: return emptyList()
    return listOf(
        FileChange(
            path = path,
            kind = kind,
            stepKey = step.key,
            status = ToolStatus.RUNNING,
        ),
    )
}

private class FileChangeAccumulator {
    var path: String = ""
    var kind: FileChangeKind = FileChangeKind.UNKNOWN
    var added: Int? = null
    var removed: Int? = null
    var completedEdits: Int = 0
    var stepKey: String? = null
    var status: ToolStatus? = null
    var oldPath: String? = null

    fun toFileChange(): FileChange =
        FileChange(
            path = path,
            kind = kind,
            added = added,
            removed = removed,
            editCount = maxOf(1, completedEdits),
            stepKey = stepKey,
            status = status,
            oldPath = oldPath,
        )
}

private fun mergeChange(
    accumulators: MutableList<FileChangeAccumulator>,
    change: FileChange,
    step: ActivityStep,
) {
    val path = cleanPath(change.path)
    val existing =
        accumulators.firstOrNull { acc ->
            val accOldPath = acc.oldPath
            pathsEquivalent(acc.path, path) ||
                (accOldPath != null && pathsEquivalent(accOldPath, path)) ||
                (change.oldPath != null && pathsEquivalent(change.oldPath, acc.path))
        }
    val accumulator = existing ?: FileChangeAccumulator().also { accumulators += it }
    accumulator.path = path
    accumulator.kind = change.kind
    if (change.status == ToolStatus.COMPLETED) {
        accumulator.completedEdits += 1
        accumulator.added = change.added
        accumulator.removed = change.removed
        accumulator.oldPath = change.oldPath?.let(::cleanPath)
        accumulator.stepKey = change.stepKey ?: step.key
    } else {
        if (accumulator.added == null) accumulator.added = change.added
        if (accumulator.removed == null) accumulator.removed = change.removed
        if (accumulator.stepKey == null) accumulator.stepKey = change.stepKey ?: step.key
    }
    accumulator.status = change.status
    if (accumulator.oldPath == null && change.oldPath != null) {
        accumulator.oldPath = cleanPath(change.oldPath)
    }
}

private data class DiffFile(
    val path: String,
    val oldPath: String?,
    val added: Int,
    val removed: Int,
    val kindHint: FileChangeKind?,
)

private class DiffFileBuilder {
    var oldPath: String? = null
    var newPath: String? = null
    var added: Int = 0
    var removed: Int = 0
    var kindHint: FileChangeKind? = null
    var fromGitHeader: Boolean = false
    var sawUnifiedHeader: Boolean = false

    fun toDiffFile(): DiffFile? {
        val path = newPath ?: oldPath ?: return null
        val kind =
            kindHint ?: when {
                oldPath == null && newPath != null -> FileChangeKind.CREATED
                newPath == null && oldPath != null -> FileChangeKind.DELETED
                oldPath != null && newPath != null && oldPath != newPath -> FileChangeKind.RENAMED
                else -> null
            }
        if (kind == null && added == 0 && removed == 0) return null
        val old = oldPath?.takeIf { it != path && kind == FileChangeKind.RENAMED }
        return DiffFile(path = path, oldPath = old, added = added, removed = removed, kindHint = kind)
    }
}

private fun parseDiffFiles(diff: String?): List<DiffFile> {
    val text = diff?.trim().orEmpty()
    if (text.isEmpty()) return emptyList()
    val lines = text.lines()
    val files = mutableListOf<DiffFile>()
    var current: DiffFileBuilder? = null

    fun flush() {
        current?.toDiffFile()?.let(files::add)
        current = null
    }

    var i = 0
    while (i < lines.size) {
        val line = lines[i]
        when {
            line.startsWith("diff --git ") -> {
                flush()
                val builder = DiffFileBuilder().apply { fromGitHeader = true }
                parseGitDiffHeaders(line)?.let { (old, new) ->
                    builder.oldPath = old
                    builder.newPath = new
                }
                current = builder
            }

            line.startsWith("*** Update File:") -> {
                flush()
                current =
                    DiffFileBuilder().apply {
                        newPath = cleanDiffPath(line.substringAfter(":"))
                        kindHint = FileChangeKind.MODIFIED
                    }
            }

            line.startsWith("*** Add File:") -> {
                flush()
                current =
                    DiffFileBuilder().apply {
                        newPath = cleanDiffPath(line.substringAfter(":"))
                        kindHint = FileChangeKind.CREATED
                    }
            }

            line.startsWith("*** Delete File:") -> {
                flush()
                current =
                    DiffFileBuilder().apply {
                        oldPath = cleanDiffPath(line.substringAfter(":"))
                        kindHint = FileChangeKind.DELETED
                    }
            }

            line.startsWith("*** Move File:") -> {
                flush()
                val parts = line.substringAfter(":").trim().split("->", limit = 2)
                current =
                    DiffFileBuilder().apply {
                        oldPath = cleanDiffPath(parts.getOrElse(0) { "" })
                        newPath = cleanDiffPath(parts.getOrElse(1) { "" })
                        kindHint = FileChangeKind.RENAMED
                    }
            }

            line.startsWith("--- ") && i + 1 < lines.size && lines[i + 1].startsWith("+++ ") -> {
                val old = cleanDiffPath(line.removePrefix("--- "))
                val new = cleanDiffPath(lines[i + 1].removePrefix("+++ "))
                val active = current
                if (active != null && active.fromGitHeader && !active.sawUnifiedHeader) {
                    active.oldPath = old
                    active.newPath = new
                    active.sawUnifiedHeader = true
                } else {
                    flush()
                    current =
                        DiffFileBuilder().apply {
                            oldPath = old
                            newPath = new
                            sawUnifiedHeader = true
                        }
                }
                i += 1
            }

            else -> {
                val builder =
                    current ?: run {
                        i += 1
                        continue
                    }
                when {
                    line.startsWith("new file mode ") -> builder.kindHint = FileChangeKind.CREATED
                    line.startsWith("deleted file mode ") -> builder.kindHint = FileChangeKind.DELETED
                    line.startsWith("rename from ") -> {
                        builder.oldPath = cleanDiffPath(line.substringAfter("rename from "))
                        builder.kindHint = FileChangeKind.RENAMED
                    }
                    line.startsWith("rename to ") -> {
                        builder.newPath = cleanDiffPath(line.substringAfter("rename to "))
                        builder.kindHint = FileChangeKind.RENAMED
                    }
                    line.startsWith("+++ ") || line.startsWith("--- ") -> Unit
                    line.startsWith("+") -> builder.added += 1
                    line.startsWith("-") -> builder.removed += 1
                }
            }
        }
        i += 1
    }
    flush()
    return files
}

private fun parseGitDiffHeaders(line: String): Pair<String?, String?>? {
    val rest = line.removePrefix("diff --git ").trim()
    val parts = rest.split(" ").filter { it.isNotBlank() }
    if (parts.size < 2) return null
    return cleanDiffPath(parts.first()) to cleanDiffPath(parts.last())
}

private fun cleanDiffPath(raw: String): String? {
    var path = raw.trim().split("\t").firstOrNull()?.trim().orEmpty()
    if (path.startsWith("\"") && path.endsWith("\"")) {
        path = path.removeSurrounding("\"")
    }
    if (path == "/dev/null" || path.isBlank()) return null
    if (path.startsWith("a/") || path.startsWith("b/")) path = path.substring(2)
    return cleanPath(path)
}

private fun cleanPath(raw: String): String {
    var path = raw.trim()
    if (path.startsWith("./")) path = path.removePrefix("./")
    return path
}

private fun pathsEquivalent(
    a: String,
    b: String,
): Boolean {
    val left = cleanPath(a)
    val right = cleanPath(b)
    return left == right || left.endsWith("/$right") || right.endsWith("/$left")
}

private fun JsonObject.hasAny(vararg keys: String): Boolean = keys.any { containsKey(it) }

private fun JsonObject.objectOrNull(key: String): JsonObject? = get(key) as? JsonObject

private fun JsonObject.string(key: String): String? =
    (get(key) as? JsonPrimitive)
        ?.takeIf { it !is JsonNull }
        ?.content
        ?.takeIf { it.isNotBlank() }

private fun JsonObject.bool(key: String): Boolean? = string(key)?.toBooleanStrictOrNull()

private fun JsonObject.stringList(key: String): List<String> {
    val element: JsonElement = get(key) ?: return emptyList()
    return when {
        element is JsonArray ->
            element.mapNotNull { item ->
                (item as? JsonPrimitive)?.takeIf { it !is JsonNull }?.content
            }
        element is JsonPrimitive && element !is JsonNull -> listOf(element.content)
        else -> emptyList()
    }
}
