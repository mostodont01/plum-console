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
        val rows = listOf(8, 7)
        assertEquals(9, Keys.slot(15f, 55f, 70f, 40f, rows))
        assertEquals(0, Keys.slot(-5f, -5f, 70f, 40f, rows))
        assertEquals(14, Keys.slot(999f, 999f, 70f, 40f, rows))
    }

    @Test fun keysFillAsFewEvenRowsAsPossible() {
        assertEquals(listOf(7, 7), Keys.rows(14, 8))
        assertEquals(listOf(7, 7, 6), Keys.rows(20, 8))
        assertEquals(listOf(5), Keys.rows(5, 8))
        assertEquals(emptyList<Int>(), Keys.rows(0, 8))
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

    @Test fun closedTabsGiveTheirNumberBack() {
        val open = listOf(Tab(17, Target.LAPTOP, number = 1), Tab(19, Target.PHONE, number = 3))
        assertEquals(2, Tabs.freeNumber(open))
        assertEquals(listOf(1, 2), Tabs.load("17\tLAPTOP\t\n19\tPHONE\tx").map { it.number })
    }

    @Test fun previewKeepsTheLastLines() = assertEquals("b\nc", Tabs.preview("a\nb\nc\n\n  \n", 2))

    @Test fun aChangedHostKeyIsRefused() {
        val saved = mutableMapOf<String, String>()
        val hosts = PinnedHosts(saved::get) { h, k -> saved[h] = k }
        assertEquals(HostKeyRepository.OK, hosts.check("laptop", byteArrayOf(1)))
        assertEquals(HostKeyRepository.OK, hosts.check("laptop", byteArrayOf(1)))
        assertEquals(HostKeyRepository.CHANGED, hosts.check("laptop", byteArrayOf(2)))
    }

    @Test fun onlyLocalAddressesAreShortcuts() = assertEquals(
        listOf("10.97.143.200", "192.168.1.5", "172.20.0.1"),
        localAddresses("10.97.143.200 100.114.10.98 192.168.1.5 172.20.0.1 172.40.0.1 fd7a::1 \n"),
    )

    @Test fun arrowsRepeatButEnterAndCtrlDoNot() {
        assertTrue(Keys.repeats(Keys.special(Special.LEFT)))
        assertTrue(Keys.repeats(Keys.text("~", "~")))
        assertEquals(false, Keys.repeats(Keys.special(Special.CTRL)))
        assertEquals(false, Keys.repeats(Keys.text("claude", "claude", enter = true)))
    }
}
