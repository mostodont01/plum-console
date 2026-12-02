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

    @Test fun keysMoveAndStayInRange() {
        assertEquals(listOf(2, 1, 3), Keys.move(listOf(1, 2, 3), 1, -1))
        assertEquals(listOf(1, 2, 3), Keys.move(listOf(1, 2, 3), 0, -1))
        assertEquals(listOf(1, 2, 3), Keys.move(listOf(1, 2, 3), 2, 1))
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
