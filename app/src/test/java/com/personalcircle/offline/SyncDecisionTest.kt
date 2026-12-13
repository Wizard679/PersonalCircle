package com.personalcircle.offline

import com.personalcircle.offline.sync.RemoteFileState
import com.personalcircle.offline.sync.SyncAction
import com.personalcircle.offline.sync.decideSync
import org.junit.Assert.assertEquals
import org.junit.Test

class SyncDecisionTest {
    private val remoteV1 = RemoteFileState("v1", "", 100, "v1")
    private val remoteV2 = RemoteFileState("v2", "", 120, "v2")

    @Test fun noRemoteUploads() {
        assertEquals(SyncAction.UPLOAD, decideSync("local", 2, null, "", ""))
    }

    @Test fun matchingHashesDoNothing() {
        assertEquals(SyncAction.NO_OP, decideSync("local", 2, remoteV1, "local", "v1"))
    }

    @Test fun onlyLocalChangedUploads() {
        assertEquals(SyncAction.UPLOAD, decideSync("new-local", 3, remoteV1, "old-local", "v1"))
    }

    @Test fun onlyRemoteChangedDownloads() {
        assertEquals(SyncAction.DOWNLOAD, decideSync("local", 2, remoteV2, "local", "v1"))
    }

    @Test fun bothChangedConflictWithoutOverwriting() {
        assertEquals(SyncAction.CONFLICT, decideSync("new-local", 3, remoteV2, "old-local", "v1"))
    }

    @Test fun emptyFirstRunMayRestoreRemote() {
        assertEquals(SyncAction.DOWNLOAD, decideSync("empty", 0, remoteV1, "", ""))
    }

    @Test fun nonEmptyFirstRunRequiresDirectionChoice() {
        assertEquals(SyncAction.CONFLICT, decideSync("existing", 2, remoteV1, "", ""))
    }
}
