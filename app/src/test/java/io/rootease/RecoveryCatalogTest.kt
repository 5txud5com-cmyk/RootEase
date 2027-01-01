package io.rootease

import io.rootease.core.recovery.findRecovery
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Test

class RecoveryCatalogTest {

    @Test
    fun matchesOnlyExactModels() {
        assertNotNull(findRecovery("SM-G970F"))
        assertNotNull(findRecovery(" sm-g970f "))
        assertNull(findRecovery("SM-G970U"))
        assertNull(findRecovery("SM-G970"))
    }
}
