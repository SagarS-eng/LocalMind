package com.localmind.departmentai

import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import com.localmind.departmentai.data.db.LocalMindDatabase
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith

@RunWith(AndroidJUnit4::class)
class LocalMindDatabaseTest {

    @Test
    fun database_initializesSearchIndexAndSchema() {
        val context = InstrumentationRegistry.getInstrumentation().targetContext
        val db = LocalMindDatabase(context)
        val writable = db.writableDatabase
        assertNotNull(writable)
        assertTrue(db.getSearchModeLabel().isNotBlank())
        db.close()
    }
}
