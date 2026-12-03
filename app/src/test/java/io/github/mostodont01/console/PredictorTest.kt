package io.github.mostodont01.console

import com.termux.terminal.Predictor
import org.junit.Assert.assertEquals
import org.junit.Test

class PredictorTest {
    private val p = Predictor()
    private fun type(text: String, column: Int = 2, now: Long = 0) = text.forEach { p.typed(it.code, column, 0, 80, now) }
    private fun echoed(line: String, now: Long = 0) = p.update({ c, _ -> line.getOrElse(c) { ' ' } }, line.length, 0, now)
    private fun shown() = p.visible().joinToString("") { it.c.toString() }

    @Test fun guessesShowOnlyAfterOneCameTrue() {
        type("ls -a")
        assertEquals("", shown())
        echoed("$ l")
        assertEquals("s -a", shown())
        echoed("$ ls -a")
        assertEquals("", shown())
    }

    @Test fun aPasswordIsNeverShown() {
        type("a")
        echoed("$ a")
        p.typed('\r'.code, 3, 0, 80, 0)
        type("secret", column = 10)
        assertEquals("", shown())
    }

    @Test fun backspaceTakesAGuessBack() {
        type("abc")
        echoed("$ a")
        p.typed(127, 3, 0, 80, 0)
        assertEquals("b", shown())
    }

    @Test fun aWrongOrStaleGuessIsDropped() {
        type("abc")
        echoed("$ a")
        echoed("$ aX")
        assertEquals("", shown())
        type("de", column = 4)
        echoed("$ aXd")
        assertEquals("e", shown())
        echoed("$ aXd", now = 5000)
        assertEquals("", shown())
    }
}
