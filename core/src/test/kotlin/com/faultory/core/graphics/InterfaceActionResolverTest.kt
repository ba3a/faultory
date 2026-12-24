package com.faultory.core.graphics

import kotlin.test.Test
import kotlin.test.assertEquals

class InterfaceActionResolverTest {
    @Test
    fun `an unavailable part is disabled, whether hovered or not`() {
        assertEquals("idle", InterfaceActionResolver.actionFor())
        assertEquals("hover", InterfaceActionResolver.actionFor(isHovered = true))
        assertEquals("disabled", InterfaceActionResolver.actionFor(isAvailable = false))
        assertEquals("disabled", InterfaceActionResolver.actionFor(isAvailable = false, isHovered = true))
    }
}
