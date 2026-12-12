package com.zworld.conquest

import android.app.Activity
import android.os.Build
import android.os.Bundle
import android.util.TypedValue
import android.view.View
import android.view.WindowInsets
import android.widget.Button
import android.widget.LinearLayout
import android.widget.TextView
import java.util.Locale

class MainActivity : Activity() {
    private lateinit var view: GameView
    private lateinit var hud: TextView
    private lateinit var troops: TextView
    private lateinit var gold: TextView
    private lateinit var msg: TextView
    private lateinit var over: TextView
    private val buildButtons = LinkedHashMap<BuildType, Button>()
    private val pctButtons = LinkedHashMap<Double, Button>()
    private var fraction = 0.5
    private var armed: BuildType? = null

    override fun onCreate(state: Bundle?) {
        super.onCreate(state)
        setContentView(R.layout.activity_main)
        if (Build.VERSION.SDK_INT >= 30) window.insetsController?.hide(WindowInsets.Type.systemBars())
        view = findViewById(R.id.game)
        hud = findViewById(R.id.hud)
        troops = findViewById(R.id.troops)
        gold = findViewById(R.id.gold)
        msg = findViewById(R.id.msg)
        over = findViewById(R.id.over)

        val buildBar = findViewById<LinearLayout>(R.id.buildBar)
        for (t in BuildType.entries) buildButtons[t] = chip(buildBar) {
            armed = if (armed == t) null else t
            refreshChips()
            if (armed != null) say("Tap your land to place a ${t.label}")
        }
        val pctBar = findViewById<LinearLayout>(R.id.pctBar)
        for (f in listOf(0.1, 0.25, 0.35, 0.5, 0.75)) pctButtons[f] = chip(pctBar) {
            fraction = f
            refreshChips()
        }.apply { text = "${(f * 100).toInt()}%" }

        view.onTick = ::updateHud
        view.onTileTap = ::onTap
        over.setOnClickListener {
            view.game = Game()
            over.visibility = View.GONE
            say(getString(R.string.hint))
        }
        refreshChips()
        updateHud()
        say(getString(R.string.hint))
    }

    override fun onResume() {
        super.onResume()
        view.resetClock() // don't fast-forward the time spent in the background
    }

    private fun onTap(i: Int) {
        val t = armed
        val err = if (t != null) view.game.build(PLAYER, t, i).also { if (it == null) { armed = null; refreshChips() } }
        else view.game.playerAttack(i, fraction)
        err?.let(::say)
    }

    private fun updateHud() {
        val g = view.game
        val p = g.player
        val secs = g.time.toInt()
        hud.text = String.format(Locale.US, "⏱ %d:%02d   #%d · %.1f%%", secs / 60, secs % 60, g.rank(), 100.0 * p.tiles / g.landTiles)
        troops.text = "👥 ${fmt(p.troops)}  +${fmt(p.troopRate)}/s"
        gold.text = "🪙 ${fmt(p.gold)}"
        for ((t, b) in buildButtons) {
            b.text = "${t.icon} ${t.label}\n${fmt(p.cost(t))}"
            b.alpha = if (p.gold >= p.cost(t)) 1f else 0.5f
        }
        if (g.state != State.PLAYING && over.visibility != View.VISIBLE) {
            over.text = getString(if (g.state == State.WON) R.string.won else R.string.lost)
            over.visibility = View.VISIBLE
        }
    }

    private fun refreshChips() {
        for ((t, b) in buildButtons) b.setBackgroundResource(if (t == armed) R.drawable.bg_chip_on else R.drawable.bg_chip)
        for ((f, b) in pctButtons) b.setBackgroundResource(if (f == fraction) R.drawable.bg_chip_on else R.drawable.bg_chip)
    }

    private fun chip(parent: LinearLayout, onClick: () -> Unit): Button {
        val b = Button(this).apply {
            isAllCaps = false
            minWidth = 0
            minimumWidth = 0
            minHeight = 0
            minimumHeight = (40 * resources.displayMetrics.density).toInt() // keep a usable touch target
            setTextColor(0xFFFFFFFF.toInt())
            setTextSize(TypedValue.COMPLEX_UNIT_SP, 13f)
            val pad = (10 * resources.displayMetrics.density).toInt()
            setPadding(pad, pad / 2, pad, pad / 2)
            setOnClickListener { onClick() }
        }
        parent.addView(b, LinearLayout.LayoutParams(-2, -2).apply { marginStart = 6; marginEnd = 6 })
        return b
    }

    private fun say(s: String) {
        msg.text = s
        msg.animate().cancel()
        msg.alpha = 1f
        msg.animate().alpha(0f).setStartDelay(1800).setDuration(400).start()
    }
}
