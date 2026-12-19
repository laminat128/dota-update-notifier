package com.example.dotanotify

import org.json.JSONArray
import org.json.JSONObject
import kotlin.math.ln
import kotlin.random.Random

/** Samples fitted distributions, not matches. This data contains no match IDs or rosters. */
internal class IndependentBattlefield(json: String) {
    private data class Hero(val id: Int, val name: String, val roles: IntArray, val picks: Int)
    private data class Gear(val name: String, val weight: Int, val phase: Float, val stats: FloatArray)
    private fun <T> JSONArray.list(f: (JSONArray) -> T): List<T> = List(length()) { f(getJSONArray(it)) }
    private fun JSONArray.f(i: Int) = getDouble(i).toFloat()
    private fun JSONArray.ints(): IntArray = IntArray(length()) { getInt(it) }
    private fun JSONArray.priors(): List<Gear> = list { x ->
        Gear(x.getString(0), x.getInt(1), x.f(2), FloatArray(7) { x.f(it + 3) })
    }

    private val source = JSONObject(json)
    private val rows = source.getJSONArray("heroes").list { it }
    private val heroes = rows.map { Hero(it.getInt(0), it.getString(1), it.getJSONArray(2).ints(), it.getInt(12)) }
    private val durations = source.getJSONArray("timing").getJSONArray(0).ints()
    private val firstBloods = source.getJSONArray("timing").getJSONArray(1).ints()
    private val firstTowers = source.getJSONArray("timing").getJSONArray(2).ints()
    private val lateTowers = source.getJSONArray("timing").getJSONArray(3).ints()
    private val gearByHero = source.getJSONArray("gear").list { it.getInt(0) to it.getJSONArray(1).priors() }.toMap()
    private val roles = source.getJSONArray("roles").list { it.priors() }

    val names: Map<Int, String> = heroes.associate { it.id to it.name }
    val atlasIndex: Map<Int, Int> = heroes.mapIndexed { i, h -> h.id to i }.toMap()
    val stats: Map<Int, BattlefieldLoadouts.Stats> = rows.associate {
        it.getInt(0) to BattlefieldLoadouts.Stats(it.f(3), it.f(4), it.f(5), it.f(6), it.f(7),
            it.f(8), it.f(9), it.f(10), it.f(11))
    }

    private fun varied(knots: IntArray, random: Random): Int {
        val x = random.nextFloat() * (knots.size - 1)
        val lo = x.toInt()
        val hi = (lo + 1).coerceAtMost(knots.lastIndex)
        return (knots[lo] + (knots[hi] - knots[lo]) * (x - lo)).toInt()
    }

    fun next(random: Random): BattlefieldMatch.Draft {
        val duration = (varied(durations, random) * (.93f + random.nextFloat() * .14f)).toInt()
        val firstBlood = varied(firstBloods, random).coerceIn(12, 340)
        val firstTower = varied(firstTowers, random).coerceIn(430, duration * 2 / 3)
        val siege = varied(lateTowers, random).coerceIn(firstTower + 120, duration * 9 / 10)
        val available = heroes.toMutableList()
        val picks = pickSide(0, available, random) + pickSide(1, available, random)
        val plans = picks.associate { p ->
            val support = p.offset > 0f
            val personal = gearByHero[p.id].orEmpty()
            val cohort = roles[if (support) 1 else 0]
            val pool = (personal + cohort).distinctBy { it.name }.toMutableList()
            val buy = ArrayList<BattlefieldLoadouts.Item>()
            val count = if (support) random.nextInt(3, 5) else random.nextInt(4, 7)
            val chosen = ArrayList<Gear>()
            for (i in 0 until count.coerceAtMost(pool.size)) {
                val total = pool.sumOf { entry ->
                    if (entry in personal) 8 + 3 * entry.weight else 1 + entry.weight.coerceAtMost(5)
                }
                var draw = random.nextInt(total)
                val at = pool.indexOfFirst { entry ->
                    draw -= if (entry in personal) 8 + 3 * entry.weight else 1 + entry.weight.coerceAtMost(5)
                    draw < 0
                }
                chosen += pool.removeAt(at)
            }
            var prev = 100
            for (entry in chosen.sortedBy { it.phase }) {
                val target = (duration * entry.phase * (.84f + random.nextFloat() * .35f)).toInt()
                val at = maxOf(prev + 65, target).coerceAtMost(duration)
                prev = at
                if (at >= duration) continue
                val x = entry.stats
                buy += BattlefieldLoadouts.Item(at, entry.name, x[0],x[1],x[2],x[3],x[4],x[5],x[6], false)
            }
            p.id to buy
        }
        // An independent draw governs play; no target score or preselected winner is part of the model.
        return BattlefieldMatch.Draft(duration, firstBlood, firstTower, siege, picks, plans)
    }

    private fun pickSide(side: Int, available: MutableList<Hero>, random: Random): List<BattlefieldMatch.Pick> {
        val safe = if (side == 0) 2 else 0
        val lanes = intArrayOf(safe, safe, 1, 2-safe, 2-safe)
        val roles = intArrayOf(0, 2, 7, 1, 2)
        val offsets = floatArrayOf(-6.5f, 6.5f, 0f, -6.5f, 6.5f)
        fun weight(i: Int, h: Hero) = 4 + 3 * h.roles.getOrElse(roles[i]) { 0 } + ln(h.picks + 1.0).toInt()
        return lanes.mapIndexed { i, lane ->
            var draw = random.nextInt(available.sumOf { weight(i,it) })
            val selected = available.indexOfFirst { draw -= weight(i,it); draw < 0 }
            BattlefieldMatch.Pick(available.removeAt(selected).id, side, lane, offsets[i])
        }
    }
}
