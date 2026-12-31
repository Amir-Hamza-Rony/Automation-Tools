package com.ronys.blacksky.session

import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Test

class UserAgentPoolTest {

    @After
    fun resetProfileMode() {
        UserAgentPool.profileMode = UserAgentPool.ProfileMode.FIXED_EDGE
    }

    @Test
    fun nextDoesNotMutateLockedUaInFixedEdgeMode() {
        UserAgentPool.profileMode = UserAgentPool.ProfileMode.FIXED_EDGE
        val locked = UserAgentPool.currentUserAgent()
        assertEquals(UserAgentPool.fixedEdgeUserAgent(), locked)
        repeat(5) {
            assertEquals(locked, UserAgentPool.next())
            UserAgentPool.rotate()
        }
        assertEquals(locked, UserAgentPool.currentUserAgent())
    }

    @Test
    fun nextDoesNotMutateLockedUaInFixedDefaultMode() {
        UserAgentPool.profileMode = UserAgentPool.ProfileMode.FIXED_DEFAULT
        val locked = UserAgentPool.currentUserAgent()
        repeat(5) {
            assertEquals(locked, UserAgentPool.next())
            UserAgentPool.rotate()
        }
        assertEquals(locked, UserAgentPool.currentUserAgent())
    }
}
