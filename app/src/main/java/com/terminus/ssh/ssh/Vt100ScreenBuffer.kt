package com.terminus.ssh.ssh

import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.font.FontWeight
import com.terminus.ssh.ui.theme.TerminalPalette

class Vt100ScreenBuffer(
    initialCols: Int = 80,
    initialRows: Int = 24,
    private val maxScrollback: Int = 600
) {
    data class Cell(
        var ch: Char = ' ',
        var fgCode: Int = -1,
        var bgCode: Int = -1,
        var bold: Boolean = false,
        var inverse: Boolean = false
    )

    var cols: Int = initialCols.coerceIn(40, 200)
        private set
    var rows: Int = initialRows.coerceIn(12, 80)
        private set

    private var mainGrid = createGrid(rows, cols)
    private var altGrid = createGrid(rows, cols)
    private var useAltBuffer = false
    private val scrollback = ArrayDeque<Array<Cell>>()

    private var cursorRow = 0
    private var cursorCol = 0
    private var savedRow = 0
    private var savedCol = 0

    private var scrollTop = 0
    private var scrollBottom = rows - 1

    private var curFg = -1
    private var curBg = -1
    private var curBold = false
    private var curInverse = false

    private enum class ParseState { NORMAL, ESC, CSI, OSC, CHARSET }
    private var state = ParseState.NORMAL
    private val seqBuf = StringBuilder()

    private val activeGrid: Array<Array<Cell>>
        get() = if (useAltBuffer) altGrid else mainGrid

    private fun createGrid(r: Int, c: Int): Array<Array<Cell>> =
        Array(r) { Array(c) { Cell() } }

    @Synchronized
    fun resize(newCols: Int, newRows: Int) {
        val c = newCols.coerceIn(40, 200)
        val r = newRows.coerceIn(12, 80)
        if (c == cols && r == rows) return
        mainGrid = resizeGrid(mainGrid, r, c)
        altGrid = resizeGrid(altGrid, r, c)
        cols = c
        rows = r
        scrollTop = 0
        scrollBottom = rows - 1
        cursorRow = cursorRow.coerceIn(0, rows - 1)
        cursorCol = cursorCol.coerceIn(0, cols - 1)
    }

    private fun resizeGrid(old: Array<Array<Cell>>, newR: Int, newC: Int): Array<Array<Cell>> {
        val next = createGrid(newR, newC)
        val copyR = minOf(old.size, newR)
        for (i in 0 until copyR) {
            val copyC = minOf(old[i].size, newC)
            for (j in 0 until copyC) {
                next[i][j] = old[i][j].copy()
            }
        }
        return next
    }

    @Synchronized
    fun clearAll() {
        mainGrid = createGrid(rows, cols)
        altGrid = createGrid(rows, cols)
        scrollback.clear()
        cursorRow = 0
        cursorCol = 0
    }

    @Synchronized
    fun feed(text: String) {
        for (ch in text) {
            when (state) {
                ParseState.NORMAL -> handleNormalChar(ch)
                ParseState.ESC -> handleEscChar(ch)
                ParseState.CSI -> handleCsiChar(ch)
                ParseState.OSC -> handleOscChar(ch)
                ParseState.CHARSET -> state = ParseState.NORMAL
            }
        }
    }

    private fun handleNormalChar(ch: Char) {
        when (ch) {
            '\u001B' -> {
                state = ParseState.ESC
                seqBuf.clear()
            }
            '\r' -> cursorCol = 0
            '\n' -> lineFeed()
            '\b' -> if (cursorCol > 0) cursorCol--
            '\t' -> {
                val nextStop = ((cursorCol / 8) + 1) * 8
                cursorCol = minOf(nextStop, cols - 1)
            }
            '\u0007' -> Unit // BEL
            else -> {
                if (ch.code >= 32) {
                    if (cursorCol >= cols) {
                        cursorCol = 0
                        lineFeed()
                    }
                    activeGrid[cursorRow][cursorCol] = Cell(
                        ch = ch,
                        fgCode = curFg,
                        bgCode = curBg,
                        bold = curBold,
                        inverse = curInverse
                    )
                    cursorCol++
                }
            }
        }
    }

    private fun handleEscChar(ch: Char) {
        when (ch) {
            '[' -> {
                state = ParseState.CSI
                seqBuf.clear()
            }
            ']' -> {
                state = ParseState.OSC
                seqBuf.clear()
            }
            '7' -> {
                savedRow = cursorRow
                savedCol = cursorCol
                state = ParseState.NORMAL
            }
            '8' -> {
                cursorRow = savedRow.coerceIn(0, rows - 1)
                cursorCol = savedCol.coerceIn(0, cols - 1)
                state = ParseState.NORMAL
            }
            'M' -> {
                // Reverse index
                if (cursorRow == scrollTop) scrollDownRegion() else if (cursorRow > 0) cursorRow--
                state = ParseState.NORMAL
            }
            'c' -> {
                clearAll()
                state = ParseState.NORMAL
            }
            '(', ')', '*', '+' -> {
                // Charset designation: the next character selects the charset, consume it
                state = ParseState.CHARSET
            }
            '#', '%' -> {
                // DEC line attributes / charset selection: consume one following char
                state = ParseState.CHARSET
            }
            else -> state = ParseState.NORMAL
        }
    }

    private fun handleOscChar(ch: Char) {
        if (ch == '\u0007' || (ch == '\\' && seqBuf.endsWith("\u001B"))) {
            state = ParseState.NORMAL
            seqBuf.clear()
        } else {
            seqBuf.append(ch)
            if (seqBuf.length > 512) {
                state = ParseState.NORMAL
                seqBuf.clear()
            }
        }
    }

    private fun handleCsiChar(ch: Char) {
        if (ch.code in 0x40..0x7E) {
            executeCsi(seqBuf.toString(), ch)
            seqBuf.clear()
            state = ParseState.NORMAL
        } else {
            seqBuf.append(ch)
            if (seqBuf.length > 64) {
                seqBuf.clear()
                state = ParseState.NORMAL
            }
        }
    }

    private fun executeCsi(paramsRaw: String, cmd: Char) {
        val isPrivate = paramsRaw.startsWith("?")
        val clean = if (isPrivate) paramsRaw.drop(1) else paramsRaw
        val params = if (clean.isEmpty()) emptyList() else clean.split(";").map { it.toIntOrNull() ?: 0 }
        val p1 = params.getOrElse(0) { 0 }
        val p2 = params.getOrElse(1) { 0 }

        when (cmd) {
            'H', 'f' -> {
                cursorRow = ((if (p1 <= 0) 1 else p1) - 1).coerceIn(0, rows - 1)
                cursorCol = ((if (p2 <= 0) 1 else p2) - 1).coerceIn(0, cols - 1)
            }
            'A' -> cursorRow = (cursorRow - maxOf(1, p1)).coerceAtLeast(0)
            'B' -> cursorRow = (cursorRow + maxOf(1, p1)).coerceAtMost(rows - 1)
            'C' -> cursorCol = (cursorCol + maxOf(1, p1)).coerceAtMost(cols - 1)
            'D' -> cursorCol = (cursorCol - maxOf(1, p1)).coerceAtLeast(0)
            'G' -> cursorCol = ((if (p1 <= 0) 1 else p1) - 1).coerceIn(0, cols - 1)
            'd' -> cursorRow = ((if (p1 <= 0) 1 else p1) - 1).coerceIn(0, rows - 1)
            'J' -> eraseDisplay(p1)
            'K' -> eraseLine(p1)
            'r' -> {
                val top = ((if (p1 <= 0) 1 else p1) - 1).coerceIn(0, rows - 1)
                val bot = ((if (p2 <= 0) rows else p2) - 1).coerceIn(top, rows - 1)
                scrollTop = top
                scrollBottom = bot
                cursorRow = 0
                cursorCol = 0
            }
            'L' -> repeat(maxOf(1, p1)) { scrollDownRegion(cursorRow) }
            'M' -> repeat(maxOf(1, p1)) { scrollUpRegion(cursorRow) }
            'P' -> {
                val count = maxOf(1, p1)
                val row = activeGrid[cursorRow]
                for (c in cursorCol until cols) {
                    row[c] = if (c + count < cols) row[c + count] else Cell()
                }
            }
            'X' -> {
                val count = maxOf(1, p1)
                val row = activeGrid[cursorRow]
                for (c in cursorCol until minOf(cols, cursorCol + count)) {
                    row[c] = Cell()
                }
            }
            'm' -> applySgr(params.ifEmpty { listOf(0) })
            'h' -> if (isPrivate && (p1 == 1049 || p1 == 47 || p1 == 1047)) {
                useAltBuffer = true
                altGrid = createGrid(rows, cols)
                cursorRow = 0
                cursorCol = 0
            }
            'l' -> if (isPrivate && (p1 == 1049 || p1 == 47 || p1 == 1047)) {
                useAltBuffer = false
                cursorRow = cursorRow.coerceIn(0, rows - 1)
                cursorCol = cursorCol.coerceIn(0, cols - 1)
            }
            's' -> { savedRow = cursorRow; savedCol = cursorCol }
            'u' -> {
                cursorRow = savedRow.coerceIn(0, rows - 1)
                cursorCol = savedCol.coerceIn(0, cols - 1)
            }
        }
    }

    private fun applySgr(codes: List<Int>) {
        var i = 0
        while (i < codes.size) {
            when (val code = codes[i]) {
                0 -> { curFg = -1; curBg = -1; curBold = false; curInverse = false }
                1 -> curBold = true
                22 -> curBold = false
                7 -> curInverse = true
                27 -> curInverse = false
                in 30..37, in 90..97 -> curFg = code
                39 -> curFg = -1
                in 40..47, in 100..107 -> curBg = code
                49 -> curBg = -1
                38 -> {
                    if (i + 2 < codes.size && codes[i + 1] == 5) {
                        curFg = 1000 + codes[i + 2]
                        i += 2
                    } else if (i + 4 < codes.size && codes[i + 1] == 2) {
                        i += 4
                    }
                }
                48 -> {
                    if (i + 2 < codes.size && codes[i + 1] == 5) {
                        curBg = 1000 + codes[i + 2]
                        i += 2
                    } else if (i + 4 < codes.size && codes[i + 1] == 2) {
                        i += 4
                    }
                }
            }
            i++
        }
    }

    private fun eraseDisplay(mode: Int) {
        when (mode) {
            2, 3 -> {
                for (r in 0 until rows) {
                    for (c in 0 until cols) activeGrid[r][c] = Cell()
                }
            }
            0 -> {
                eraseLine(0)
                for (r in (cursorRow + 1) until rows) {
                    for (c in 0 until cols) activeGrid[r][c] = Cell()
                }
            }
            1 -> {
                eraseLine(1)
                for (r in 0 until cursorRow) {
                    for (c in 0 until cols) activeGrid[r][c] = Cell()
                }
            }
        }
    }

    private fun eraseLine(mode: Int) {
        val row = activeGrid[cursorRow]
        when (mode) {
            0 -> for (c in cursorCol until cols) row[c] = Cell()
            1 -> for (c in 0..cursorCol.coerceAtMost(cols - 1)) row[c] = Cell()
            2 -> for (c in 0 until cols) row[c] = Cell()
        }
    }

    private fun lineFeed() {
        if (cursorRow == scrollBottom) {
            scrollUpRegion(scrollTop)
        } else if (cursorRow < rows - 1) {
            cursorRow++
        }
    }

    private fun scrollUpRegion(fromRow: Int = scrollTop) {
        if (!useAltBuffer && fromRow == 0 && scrollBottom == rows - 1) {
            scrollback.addLast(mainGrid[0].map { it.copy() }.toTypedArray())
            while (scrollback.size > maxScrollback) scrollback.removeFirst()
        }
        for (r in fromRow until scrollBottom) {
            activeGrid[r] = activeGrid[r + 1]
        }
        activeGrid[scrollBottom] = Array(cols) { Cell() }
    }

    private fun scrollDownRegion(fromRow: Int = scrollTop) {
        for (r in scrollBottom downTo fromRow + 1) {
            activeGrid[r] = activeGrid[r - 1]
        }
        activeGrid[fromRow] = Array(cols) { Cell() }
    }

    @Synchronized
    fun renderAnnotated(palette: TerminalPalette): AnnotatedString {
        val lines = mutableListOf<Array<Cell>>()
        if (!useAltBuffer) {
            lines.addAll(scrollback)
        }
        val activeStartIndex = lines.size
        for (r in 0 until rows) {
            lines.add(activeGrid[r])
        }

        // Trim trailing completely empty lines in normal buffer for clean scroll
        var lastNonEmpty = lines.lastIndex
        if (!useAltBuffer) {
            while (lastNonEmpty > activeStartIndex + cursorRow && lines[lastNonEmpty].all { it.ch == ' ' && it.bgCode == -1 }) {
                lastNonEmpty--
            }
        }

        return buildAnnotatedString {
            for (idx in 0..lastNonEmpty) {
                val row = lines[idx]
                val isCursorRow = idx == activeStartIndex + cursorRow
                var lineEnd = row.lastIndex
                while (lineEnd >= 0 && row[lineEnd].ch == ' ' && row[lineEnd].bgCode == -1 && !(isCursorRow && lineEnd == cursorCol)) {
                    lineEnd--
                }
                if (isCursorRow && cursorCol > lineEnd) {
                    lineEnd = cursorCol.coerceAtMost(row.lastIndex)
                }

                for (c in 0..lineEnd) {
                    val cell = row[c]
                    val isCursorCell = isCursorRow && c == cursorCol
                    var fg = mapColor(cell.fgCode, palette, isBg = false)
                    var bg = mapColor(cell.bgCode, palette, isBg = true)
                    if (cell.inverse || isCursorCell) {
                        val tmp = fg
                        fg = if (bg == Color.Transparent) palette.bg else bg
                        bg = tmp
                    }
                    pushStyle(
                        SpanStyle(
                            color = fg,
                            background = bg,
                            fontWeight = if (cell.bold) FontWeight.Bold else FontWeight.Normal
                        )
                    )
                    append(cell.ch)
                    pop()
                }
                if (idx < lastNonEmpty) append('\n')
            }
        }
    }

    private fun mapColor(code: Int, palette: TerminalPalette, isBg: Boolean): Color {
        if (code == -1) return if (isBg) Color.Transparent else palette.fg
        if (code >= 1000) {
            val idx = code - 1000
            return when (idx) {
                0, 8 -> Color(0xFF475569)
                1, 9 -> palette.red
                2, 10 -> palette.green
                3, 11 -> palette.yellow
                4, 12 -> palette.blue
                5, 13 -> palette.magenta
                6, 14 -> palette.cyan
                7, 15 -> palette.fg
                in 16..231 -> {
                    val v = idx - 16
                    val r = ((v / 36) * 51)
                    val g = (((v / 6) % 6) * 51)
                    val b = ((v % 6) * 51)
                    Color(r, g, b)
                }
                in 232..255 -> {
                    val gray = 8 + (idx - 232) * 10
                    Color(gray, gray, gray)
                }
                else -> if (isBg) Color.Transparent else palette.fg
            }
        }
        return when (code) {
            30, 40, 90, 100 -> Color(0xFF475569)
            31, 41, 91, 101 -> palette.red
            32, 42, 92, 102 -> palette.green
            33, 43, 93, 103 -> palette.yellow
            34, 44, 94, 104 -> palette.blue
            35, 45, 95, 105 -> palette.magenta
            36, 46, 96, 106 -> palette.cyan
            37, 47, 97, 107 -> palette.fg
            else -> if (isBg) Color.Transparent else palette.fg
        }
    }
}
