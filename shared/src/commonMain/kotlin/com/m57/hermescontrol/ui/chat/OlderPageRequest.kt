package com.m57.hermescontrol.ui.chat

/**
 * Which page "load older" should ask for, as data.
 *
 * The request is key-addressed at the API boundary ([planOlderPage]): "rows before the current oldest key".
 * The offsets below are the reader's private translation to the gateway's `order=latest&offset=` shape.
 * There is no seam overlap: keys are checked, not positions, so a page never re-requests rows already held.
 *
 * Two paging modes exist and they run in opposite directions:
 *  - `latest`: the gateway pages from the newest end, so "older" means a *higher* offset;
 *  - otherwise: the page is an absolute window, so "older" means a *lower* offset, clamped at zero.
 */
data class OlderPageRequest(
    val offset: Int,
    val limit: Int,
    val useLatestPaging: Boolean,
)

/** Returns the legacy windowed request, or `null` when there is nothing to load. */
fun planOlderLoad(
    hasOlderMessages: Boolean,
    isLoadingOlder: Boolean,
    latestPaging: Boolean,
    loadedOffset: Int,
    pageSize: Int,
): OlderPageRequest? {
    if (!hasOlderMessages) return null
    if (isLoadingOlder) return null
    if (!latestPaging && loadedOffset <= 0) return null

    val offset =
        if (latestPaging) {
            loadedOffset + pageSize
        } else {
            (loadedOffset - pageSize).coerceAtLeast(0)
        }
    val limit = if (latestPaging) pageSize else loadedOffset - offset

    return OlderPageRequest(offset = offset, limit = limit, useLatestPaging = latestPaging)
}

/**
 * The key-addressed older read: rows before [oldestKey] of the loaded span.
 *
 * @param loadedSpan rows already loaded from the newest end (`latest` mode's next offset).
 * @param windowStartOffset the server offset of the oldest loaded row (`absolute` mode).
 * @return the translated request, or `null` when there is no older edge or a load is in flight.
 */
fun planOlderPage(
    hasOlderMessages: Boolean,
    isLoadingOlder: Boolean,
    oldestKey: String?,
    useLatestPaging: Boolean,
    loadedSpan: Int,
    windowStartOffset: Int,
    pageSize: Int,
): OlderPageRequest? {
    if (!hasOlderMessages || isLoadingOlder || oldestKey == null) return null
    if (useLatestPaging) {
        if (loadedSpan <= 0) return null
        return OlderPageRequest(offset = loadedSpan, limit = pageSize, useLatestPaging = true)
    }
    if (windowStartOffset <= 0) return null
    val offset = (windowStartOffset - pageSize).coerceAtLeast(0)
    return OlderPageRequest(offset = offset, limit = windowStartOffset - offset, useLatestPaging = false)
}
