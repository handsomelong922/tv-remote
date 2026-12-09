package dev.tvremote.phone.remote

import org.junit.Assert.assertEquals
import org.junit.Test

class ShortcutLayoutTest {
    private val top = listOf("power", "voice", "keyboard")
    private val more = listOf("open", "inputs", "dim")
    private val defaults = ShortcutLayout.read("", top, more)

    @Test fun defaultsKeepMoreActionsAndPinnedShortcuts() {
        assertEquals(top, defaults.top)
        assertEquals(more, defaults.more)
        assertEquals(emptyList<String>(), defaults.hidden)
    }

    @Test fun supportsHideRestoreSwapAndReorderAcrossGroups() {
        val edited = defaults.place("keyboard", ShortcutSlot.MORE)
            .place("dim", ShortcutSlot.TOP).shift("dim", -1)
            .place("voice", ShortcutSlot.HIDDEN)
        assertEquals(listOf("power", "dim"), edited.top)
        assertEquals(listOf("voice"), edited.hidden)
        assertEquals(listOf("open", "inputs", "keyboard"), edited.more)
        assertEquals(edited, ShortcutLayout.read(edited.encode(), top, more))
        assertEquals(listOf("power", "dim", "voice"), edited.place("voice", ShortcutSlot.TOP).top)
    }

    @Test fun rejectsOverfullTopInvalidIdsAndOutOfBoundsMoves() {
        assertEquals(defaults, defaults.place("dim", ShortcutSlot.TOP))
        assertEquals(defaults, defaults.place("unknown", ShortcutSlot.HIDDEN))
        assertEquals(defaults, defaults.shift("power", -1))
        assertEquals(defaults, defaults.shift("dim", 1))
    }

    @Test fun swapsAnItemIntoAFullTopRowWithoutDroppingTheReplacedKey() {
        val swapped = defaults.swap("dim", "voice")
        assertEquals(listOf("power", "dim", "keyboard"), swapped.top)
        assertEquals(listOf("open", "inputs", "voice"), swapped.more)
        assertEquals(defaults, swapped.swap("dim", "voice"))
        assertEquals(defaults, defaults.swap("dim", "missing"))
    }

    @Test fun syncKeepsCustomOrderButAddsNewUpstreamButtonsOnce() {
        val repaired = ShortcutLayout.read("dim,power,dim,obsolete;input,open;voice", top, more + "input" + "new")
        assertEquals(listOf("dim", "power", "keyboard"), repaired.top)
        assertEquals(listOf("input", "open", "inputs", "new"), repaired.more)
        assertEquals(listOf("voice"), repaired.hidden)
    }
}
