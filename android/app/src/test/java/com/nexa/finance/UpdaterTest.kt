package com.nexa.finance

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class UpdaterTest {
    private fun info(code: Int, min: Int = 0, url: String = "https://github.com/x/NEXA-1.6.0.apk") = UpdateInfo(code, "1.6.0", url, "Faster", min)

    @Test fun decidesWhenToAsk() {
        assertEquals(UpdateNeed.NONE, Updater.need(18, null))                       // nothing published / offline
        assertEquals(UpdateNeed.NONE, Updater.need(18, info(18)))                   // already up to date
        assertEquals(UpdateNeed.OPTIONAL, Updater.need(17, info(18)))               // newer: Update / Later
        assertEquals(UpdateNeed.NONE, Updater.need(17, info(18), dismissed = 18))   // "Later" stays quiet for that version
        assertEquals(UpdateNeed.OPTIONAL, Updater.need(17, info(19), dismissed = 18)) // ...until a newer one
        assertEquals(UpdateNeed.REQUIRED, Updater.need(15, info(18, min = 16)))     // too old: must update
        assertEquals(UpdateNeed.REQUIRED, Updater.need(15, info(18, min = 16), dismissed = 18))
        assertEquals(UpdateNeed.NONE, Updater.need(17, info(18, url = "http://insecure/x.apk"))) // https only
    }

    @Test fun readsTheFirestoreRecord() {
        val i = Updater.fromMap(mapOf("latestVersionCode" to 18L, "latestVersionName" to "1.6.0", "apkUrl" to " https://a/b.apk ",
            "notes" to "Widget fixes", "minVersionCode" to 16L))!!
        assertEquals(UpdateInfo(18, "1.6.0", "https://a/b.apk", "Widget fixes", 16), i)
        assertNull(Updater.fromMap(mapOf("apkUrl" to "https://a/b.apk")))
        assertEquals(0, Updater.fromMap(mapOf("latestVersionCode" to 18, "apkUrl" to "https://a"))!!.minVersionCode)
    }
}
