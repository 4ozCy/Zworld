package com.zworld.conquest

import java.util.Locale
import kotlin.math.abs
import kotlin.math.max
import kotlin.math.min
import kotlin.math.pow
import kotlin.random.Random

const val WATER = -1
const val NEUTRAL = 0
const val PLAYER = 1

enum class BuildType(val label: String, val icon: String, val baseCost: Double) {
    CITY("City", "🏙", 2000.0),       // +10K max troops, so faster growth
    FACTORY("Factory", "🏭", 1500.0), // +60 gold/s
    POST("Post", "🏰", 800.0),        // doubles the cost of taking land within 6 tiles
}

class Building(val type: BuildType, val x: Int, val y: Int)

class Attack(val from: Int, val to: Int, var troops: Double)

class Nation(val id: Int, val name: String, val color: Int, val isPlayer: Boolean) {
    var tiles = 0
    var troops = 1500.0
    var gold = 0.0
    var cx = 0f // label position: territory centroid, in tiles
    var cy = 0f
    val count = IntArray(BuildType.entries.size)
    var nextMove = 0.0
    val alive get() = tiles > 0
    val maxTroops get() = 2000.0 + tiles * 50.0 + count[BuildType.CITY.ordinal] * 10000.0
    val troopRate get() = if (!alive) 0.0 else (20.0 + tiles * 0.8) * max(0.0, 1 - troops / maxTroops)
    val goldRate get() = if (!alive) 0.0 else 5.0 + tiles * 0.3 + count[BuildType.FACTORY.ordinal] * 60.0
    fun cost(t: BuildType) = t.baseCost * (1 shl min(count[t.ordinal], 20)) // each extra one doubles
}

enum class State { PLAYING, WON, LOST }

private val NAMES = listOf(
    "Spain", "Türkiye", "Iran", "Sudan", "Peru", "Colombia", "Nepal", "Ghana",
    "Poland", "Yemen", "India", "Quebec", "Cameroon", "Uzbekistan", "Germany",
)
private val COLORS = intArrayOf(
    0xFF4FC3F7.toInt(), 0xFFE57373.toInt(), 0xFFFFD54F.toInt(), 0xFF81C784.toInt(),
    0xFFBA68C8.toInt(), 0xFFFF8A65.toInt(), 0xFF4DB6AC.toInt(), 0xFFF06292.toInt(),
    0xFF9575CD.toInt(), 0xFFAED581.toInt(), 0xFF7986CB.toInt(), 0xFFFFB74D.toInt(),
    0xFFA1887F.toInt(), 0xFF90A4AE.toInt(), 0xFFDCE775.toInt(), 0xFF64B5F6.toInt(),
)

/** Tile-grid territory game. Tiles hold an owner: WATER, NEUTRAL or a nation id (1 = player). */
class Game(val w: Int = 240, val h: Int = 120, seed: Long = Random.nextLong(), botCount: Int = 11) {
    val owner = IntArray(w * h)
    val nations = ArrayList<Nation>() // nations[id - 1]
    val buildings = ArrayList<Building>()
    val attacks = ArrayList<Attack>()
    var time = 0.0
    var version = 0 // bumps on every map change so the view knows to repaint
    var landTiles = 0
    var state = State.PLAYING
    private val rnd = Random(seed)
    private val cand = IntArray(w * h)
    private var border = BooleanArray(0)

    val player get() = nations[0]
    fun nation(id: Int) = nations[id - 1]
    fun name(id: Int) = if (id == NEUTRAL) "wilderness" else nation(id).name
    fun rank() = nations.count { it.tiles > player.tiles } + 1
    fun borders(a: Int, b: Int) = border[a * (nations.size + 1) + b]

    init {
        generateMap()
        landTiles = owner.count { it != WATER }
        val spawns = ArrayList<Int>()
        nations.add(Nation(PLAYER, "You", COLORS[0], true))
        NAMES.shuffled(rnd).take(min(botCount, NAMES.size)).forEachIndexed { k, n ->
            nations.add(Nation(k + 2, n, COLORS[(k + 1) % COLORS.size], false))
        }
        for (n in nations) spawn(n, spawns)
        recount()
    }

    fun step(dt: Double) {
        if (state != State.PLAYING) return
        time += dt
        for (n in nations) if (n.alive) {
            n.troops += n.troopRate * dt
            n.gold += n.goldRate * dt
        }
        for (n in nations) if (!n.isPlayer && n.alive) think(n, dt)
        val it = attacks.iterator()
        while (it.hasNext()) if (!advance(it.next())) it.remove()
        recount()
        state = when {
            !player.alive -> State.LOST
            player.tiles >= landTiles * 0.8 -> State.WON
            else -> State.PLAYING
        }
    }

    fun sendAttack(from: Int, to: Int, troops: Double) {
        val n = nation(from)
        val t = min(troops, n.troops)
        if (t < 1) return
        n.troops -= t
        val a = attacks.firstOrNull { it.from == from && it.to == to }
        if (a != null) a.troops += t else attacks.add(Attack(from, to, t))
    }

    /** Returns a message for the player, or null when the attack went out. */
    fun playerAttack(i: Int, fraction: Double): String? {
        val o = owner[i]
        return when {
            o == WATER -> "That's ocean" // shortcut: no boats, land borders only
            o == PLAYER -> null
            !borders(PLAYER, o) -> "No border with ${name(o)}"
            player.troops < 1 -> "No troops"
            else -> { sendAttack(PLAYER, o, player.troops * fraction); null }
        }
    }

    /** Returns an error message, or null when built. */
    fun build(id: Int, type: BuildType, i: Int): String? {
        val n = nation(id)
        val x = i % w
        val y = i / w
        return when {
            owner[i] != id -> "Build on your own land"
            n.gold < n.cost(type) -> "Need ${fmt(n.cost(type))} gold"
            buildings.any { abs(it.x - x) <= 2 && abs(it.y - y) <= 2 } -> "Too close to another building"
            else -> {
                n.gold -= n.cost(type)
                buildings.add(Building(type, x, y))
                n.count[type.ordinal]++
                version++
                null
            }
        }
    }

    fun tileCost(to: Int, i: Int): Double {
        if (to == NEUTRAL) return 10.0
        val d = nation(to)
        val x = i % w
        val y = i / w
        val guarded = buildings.any {
            it.type == BuildType.POST && owner[it.y * w + it.x] == to && abs(it.x - x) <= 6 && abs(it.y - y) <= 6
        }
        return (10.0 + 1.5 * d.troops / max(1, d.tiles)) * (if (guarded) 2.0 else 1.0)
    }

    /** Pushes one attack front forward. False when it's over. */
    private fun advance(a: Attack): Boolean {
        val att = nation(a.from)
        if (!att.alive) return false
        var k = 0
        for (i in owner.indices) if (owner[i] == a.to && touches(i, a.from)) cand[k++] = i
        if (k == 0) { att.troops += a.troops; return false } // nothing left to take: troops come home
        repeat(min(k, 2 + k / 4)) {
            val j = rnd.nextInt(k)
            val i = cand[j]
            cand[j] = cand[--k]
            val c = tileCost(a.to, i)
            if (a.troops < c) return false // out of steam, the rest die at the front
            a.troops -= c
            capture(i, a.from)
        }
        return true
    }

    private fun capture(i: Int, by: Int) {
        val old = owner[i]
        if (old > 0) {
            val d = nation(old)
            d.troops -= d.troops / max(1, d.tiles) // the tile's garrison is lost
            d.tiles--
        }
        owner[i] = by
        nation(by).tiles++
        version++
    }

    private fun touches(i: Int, id: Int): Boolean {
        val x = i % w
        return (x > 0 && owner[i - 1] == id) || (x < w - 1 && owner[i + 1] == id) ||
            (i >= w && owner[i - w] == id) || (i + w < owner.size && owner[i + w] == id)
    }

    private fun think(n: Nation, dt: Double) {
        n.nextMove -= dt
        if (n.nextMove > 0) return
        n.nextMove = 1.5 + rnd.nextDouble() * 2.5
        val type = BuildType.entries.random(rnd)
        if (n.gold > n.cost(type) * 1.2) {
            for (tries in 0 until 30) {
                val i = rnd.nextInt(owner.size)
                if (owner[i] == n.id && build(n.id, type, i) == null) break
            }
        }
        if (n.troops < n.maxTroops * 0.35) return
        val targets = (0..nations.size).filter { it != n.id && borders(n.id, it) && (it == NEUTRAL || nation(it).alive) }
        if (targets.isEmpty()) return
        val target = if (NEUTRAL in targets && rnd.nextDouble() < 0.85) NEUTRAL
        else targets.filter { it != NEUTRAL }.minByOrNull { nation(it).troops } ?: NEUTRAL
        sendAttack(n.id, target, n.troops * (0.3 + rnd.nextDouble() * 0.3))
    }

    /** Tile counts, label centroids, building counts and who borders whom. */
    private fun recount() {
        val n = nations.size + 1
        if (border.size != n * n) border = BooleanArray(n * n) else border.fill(false)
        val sx = LongArray(n)
        val sy = LongArray(n)
        val cnt = IntArray(n)
        for (y in 0 until h) for (x in 0 until w) {
            val i = y * w + x
            val o = owner[i]
            if (o < 0) continue
            cnt[o]++; sx[o] += x.toLong(); sy[o] += y.toLong()
            if (x + 1 < w) mark(o, owner[i + 1], n)
            if (y + 1 < h) mark(o, owner[i + w], n)
        }
        for (nat in nations) {
            nat.tiles = cnt[nat.id]
            if (nat.tiles > 0) {
                nat.cx = sx[nat.id].toFloat() / nat.tiles + 0.5f
                nat.cy = sy[nat.id].toFloat() / nat.tiles + 0.5f
            }
            nat.count.fill(0)
        }
        for (b in buildings) {
            val o = owner[b.y * w + b.x]
            if (o > 0) nation(o).count[b.type.ordinal]++ // captured buildings change hands
        }
    }

    private fun mark(a: Int, b: Int, n: Int) {
        if (b < 0 || a == b) return
        border[a * n + b] = true
        border[b * n + a] = true
    }

    private fun spawn(n: Nation, spawns: MutableList<Int>) {
        var best = -1
        var bestD = -1
        repeat(400) {
            val i = rnd.nextInt(owner.size)
            if (owner[i] != NEUTRAL) return@repeat
            val d = spawns.minOfOrNull { s -> dist2(i, s) } ?: Int.MAX_VALUE
            if (d > bestD) { bestD = d; best = i }
        }
        if (best < 0) return
        spawns.add(best)
        val bx = best % w
        val by = best / w
        for (dy in -3..3) for (dx in -3..3) {
            val x = bx + dx
            val y = by + dy
            if (dx * dx + dy * dy <= 9 && x in 0 until w && y in 0 until h && owner[y * w + x] == NEUTRAL) {
                owner[y * w + x] = n.id
            }
        }
    }

    private fun dist2(a: Int, b: Int): Int {
        val dx = a % w - b % w
        val dy = a / w - b / w
        return dx * dx + dy * dy
    }

    /** Value noise continents, then only the biggest landmass is kept so everyone can reach everyone. */
    private fun generateMap() {
        val v = FloatArray(w * h)
        var amp = 1f
        var cell = 32
        repeat(4) {
            val gw = w / cell + 2
            val g = FloatArray(gw * (h / cell + 2)) { rnd.nextFloat() }
            for (y in 0 until h) for (x in 0 until w) {
                val fx = x.toFloat() / cell
                val fy = y.toFloat() / cell
                val ix = fx.toInt()
                val iy = fy.toInt()
                val tx = smooth(fx - ix)
                val ty = smooth(fy - iy)
                val top = lerp(g[iy * gw + ix], g[iy * gw + ix + 1], tx)
                val bot = lerp(g[(iy + 1) * gw + ix], g[(iy + 1) * gw + ix + 1], tx)
                v[y * w + x] += amp * lerp(top, bot, ty)
            }
            amp *= 0.5f
            cell /= 2
        }
        for (y in 0 until h) for (x in 0 until w) {
            val e = max(abs(2f * x / w - 1), abs(2f * y / h - 1))
            v[y * w + x] -= 1.2f * e.pow(4) // ocean around the edges
        }
        val cut = v.sortedArray()[(v.size * 0.55).toInt()]
        for (i in v.indices) owner[i] = if (v[i] > cut) NEUTRAL else WATER
        keepLargestLandmass()
    }

    private fun keepLargestLandmass() {
        val comp = IntArray(w * h) { -1 }
        val queue = IntArray(w * h)
        var bestComp = -1
        var bestSize = 0
        var c = 0
        for (start in owner.indices) {
            if (owner[start] == WATER || comp[start] >= 0) continue
            var head = 0
            var tail = 0
            queue[tail++] = start
            comp[start] = c
            while (head < tail) {
                val i = queue[head++]
                val x = i % w
                for (j in intArrayOf(if (x > 0) i - 1 else -1, if (x < w - 1) i + 1 else -1, i - w, i + w)) {
                    if (j in owner.indices && owner[j] != WATER && comp[j] < 0) { comp[j] = c; queue[tail++] = j }
                }
            }
            if (tail > bestSize) { bestSize = tail; bestComp = c }
            c++
        }
        for (i in owner.indices) if (comp[i] != bestComp) owner[i] = WATER
    }
}

private fun smooth(t: Float) = t * t * (3 - 2 * t)
private fun lerp(a: Float, b: Float, t: Float) = a + (b - a) * t

/** 3 significant digits, like 55.4K / 124K / 1.50M. */
fun fmt(v: Double): String {
    val (d, s) = when {
        v >= 1e6 -> v / 1e6 to "M"
        v >= 1e3 -> v / 1e3 to "K"
        else -> return max(0.0, v).toInt().toString()
    }
    val pattern = if (d >= 100) "%.0f" else if (d >= 10) "%.1f" else "%.2f"
    return pattern.format(Locale.US, d) + s
}
