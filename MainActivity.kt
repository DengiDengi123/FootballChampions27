package com.footballchampions27.game

import android.app.Activity
import android.os.Bundle
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.LinearGradient
import android.graphics.Paint
import android.graphics.RectF
import android.graphics.Shader
import android.view.MotionEvent
import android.view.View
import kotlin.math.abs
import kotlin.math.hypot
import kotlin.math.max
import kotlin.math.min
import kotlin.random.Random

class MainActivity : Activity() {
    @Suppress("DEPRECATION")
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        window.decorView.systemUiVisibility =
            (View.SYSTEM_UI_FLAG_FULLSCREEN or View.SYSTEM_UI_FLAG_HIDE_NAVIGATION or
             View.SYSTEM_UI_FLAG_IMMERSIVE_STICKY or View.SYSTEM_UI_FLAG_LAYOUT_STABLE)
        setContentView(FootballGameView(this))
    }
}

private enum class Screen { MENU, CAREER, TABLE, SQUAD, MATCH, PAUSE, RESULT }

private data class Club(
    val name: String,
    val shortName: String,
    val color: Int,
    val strength: Int
)

private data class Standing(
    var played: Int = 0,
    var won: Int = 0,
    var drawn: Int = 0,
    var lost: Int = 0,
    var gf: Int = 0,
    var ga: Int = 0,
    var points: Int = 0
) {
    val gd: Int get() = gf - ga
}

private data class Player(
    val team: Int,
    val number: Int,
    val name: String,
    val role: String,
    var x: Float,
    var y: Float,
    val homeX: Float,
    val homeY: Float,
    var stamina: Float = 100f
)

private class FootballGameView(context: android.content.Context) : View(context) {
    private val paint = Paint(Paint.ANTI_ALIAS_FLAG)
    private val text = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        color = Color.WHITE
        textAlign = Paint.Align.CENTER
        typeface = android.graphics.Typeface.create("sans-serif", android.graphics.Typeface.BOLD)
    }
    private val prefs = context.getSharedPreferences("fc27_save", android.content.Context.MODE_PRIVATE)

    private val clubs = listOf(
        Club("QARABAG", "QAR", Color.rgb(28, 65, 125), 86),
        Club("SABAH", "SAB", Color.rgb(230, 35, 65), 82),
        Club("NEFTCHI", "NEF", Color.rgb(28, 28, 34), 79),
        Club("ZIRA", "ZIR", Color.rgb(108, 45, 128), 76),
        Club("SUMQAYIT", "SUM", Color.rgb(35, 130, 190), 74),
        Club("TURAN TOVUZ", "TUR", Color.rgb(220, 180, 35), 73),
        Club("KAPAZ", "KAP", Color.rgb(45, 120, 65), 70),
        Club("SHAMAKHI", "SHA", Color.rgb(110, 90, 85), 71)
    )

    private val rosterNames = listOf(
        "A. MAMMADOV", "R. ALIYEV", "M. HUSEYNOV", "E. ISMAYILOV", "T. JAFAROV",
        "N. RAHIMOV", "F. ABBASOV", "K. GULIYEV", "S. HASANOV", "A. IBRAHIMLI",
        "V. MUSTAFAYEV"
    )
    private val rosterRoles = listOf("GK", "RB", "CB", "CB", "LB", "CM", "CM", "AM", "RW", "ST", "LW")
    private val rosterNumbers = listOf(1, 2, 4, 5, 3, 6, 8, 10, 7, 9, 11)

    private var screen = Screen.MENU
    private var tableFromMenu = false
    private var selectedClub = prefs.getInt("club", 0).coerceIn(clubs.indices)
    private var careerRound = prefs.getInt("round", 0)
    private var seasonNumber = prefs.getInt("season", 1)
    private val standings = Array(clubs.size) { i ->
        Standing(
            prefs.getInt("p$i", 0), prefs.getInt("w$i", 0), prefs.getInt("d$i", 0),
            prefs.getInt("l$i", 0), prefs.getInt("gf$i", 0), prefs.getInt("ga$i", 0),
            prefs.getInt("pts$i", 0)
        )
    }

    private var opponentClub = 1
    private var userIsHome = true
    private var careerMatch = false
    private var userGoals = 0
    private var opponentGoals = 0
    private var elapsedSeconds = 0f
    private var matchDuration = 150f
    private var matchMessage = "MOVE • PASS • SHOOT • TACKLE"
    private var resultSaved = false

    private val players = mutableListOf<Player>()
    private var selectedPlayer = 9
    private var ballX = .50f
    private var ballY = .50f
    private var ballVx = 0f
    private var ballVy = 0f
    private var ballOwner = 9
    private var joystickPointer = -1
    private var joystickX = 0f
    private var joystickY = 0f
    private var joystickDx = 0f
    private var joystickDy = 0f
    private var sprinting = false
    private var pausedFromMatch = false
    private var goalPause = 0f
    private var lastFrame = System.nanoTime()
    private var aiClock = 0f

    init {
        isFocusable = true
    }

    override fun onDraw(canvas: Canvas) {
        super.onDraw(canvas)
        val w = width.toFloat().coerceAtLeast(1f)
        val h = height.toFloat().coerceAtLeast(1f)
        when (screen) {
            Screen.MENU -> drawMenu(canvas, w, h)
            Screen.CAREER -> drawCareer(canvas, w, h)
            Screen.TABLE -> drawTable(canvas, w, h)
            Screen.SQUAD -> drawSquad(canvas, w, h)
            Screen.MATCH -> {
                updateMatch()
                drawMatch(canvas, w, h)
                postInvalidateDelayed(16)
            }
            Screen.PAUSE -> drawPause(canvas, w, h)
            Screen.RESULT -> drawResult(canvas, w, h)
        }
    }

    private fun fill(c: Canvas, color: Int, l: Float = 0f, t: Float = 0f, r: Float = width.toFloat(), b: Float = height.toFloat()) {
        paint.shader = null
        paint.style = Paint.Style.FILL
        paint.color = color
        c.drawRect(l, t, r, b, paint)
    }

    private fun background(c: Canvas, w: Float, h: Float) {
        paint.shader = LinearGradient(0f, 0f, w, h, intArrayOf(Color.rgb(7, 18, 31), Color.rgb(12, 47, 57), Color.rgb(8, 22, 36)), null, Shader.TileMode.CLAMP)
        c.drawRect(0f, 0f, w, h, paint)
        paint.shader = null
        paint.color = 0x2433C78A
        paint.style = Paint.Style.FILL
        for (i in 0..5) {
            val x = (i * .19f + .02f) * w
            c.drawCircle(x, h * .16f, h * .09f, paint)
        }
    }

    private fun drawLabel(c: Canvas, value: String, x: Float, y: Float, size: Float, color: Int = Color.WHITE) {
        text.color = color
        text.textSize = size
        c.drawText(value, x, y, text)
    }

    private fun drawButton(c: Canvas, w: Float, h: Float, label: String, cx: Float, cy: Float, bw: Float = .36f, bh: Float = .105f, accent: Boolean = false) {
        val rect = RectF((cx - bw / 2f) * w, (cy - bh / 2f) * h, (cx + bw / 2f) * w, (cy + bh / 2f) * h)
        paint.style = Paint.Style.FILL
        paint.color = if (accent) Color.rgb(28, 154, 104) else 0xDD203447.toInt()
        c.drawRoundRect(rect, 14f, 14f, paint)
        paint.style = Paint.Style.STROKE
        paint.strokeWidth = 1.5f
        paint.color = if (accent) Color.rgb(116, 236, 185) else 0xFF587181.toInt()
        c.drawRoundRect(rect, 14f, 14f, paint)
        drawLabel(c, label, rect.centerX(), rect.centerY() + h * .012f, h * .034f)
    }

    private fun drawMenu(c: Canvas, w: Float, h: Float) {
        background(c, w, h)
        drawLabel(c, "FOOTBALL", w * .5f, h * .18f, h * .085f)
        drawLabel(c, "CHAMPIONS 27", w * .5f, h * .28f, h * .105f, Color.rgb(91, 232, 176))
        drawLabel(c, "THE FOOTBALL SEASON STARTS HERE", w * .5f, h * .36f, h * .026f, 0xFFB8CDD4.toInt())
        drawButton(c, w, h, "CAREER MODE", .5f, .49f, .42f, .115f, true)
        drawButton(c, w, h, "QUICK MATCH", .5f, .63f, .42f, .115f)
        drawButton(c, w, h, "LEAGUE TABLE", .5f, .77f, .42f, .115f)
        drawLabel(c, "VERSION 1.0 • OFFLINE", w * .5f, h * .94f, h * .023f, 0xFF91A9B3.toInt())
    }

    private fun drawCareer(c: Canvas, w: Float, h: Float) {
        background(c, w, h)
        drawLabel(c, "CAREER", w * .5f, h * .13f, h * .075f)
        drawLabel(c, "AZERBAIJAN PREMIER LEAGUE", w * .5f, h * .22f, h * .03f, 0xFF9EC9C2.toInt())
        val club = clubs[selectedClub]
        paint.color = club.color
        c.drawRoundRect(RectF(w * .34f, h * .28f, w * .66f, h * .48f), 18f, 18f, paint)
        drawLabel(c, club.shortName, w * .5f, h * .405f, h * .105f)
        drawLabel(c, club.name, w * .5f, h * .535f, h * .04f)
        drawLabel(c, "SEASON $seasonNumber  •  ROUND ${min(careerRound + 1, 7)} / 7", w * .5f, h * .60f, h * .027f, 0xFFC6D4D7.toInt())
        drawButton(c, w, h, "‹", .285f, .38f, .09f, .13f)
        drawButton(c, w, h, "›", .715f, .38f, .09f, .13f)
        if (careerRound >= clubs.size - 1) {
            drawLabel(c, "SEASON COMPLETE", w * .5f, h * .67f, h * .032f, Color.rgb(255, 219, 112))
            drawButton(c, w, h, "START NEW SEASON", .5f, .76f, .37f, .105f, true)
        } else {
            val opponent = nextOpponent(selectedClub, careerRound)
            drawLabel(c, "NEXT MATCH  •  ${clubs[opponent].name}", w * .5f, h * .67f, h * .032f, Color.rgb(255, 219, 112))
            drawButton(c, w, h, "PLAY NEXT MATCH", .5f, .76f, .37f, .105f, true)
        }
        drawButton(c, w, h, "TABLE", .36f, .90f, .20f, .085f)
        drawButton(c, w, h, "SQUAD", .64f, .90f, .20f, .085f)
    }

    private fun drawTable(c: Canvas, w: Float, h: Float) {
        background(c, w, h)
        drawLabel(c, "LEAGUE TABLE", w * .5f, h * .10f, h * .065f)
        drawLabel(c, "AZERBAIJAN PREMIER LEAGUE  •  SEASON $seasonNumber", w * .5f, h * .17f, h * .024f, 0xFFB8CDD4.toInt())
        val sorted = clubs.indices.sortedWith(
            compareByDescending<Int> { standings[it].points }
                .thenByDescending { standings[it].gd }
                .thenByDescending { standings[it].gf }
        )
        val top = h * .24f
        val rowH = h * .071f
        val left = w * .12f
        val right = w * .88f
        paint.color = 0xCC203747.toInt()
        c.drawRoundRect(RectF(left, top - rowH * .58f, right, top + rowH * .48f), 8f, 8f, paint)
        drawLabel(c, "#", w * .15f, top, h * .025f, 0xFFB5CDD0.toInt())
        drawLabel(c, "CLUB", w * .31f, top, h * .025f, 0xFFB5CDD0.toInt())
        drawLabel(c, "P", w * .58f, top, h * .025f, 0xFFB5CDD0.toInt())
        drawLabel(c, "GD", w * .68f, top, h * .025f, 0xFFB5CDD0.toInt())
        drawLabel(c, "PTS", w * .80f, top, h * .025f, 0xFFB5CDD0.toInt())
        sorted.forEachIndexed { position, index ->
            val y = top + rowH * (position + 1)
            if (index == selectedClub) {
                paint.color = 0x6638D9A2
                c.drawRoundRect(RectF(left, y - rowH * .48f, right, y + rowH * .43f), 7f, 7f, paint)
            }
            val s = standings[index]
            drawLabel(c, "${position + 1}", w * .15f, y, h * .029f, if (position == 0) Color.rgb(255, 218, 111) else Color.WHITE)
            drawLabel(c, clubs[index].name, w * .31f, y, h * .026f)
            drawLabel(c, "${s.played}", w * .58f, y, h * .027f, 0xFFC5D5D8.toInt())
            drawLabel(c, "${if (s.gd > 0) "+" else ""}${s.gd}", w * .68f, y, h * .027f, 0xFFC5D5D8.toInt())
            drawLabel(c, "${s.points}", w * .80f, y, h * .03f, Color.rgb(124, 236, 184))
        }
        drawButton(c, w, h, "BACK", .5f, .92f, .22f, .085f)
    }

    private fun drawSquad(c: Canvas, w: Float, h: Float) {
        background(c, w, h)
        drawLabel(c, "${clubs[selectedClub].name} • SQUAD", w * .5f, h * .11f, h * .061f)
        drawLabel(c, "STARTING XI  •  4-3-3", w * .5f, h * .19f, h * .027f, 0xFF9EC9C2.toInt())
        val startY = h * .29f
        val lineH = h * .052f
        rosterNames.forEachIndexed { i, name ->
            val y = startY + i * lineH
            paint.color = if (i == 0) 0xAA6D5530.toInt() else 0x88304758.toInt()
            c.drawRoundRect(RectF(w * .22f, y - lineH * .42f, w * .78f, y + lineH * .38f), 7f, 7f, paint)
            drawLabel(c, "${rosterNumbers[i]}", w * .27f, y + h * .009f, h * .025f, Color.rgb(125, 235, 180))
            drawLabel(c, name, w * .46f, y + h * .009f, h * .024f)
            drawLabel(c, rosterRoles[i], w * .70f, y + h * .009f, h * .023f, 0xFFB8CDD4.toInt())
        }
        drawLabel(c, "SUBSTITUTES AND PLAYER EDITOR: COMING IN A FUTURE UPDATE", w * .5f, h * .90f, h * .018f, 0xFF92A9B2.toInt())
        drawButton(c, w, h, "BACK", .5f, .96f, .20f, .07f)
    }

    private fun drawMatch(c: Canvas, w: Float, h: Float) {
        drawPitch(c, w, h)
        drawPlayers(c, w, h)
        drawBall(c, w, h)
        drawMatchHud(c, w, h)
        drawControls(c, w, h)
    }

    private fun drawPitch(c: Canvas, w: Float, h: Float) {
        c.drawColor(Color.rgb(14, 102, 52))
        paint.shader = null
        paint.style = Paint.Style.FILL
        for (i in 0..11) {
            if (i % 2 == 0) {
                paint.color = Color.rgb(24, 119, 61)
                c.drawRect(i * w / 12f, 0f, (i + 1) * w / 12f, h, paint)
            }
        }
        paint.style = Paint.Style.STROKE
        paint.color = Color.WHITE
        paint.strokeWidth = 2.4f
        c.drawRect(w * .025f, h * .045f, w * .975f, h * .955f, paint)
        c.drawLine(w * .5f, h * .045f, w * .5f, h * .955f, paint)
        c.drawCircle(w * .5f, h * .5f, h * .14f, paint)
        c.drawCircle(w * .5f, h * .5f, 3f, paint)
        c.drawRect(w * .025f, h * .22f, w * .15f, h * .78f, paint)
        c.drawRect(w * .85f, h * .22f, w * .975f, h * .78f, paint)
        c.drawRect(w * .025f, h * .37f, w * .07f, h * .63f, paint)
        c.drawRect(w * .93f, h * .37f, w * .975f, h * .63f, paint)
        c.drawRect(0f, h * .43f, w * .025f, h * .57f, paint)
        c.drawRect(w * .975f, h * .43f, w, h * .57f, paint)
    }

    private fun drawPlayers(c: Canvas, w: Float, h: Float) {
        players.forEachIndexed { index, p ->
            val x = p.x * w
            val y = p.y * h
            val radius = if (p.role == "GK") h * .025f else h * .020f
            paint.style = Paint.Style.FILL
            paint.color = when {
                p.role == "GK" && p.team == 0 -> Color.rgb(255, 190, 45)
                p.role == "GK" -> Color.rgb(177, 100, 226)
                p.team == 0 -> clubs[selectedClub].color
                else -> clubs[opponentClub].color
            }
            c.drawCircle(x, y, radius, paint)
            if (index == selectedPlayer) {
                paint.color = Color.YELLOW
                paint.style = Paint.Style.STROKE
                paint.strokeWidth = 3f
                c.drawCircle(x, y, radius + h * .010f, paint)
            }
            text.color = Color.WHITE
            text.textSize = h * .020f
            c.drawText("${p.number}", x, y + text.textSize * .34f, text)
        }
    }

    private fun drawBall(c: Canvas, w: Float, h: Float) {
        paint.style = Paint.Style.FILL
        paint.color = Color.WHITE
        c.drawCircle(ballX * w, ballY * h, h * .012f, paint)
        paint.style = Paint.Style.STROKE
        paint.strokeWidth = 1.5f
        paint.color = Color.BLACK
        c.drawCircle(ballX * w, ballY * h, h * .012f, paint)
    }

    private fun drawMatchHud(c: Canvas, w: Float, h: Float) {
        paint.style = Paint.Style.FILL
        paint.color = 0xE8111D29.toInt()
        c.drawRoundRect(RectF(w * .30f, h * .012f, w * .70f, h * .105f), 12f, 12f, paint)
        text.color = Color.WHITE
        text.textSize = h * .031f
        c.drawText("${clubs[selectedClub].shortName}  $userGoals : $opponentGoals  ${clubs[opponentClub].shortName}", w * .5f, h * .052f, text)
        text.textSize = h * .022f
        c.drawText(matchClock(), w * .5f, h * .086f, text)
        drawLabel(c, matchMessage, w * .5f, h * .145f, h * .022f, 0xFFF1F5E8.toInt())
        drawSmallButton(c, w * .94f, h * .055f, "Ⅱ", w, h)
    }

    private fun drawControls(c: Canvas, w: Float, h: Float) {
        paint.style = Paint.Style.FILL
        paint.color = 0x77304050
        c.drawCircle(w * .14f, h * .82f, h * .125f, paint)
        paint.color = 0xBB8DA7B5.toInt()
        c.drawCircle(w * (.14f + joystickDx * .065f), h * (.82f + joystickDy * .065f), h * .048f, paint)
        drawActionButton(c, w, h, "PASS", .72f, .86f, Color.rgb(35, 125, 185))
        drawActionButton(c, w, h, "SHOOT", .90f, .86f, Color.rgb(190, 78, 55))
        drawActionButton(c, w, h, "TACKLE", .72f, .64f, Color.rgb(184, 127, 40))
        drawActionButton(c, w, h, if (sprinting) "SPRINT ON" else "SPRINT", .90f, .64f, Color.rgb(40, 135, 90))
    }

    private fun drawSmallButton(c: Canvas, x: Float, y: Float, label: String, w: Float, h: Float) {
        paint.style = Paint.Style.FILL
        paint.color = 0xDD203447.toInt()
        c.drawRoundRect(RectF(x - w * .035f, y - h * .04f, x + w * .035f, y + h * .04f), 8f, 8f, paint)
        drawLabel(c, label, x, y + h * .012f, h * .035f)
    }

    private fun drawActionButton(c: Canvas, w: Float, h: Float, label: String, cx: Float, cy: Float, color: Int) {
        paint.style = Paint.Style.FILL
        paint.color = 0xC8101B27.toInt()
        c.drawRoundRect(RectF((cx - .075f) * w, (cy - .075f) * h, (cx + .075f) * w, (cy + .075f) * h), 14f, 14f, paint)
        paint.color = color
        c.drawCircle(cx * w, cy * h, h * .027f, paint)
        drawLabel(c, label, cx * w, cy * h + h * .008f, h * .023f)
    }

    private fun drawPause(c: Canvas, w: Float, h: Float) {
        drawMatch(c, w, h)
        paint.color = 0xD9001018.toInt()
        c.drawRect(0f, 0f, w, h, paint)
        drawLabel(c, "PAUSED", w * .5f, h * .34f, h * .09f)
        drawButton(c, w, h, "RESUME", .5f, .49f, .34f, .11f, true)
        drawButton(c, w, h, "QUIT TO MENU", .5f, .64f, .34f, .11f)
    }

    private fun drawResult(c: Canvas, w: Float, h: Float) {
        background(c, w, h)
        drawLabel(c, "FULL TIME", w * .5f, h * .22f, h * .075f)
        drawLabel(c, clubs[selectedClub].name, w * .30f, h * .43f, h * .04f)
        drawLabel(c, "$userGoals  :  $opponentGoals", w * .5f, h * .51f, h * .11f, Color.rgb(116, 236, 185))
        drawLabel(c, clubs[opponentClub].name, w * .70f, h * .43f, h * .04f)
        val outcome = when {
            userGoals > opponentGoals -> "VICTORY"
            userGoals < opponentGoals -> "DEFEAT"
            else -> "DRAW"
        }
        drawLabel(c, outcome, w * .5f, h * .62f, h * .06f, Color.rgb(255, 218, 111))
        drawButton(c, w, h, if (careerMatch) "CONTINUE" else "MAIN MENU", .5f, .80f, .36f, .12f, true)
    }

    private fun drawPauseHit(c: Canvas, w: Float, h: Float) {
        // Kept separate so pause screens use the same live pitch background.
        drawMatch(c, w, h)
    }

    private fun updateMatch() {
        val now = System.nanoTime()
        val dt = ((now - lastFrame) / 1_000_000_000f).coerceIn(0f, .05f)
        lastFrame = now
        if (screen != Screen.MATCH || goalPause > 0f) {
            goalPause = (goalPause - dt).coerceAtLeast(0f)
            return
        }
        elapsedSeconds += dt
        if (elapsedSeconds >= matchDuration) {
            elapsedSeconds = matchDuration
            screen = Screen.RESULT
            if (!resultSaved) {
                resultSaved = true
            }
            invalidate()
            return
        }

        val selected = players.getOrNull(selectedPlayer)
        if (selected != null) {
            val speed = if (sprinting && selected.stamina > 0f) .37f else .24f
            selected.x = (selected.x + joystickDx * speed * dt).coerceIn(.035f, .965f)
            selected.y = (selected.y + joystickDy * speed * dt).coerceIn(.07f, .93f)
            if (sprinting && (abs(joystickDx) + abs(joystickDy) > .2f)) {
                selected.stamina = (selected.stamina - 23f * dt).coerceAtLeast(0f)
            } else {
                selected.stamina = (selected.stamina + 8f * dt).coerceAtMost(100f)
            }
            if (ballOwner == selectedPlayer) {
                ballX = selected.x + .026f
                ballY = selected.y
            } else if (ballOwner < 0 && distance(selected.x, selected.y, ballX, ballY) < .035f) {
                ballOwner = selectedPlayer
                matchMessage = "BALL CONTROL"
            }
        }

        updateAi(dt)
        updateBall(dt)
        aiClock += dt
        if (aiClock > .25f) {
            aiClock = 0f
            if (ballOwner < 0) {
                val nearestHome = players.indices.filter { players[it].team == 0 && players[it].role != "GK" }
                    .minByOrNull { distance(players[it].x, players[it].y, ballX, ballY) }
                if (nearestHome != null && distance(players[nearestHome].x, players[nearestHome].y, ballX, ballY) < .035f) {
                    ballOwner = nearestHome
                    selectedPlayer = nearestHome
                }
            }
        }
        invalidate()
    }

    private fun updateAi(dt: Float) {
        val owner = players.getOrNull(ballOwner)
        // Teammates return toward their formation and create passing lanes.
        players.filter { it.team == 0 && it.role != "GK" && players.indexOf(it) != selectedPlayer && it !== owner }.forEach { p ->
            val shift = if (ballOwner >= 0 && players[ballOwner].team == 0) .025f else 0f
            moveToward(p, (p.homeX + shift).coerceAtMost(.91f), p.homeY, .10f, dt)
        }
        // Opponent shape moves toward the ball; the closest outfielder presses.
        val opponents = players.filter { it.team == 1 && it.role != "GK" }
        val chaser = opponents.minByOrNull { distance(it.x, it.y, ballX, ballY) }
        opponents.forEach { p ->
            val targetX = if (p === chaser) ballX + .035f else p.homeX + if (ballOwner == selectedPlayer) -.06f else 0f
            val targetY = if (p === chaser) ballY else p.homeY + (ballY - .5f) * .10f
            moveToward(p, targetX.coerceIn(.08f, .94f), targetY.coerceIn(.08f, .92f), if (p === chaser) .19f else .075f, dt)
        }
        // Goalkeepers track the ball but stay near their goal.
        val keeperAway = players.firstOrNull { it.team == 1 && it.role == "GK" }
        keeperAway?.let { moveToward(it, .945f, ballY.coerceIn(.38f, .62f), .12f, dt) }
        val keeperHome = players.firstOrNull { it.team == 0 && it.role == "GK" }
        keeperHome?.let { moveToward(it, .055f, ballY.coerceIn(.38f, .62f), .12f, dt) }

        if (owner != null && owner.team == 1) {
            owner.x = (owner.x - .065f * dt).coerceAtLeast(.07f)
            if (owner.x < .30f && Random.nextFloat() < .018f) {
                ballOwner = -1
                ballVx = -.76f
                ballVy = (.5f - owner.y) * .45f
                matchMessage = "OPPONENT SHOOTS"
            } else {
                ballX = owner.x - .025f
                ballY = owner.y
            }
        } else if (ballOwner < 0) {
            val defender = chaser
            if (defender != null && distance(defender.x, defender.y, ballX, ballY) < .038f && ballX < .72f) {
                ballOwner = players.indexOf(defender)
                matchMessage = "OPPONENT HAS THE BALL"
            }
        }
    }

    private fun moveToward(p: Player, x: Float, y: Float, speed: Float, dt: Float) {
        val dx = x - p.x
        val dy = y - p.y
        val len = hypot(dx, dy).coerceAtLeast(.0001f)
        val step = min(len, speed * dt)
        p.x = (p.x + dx / len * step).coerceIn(.025f, .975f)
        p.y = (p.y + dy / len * step).coerceIn(.05f, .95f)
    }

    private fun updateBall(dt: Float) {
        if (ballOwner >= 0) return
        ballX += ballVx * dt
        ballY += ballVy * dt
        val friction = (1f - 1.8f * dt).coerceAtLeast(0f)
        ballVx *= friction
        ballVy *= friction
        if (ballY < .055f || ballY > .945f) {
            ballY = ballY.coerceIn(.055f, .945f)
            ballVy *= -.55f
        }
        // Keepers can stop shots close to goal.
        val keeper = if (ballVx > 0f) players.firstOrNull { it.team == 1 && it.role == "GK" }
                     else players.firstOrNull { it.team == 0 && it.role == "GK" }
        if (keeper != null && abs(ballX - keeper.x) < .035f && abs(ballY - keeper.y) < .075f) {
            ballVx *= -.18f
            ballVy *= .35f
            matchMessage = "GREAT SAVE"
        }
        if (ballX >= .985f && ballY in .42f.. .58f) {
            userGoals++
            goalScored("GOAL!")
            return
        }
        if (ballX <= .015f && ballY in .42f.. .58f) {
            opponentGoals++
            goalScored("OPPONENT GOAL")
            return
        }
        if (ballX < .02f || ballX > .98f) {
            ballVx *= -.45f
            ballX = ballX.coerceIn(.02f, .98f)
        }
        if (abs(ballVx) + abs(ballVy) < .025f) {
            ballVx = 0f
            ballVy = 0f
            if (ballOwner < 0) {
                val nearest = players.indices.minByOrNull { distance(players[it].x, players[it].y, ballX, ballY) }
                if (nearest != null && distance(players[nearest].x, players[nearest].y, ballX, ballY) < .045f) {
                    ballOwner = nearest
                    if (players[nearest].team == 0) selectedPlayer = nearest
                }
            }
        }
    }

    private fun goalScored(note: String) {
        matchMessage = note
        ballX = .5f
        ballY = .5f
        ballVx = 0f
        ballVy = 0f
        ballOwner = 9
        selectedPlayer = 9
        goalPause = .9f
    }

    private fun distance(x1: Float, y1: Float, x2: Float, y2: Float): Float = hypot(x1 - x2, y1 - y2)

    private fun passBall() {
        if (ballOwner != selectedPlayer) {
            if (ballOwner < 0 && distance(players[selectedPlayer].x, players[selectedPlayer].y, ballX, ballY) < .10f) {
                ballOwner = selectedPlayer
            } else {
                matchMessage = "GET THE BALL FIRST"
                return
            }
        }
        val current = players[selectedPlayer]
        val teammateIndex = players.indices.filter { players[it].team == 0 && it != selectedPlayer && players[it].role != "GK" }
            .maxByOrNull { players[it].x - abs(players[it].y - current.y) * .18f }
        if (teammateIndex != null) {
            ballOwner = teammateIndex
            selectedPlayer = teammateIndex
            matchMessage = "PASS COMPLETED"
        }
    }

    private fun shootBall() {
        if (ballOwner != selectedPlayer) {
            matchMessage = "GET THE BALL FIRST"
            return
        }
        val p = players[selectedPlayer]
        ballOwner = -1
        ballX = p.x + .025f
        ballY = p.y
        ballVx = .92f
        ballVy = (.5f - p.y) * .55f
        matchMessage = "SHOT!"
    }

    private fun tackle() {
        if (ballOwner >= 0 && players[ballOwner].team == 1) {
            val opponent = players[ballOwner]
            val tackler = players[selectedPlayer]
            if (distance(tackler.x, tackler.y, opponent.x, opponent.y) < .16f) {
                ballOwner = selectedPlayer
                ballX = tackler.x
                ballY = tackler.y
                matchMessage = "CLEAN TACKLE"
            } else matchMessage = "GET CLOSER TO TACKLE"
        } else if (ballOwner < 0 && distance(players[selectedPlayer].x, players[selectedPlayer].y, ballX, ballY) < .10f) {
            ballOwner = selectedPlayer
            matchMessage = "BALL WON"
        } else {
            matchMessage = "NO OPPONENT IN RANGE"
        }
    }

    private fun matchClock(): String {
        val minute = min(90, (elapsedSeconds / matchDuration * 90f).toInt())
        return "$minute'   •   ${if (userIsHome) "HOME" else "AWAY"}"
    }

    private fun buildLineup() {
        players.clear()
        val homeX = floatArrayOf(.055f, .20f, .20f, .20f, .20f, .40f, .40f, .40f, .66f, .69f, .66f)
        val homeY = floatArrayOf(.50f, .18f, .39f, .61f, .82f, .25f, .50f, .75f, .26f, .50f, .74f)
        val awayX = floatArrayOf(.945f, .80f, .80f, .80f, .80f, .60f, .60f, .60f, .34f, .31f, .34f)
        val awayY = homeY.copyOf()
        for (i in 0..10) {
            players.add(Player(0, rosterNumbers[i], rosterNames[i], rosterRoles[i], homeX[i], homeY[i], homeX[i], homeY[i]))
        }
        val awayNames = listOf("A. PETROV", "D. SMITH", "I. JONES", "M. BROWN", "K. WILSON", "A. MILLER", "J. TAYLOR", "R. DAVIS", "L. WHITE", "P. MARTIN", "S. CLARK")
        for (i in 0..10) {
            players.add(Player(1, rosterNumbers[i], awayNames[i], rosterRoles[i], awayX[i], awayY[i], awayX[i], awayY[i]))
        }
        selectedPlayer = 9
        ballX = .50f
        ballY = .50f
        ballVx = 0f
        ballVy = 0f
        ballOwner = selectedPlayer
        joystickDx = 0f
        joystickDy = 0f
    }

    private fun startMatch(opponent: Int, isCareer: Boolean, home: Boolean) {
        opponentClub = opponent.coerceIn(clubs.indices)
        careerMatch = isCareer
        userIsHome = home
        userGoals = 0
        opponentGoals = 0
        elapsedSeconds = 0f
        resultSaved = false
        matchMessage = "MOVE • PASS • SHOOT • TACKLE"
        goalPause = 0f
        sprinting = false
        buildLineup()
        lastFrame = System.nanoTime()
        screen = Screen.MATCH
        invalidate()
    }

    private fun nextOpponent(team: Int, round: Int): Int {
        val n = clubs.size
        val order = (0 until n).toMutableList()
        repeat(round.coerceIn(0, n - 2)) {
            val last = order.removeAt(n - 1)
            order.add(1, last)
        }
        for (i in 0 until n / 2) {
            val a = order[i]
            val b = order[n - 1 - i]
            if (a == team) return b
            if (b == team) return a
        }
        return (team + 1) % n
    }

    private fun isHomeForRound(team: Int, round: Int): Boolean {
        val n = clubs.size
        val order = (0 until n).toMutableList()
        repeat(round.coerceIn(0, n - 2)) {
            val last = order.removeAt(n - 1)
            order.add(1, last)
        }
        for (i in 0 until n / 2) {
            val a = order[i]
            val b = order[n - 1 - i]
            if (a == team) return (round + i) % 2 == 0
            if (b == team) return (round + i) % 2 != 0
        }
        return true
    }

    private fun updateStanding(team: Int, gf: Int, ga: Int) {
        val s = standings[team]
        s.played++
        s.gf += gf
        s.ga += ga
        when {
            gf > ga -> { s.won++; s.points += 3 }
            gf == ga -> { s.drawn++; s.points++ }
            else -> s.lost++
        }
    }

    private fun saveCareer() {
        val editor = prefs.edit()
            .putInt("club", selectedClub)
            .putInt("round", careerRound)
            .putInt("season", seasonNumber)
        standings.forEachIndexed { i, s ->
            editor.putInt("p$i", s.played).putInt("w$i", s.won).putInt("d$i", s.drawn)
                .putInt("l$i", s.lost).putInt("gf$i", s.gf).putInt("ga$i", s.ga).putInt("pts$i", s.points)
        }
        editor.apply()
    }

    private fun resetSeason() {
        standings.forEach {
            it.played = 0; it.won = 0; it.drawn = 0; it.lost = 0
            it.gf = 0; it.ga = 0; it.points = 0
        }
        careerRound = 0
        seasonNumber++
        saveCareer()
    }

    private fun simulateOtherFixtures() {
        val n = clubs.size
        val order = (0 until n).toMutableList()
        repeat(careerRound.coerceIn(0, n - 2)) {
            val last = order.removeAt(n - 1)
            order.add(1, last)
        }
        for (i in 0 until n / 2) {
            val a = order[i]
            val b = order[n - 1 - i]
            if (a == selectedClub || b == selectedClub) continue
            val home = if ((careerRound + i) % 2 == 0) a else b
            val away = if (home == a) b else a
            val baseHome = Random.nextInt(0, 4)
            val baseAway = Random.nextInt(0, 4)
            val homeGoals = (baseHome + if (clubs[home].strength > clubs[away].strength + 6) 1 else 0).coerceAtMost(5)
            val awayGoals = (baseAway + if (clubs[away].strength > clubs[home].strength + 6) 1 else 0).coerceAtMost(5)
            updateStanding(home, homeGoals, awayGoals)
            updateStanding(away, awayGoals, homeGoals)
        }
    }

    private fun recordCareerResult() {
        if (!careerMatch || resultSaved) return
        if (userIsHome) {
            updateStanding(selectedClub, userGoals, opponentGoals)
            updateStanding(opponentClub, opponentGoals, userGoals)
        } else {
            updateStanding(selectedClub, userGoals, opponentGoals)
            updateStanding(opponentClub, opponentGoals, userGoals)
        }
        simulateOtherFixtures()
        careerRound++
        resultSaved = true
        saveCareer()
    }

    private fun inside(x: Float, y: Float, cx: Float, cy: Float, bw: Float, bh: Float): Boolean =
        x >= cx - bw / 2f && x <= cx + bw / 2f && y >= cy - bh / 2f && y <= cy + bh / 2f

    override fun onTouchEvent(event: MotionEvent): Boolean {
        val w = width.toFloat().coerceAtLeast(1f)
        val h = height.toFloat().coerceAtLeast(1f)
        val x = event.x / w
        val y = event.y / h
        when (screen) {
            Screen.MENU -> if (event.action == MotionEvent.ACTION_DOWN) {
                when {
                    inside(x, y, .5f, .49f, .48f, .13f) -> screen = Screen.CAREER
                    inside(x, y, .5f, .63f, .48f, .13f) -> startMatch((selectedClub + 1) % clubs.size, false, true)
                    inside(x, y, .5f, .77f, .48f, .13f) -> { tableFromMenu = true; screen = Screen.TABLE }
                }
            }
            Screen.CAREER -> if (event.action == MotionEvent.ACTION_DOWN) {
                when {
                    inside(x, y, .285f, .38f, .13f, .16f) -> selectedClub = (selectedClub - 1 + clubs.size) % clubs.size
                    inside(x, y, .715f, .38f, .13f, .16f) -> selectedClub = (selectedClub + 1) % clubs.size
                    inside(x, y, .5f, .76f, .43f, .13f) -> {
                        if (careerRound >= clubs.size - 1) resetSeason()
                        val opp = nextOpponent(selectedClub, careerRound)
                        val home = isHomeForRound(selectedClub, careerRound)
                        startMatch(opp, true, home)
                    }
                    inside(x, y, .36f, .90f, .24f, .11f) -> { tableFromMenu = false; screen = Screen.TABLE }
                    inside(x, y, .64f, .90f, .24f, .11f) -> screen = Screen.SQUAD
                    y < .12f -> screen = Screen.MENU
                }
                saveCareer()
            }
            Screen.TABLE -> if (event.action == MotionEvent.ACTION_DOWN && y > .86f) screen = if (tableFromMenu) Screen.MENU else Screen.CAREER
            Screen.SQUAD -> if (event.action == MotionEvent.ACTION_DOWN && y > .89f) screen = Screen.CAREER
            Screen.MATCH -> handleMatchTouch(event, x, y, w, h)
            Screen.PAUSE -> if (event.action == MotionEvent.ACTION_DOWN) {
                when {
                    inside(x, y, .5f, .49f, .40f, .14f) -> {
                        screen = Screen.MATCH
                        lastFrame = System.nanoTime()
                    }
                    inside(x, y, .5f, .64f, .40f, .14f) -> screen = Screen.MENU
                }
            }
            Screen.RESULT -> if (event.action == MotionEvent.ACTION_DOWN && inside(x, y, .5f, .80f, .42f, .15f)) {
                if (careerMatch) {
                    recordCareerResult()
                    screen = Screen.CAREER
                } else {
                    screen = Screen.MENU
                }
            }
        }
        invalidate()
        return true
    }

    private fun handleMatchTouch(event: MotionEvent, x: Float, y: Float, w: Float, h: Float) {
        when (event.action) {
            MotionEvent.ACTION_DOWN -> {
                if (x > .89f && y < .12f) {
                    joystickDx = 0f
                    joystickDy = 0f
                    screen = Screen.PAUSE
                    return
                }
                if (x > .64f && y > .55f) {
                    when {
                        x > .82f && y > .75f -> shootBall()
                        x <= .82f && y > .75f -> passBall()
                        x > .82f -> sprinting = !sprinting
                        else -> tackle()
                    }
                    return
                }
                if (x < .30f && y > .62f) {
                    joystickPointer = event.getPointerId(event.actionIndex)
                    joystickX = x
                    joystickY = y
                    updateJoystick(x, y)
                    return
                }
                if (x < .80f) {
                    val nearest = players.indices.filter { players[it].team == 0 && players[it].role != "GK" }
                        .minByOrNull { distance(players[it].x, players[it].y, x, y) }
                    if (nearest != null && distance(players[nearest].x, players[nearest].y, x, y) < .15f) {
                        selectedPlayer = nearest
                        // Switching to another teammate while in possession transfers control of the ball carrier.
                        if (ballOwner >= 0 && players[ballOwner].team == 0) {
                            ballOwner = nearest
                            ballX = players[nearest].x
                            ballY = players[nearest].y
                        }
                        matchMessage = "${players[nearest].name} SELECTED"
                    }
                }
            }
            MotionEvent.ACTION_MOVE -> {
                if (joystickPointer >= 0 && event.pointerCount > 0) {
                    val index = event.findPointerIndex(joystickPointer)
                    if (index >= 0) updateJoystick(event.getX(index) / w, event.getY(index) / h)
                }
            }
            MotionEvent.ACTION_UP, MotionEvent.ACTION_CANCEL -> {
                if (joystickPointer >= 0) {
                    joystickPointer = -1
                    joystickDx = 0f
                    joystickDy = 0f
                }
            }
        }
    }

    private fun updateJoystick(x: Float, y: Float) {
        joystickDx = ((x - joystickX) / .11f).coerceIn(-1f, 1f)
        joystickDy = ((y - joystickY) / .11f).coerceIn(-1f, 1f)
        val length = hypot(joystickDx, joystickDy)
        if (length > 1f) {
            joystickDx /= length
            joystickDy /= length
        }
    }
}
