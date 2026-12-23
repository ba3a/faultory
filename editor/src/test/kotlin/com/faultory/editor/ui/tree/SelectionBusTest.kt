package com.faultory.editor.ui.tree

import kotlin.test.AfterTest
import kotlin.test.BeforeTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull

class SelectionBusTest {
    private val seen = mutableListOf<AssetSelection?>()

    private class Held : SelectionHold {
        var proceed: (() -> Unit)? = null
        var stay: (() -> Unit)? = null
        var questions = 0
        override var isHolding = true

        override fun ask(proceed: () -> Unit, stay: () -> Unit) {
            this.proceed = proceed
            this.stay = stay
            questions++
        }

        override fun discard() {
            isHolding = false
        }
    }

    private val held = Held()

    @BeforeTest
    fun setUp() {
        SelectionBus.reset()
        SelectionBus.addListener { seen += it }
        SelectionBus.hold = held
    }

    @AfterTest
    fun tearDown() = SelectionBus.reset()

    @Test
    fun `a held form keeps the selection until its author gives it up`() {
        var then = false

        SelectionBus.select(AssetSelection.MapRoot) { then = true }

        assertNull(SelectionBus.current)
        assertEquals(emptyList(), seen)
        assertEquals(false, then)

        held.discard()
        held.proceed!!.invoke()

        assertEquals(AssetSelection.MapRoot, SelectionBus.current)
        assertEquals(listOf<AssetSelection?>(AssetSelection.MapRoot), seen)
        assertEquals(true, then)
    }

    @Test
    fun `actions that come while the question is open all run on discard`() {
        val ran = mutableListOf<String>()

        SelectionBus.leave { ran += "first" }
        SelectionBus.leave { ran += "second" }
        held.discard()
        held.proceed!!.invoke()

        assertEquals(1, held.questions)
        assertEquals(listOf("first", "second"), ran)
    }

    @Test
    fun `staying drops every waiting action and the next one asks again`() {
        val ran = mutableListOf<String>()

        SelectionBus.leave { ran += "first" }
        SelectionBus.leave { ran += "second" }
        held.stay!!.invoke()
        SelectionBus.leave { ran += "third" }
        held.discard()
        held.proceed!!.invoke()

        assertEquals(2, held.questions)
        assertEquals(listOf("third"), ran)
    }

    @Test
    fun `a confirmed change drops the value without asking`() {
        SelectionBus.discardHeld()
        SelectionBus.select(AssetSelection.MapRoot)

        assertNull(held.proceed)
        assertEquals(AssetSelection.MapRoot, SelectionBus.current)
    }
}
