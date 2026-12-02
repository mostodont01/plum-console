package io.github.mostodont01.console

import com.jcraft.jsch.HostKeyRepository
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class LogicTest {
    @Test fun keysSurviveSaving() {
        val keys = Keys.DEFAULT + Keys.text("gs", "git status", enter = true)
        assertEquals(keys, Keys.load(Keys.save(keys)))
        assertEquals(Keys.DEFAULT, Keys.load(null))
        assertEquals(emptyList<Key>(), Keys.load(""))
        assertEquals(listOf(Keys.special(Special.ESC)), Keys.load("S\tESC\nS\tNOPE\njunk"))
    }

    @Test fun aDraggedKeyMovesToTheSlotUnderIt() {
        assertEquals(listOf(2, 3, 1), Keys.move(listOf(1, 2, 3), 0, 2))
        assertEquals(listOf(3, 1, 2), Keys.move(listOf(1, 2, 3), 2, 0))
        assertEquals(9, Keys.slot(15f, 55f, 10f, 40f, 8, 15))
        assertEquals(0, Keys.slot(-5f, -5f, 10f, 40f, 8, 15))
        assertEquals(14, Keys.slot(999f, 999f, 10f, 40f, 8, 15))
    }

    @Test fun tildeIsAddedOnlyWhenMissing() {
        assertEquals(Keys.DEFAULT, Keys.withTilde(Keys.DEFAULT))
        assertEquals(listOf(Keys.text("~", "~")), Keys.withTilde(emptyList()))
    }

    @Test fun tabsSurviveSaving() {
        val tabs = listOf(Tab(1, Target.PHONE), Tab(4, Target.LAPTOP, "robot"))
        assertEquals(tabs, Tabs.load(Tabs.save(tabs)))
        assertEquals(emptyList<Tab>(), Tabs.load(null))
        assertTrue(Tabs.startCommand(tabs[1]).contains("new-session -A -s plum-4 "))
    }

    @Test fun previewKeepsTheLastLines() = assertEquals("b\nc", Tabs.preview("a\nb\nc\n\n  \n", 2))

    @Test fun aChangedHostKeyIsRefused() {
        val saved = mutableMapOf<String, String>()
        val hosts = PinnedHosts(saved::get) { h, k -> saved[h] = k }
        assertEquals(HostKeyRepository.OK, hosts.check("laptop", byteArrayOf(1)))
        assertEquals(HostKeyRepository.OK, hosts.check("laptop", byteArrayOf(1)))
        assertEquals(HostKeyRepository.CHANGED, hosts.check("laptop", byteArrayOf(2)))
    }
}
