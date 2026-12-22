package com.hongguo.account.protocol

import com.hongguo.api.service.PlaybackDevice
import java.util.UUID

/**
 * Server pagination of one browse round. [GuessFeedClient.page] advances it by the protocol in
 * use: the entry tab by the rows it served, the cell continuation by the server's own next_offset.
 * [identity] is the registered anonymous identity the session belongs to; when it changes the entry is read again.
 */
class GuessCursor {
    /** Server-issued records pending on this session, kept as whole JSON objects. */
    internal val pendingRecFilterInfo = linkedSetOf<String>()
    var session = ""
        set(value) {
            if (field != value) pendingRecFilterInfo.clear()
            field = value
        }
    var offset = 0
    var flow: GuessFlow? = null
    /** A signed request was answered with an explicit 110: keep the original unsigned form for this round. */
    var unsigned = false
    /** Shown series ids, sent as filter_ids on both entry and cell continuation. */
    var filterIds: List<String> = emptyList()
    /** Recently shown group ids, sent as recent_impr_gid when available. */
    var recentImprGids: List<String> = emptyList()
    /** Per-round UUID matching official video_feed session_uuid. */
    var sessionUuid: String = UUID.randomUUID().toString().lowercase()
    /** Pull-refresh hint: entry uses client_req_type=1026 (PullRefresh) when set. */
    var pullRefresh: Boolean = false
    internal var identity: PlaybackDevice.Identity? = null
    internal var restoredDeviceKey: String? = null
        private set
    /** Extra requests for an empty first page can only use the existing server session. */
    internal var continueSessionOnly = false
    val hasProgress get() = session.isNotEmpty() || offset > 0 || flow != null

    fun restartServer() { session = ""; offset = 0; flow = null; restoredDeviceKey = null }

    internal fun checkpoint(): GuessCheckpoint? {
        val currentFlow = flow ?: return null
        if (session.isEmpty() || offset !in 0..GuessFeedClient.MAX_OFFSET) return null
        return GuessCheckpoint(session, offset, currentFlow, unsigned, restoredDeviceKey ?: deviceKey(identity),
            pendingRecFilterInfo.toList())
    }

    internal fun restore(checkpoint: GuessCheckpoint) {
        session = checkpoint.session
        offset = checkpoint.offset
        flow = checkpoint.flow
        unsigned = checkpoint.unsigned
        restoredDeviceKey = checkpoint.deviceKey
        pendingRecFilterInfo.clear()
        pendingRecFilterInfo.addAll(checkpoint.pendingRecFilterInfo)
    }

    internal fun bindIdentity(current: PlaybackDevice.Identity?) {
        identity = current
        restoredDeviceKey = null
    }
}
