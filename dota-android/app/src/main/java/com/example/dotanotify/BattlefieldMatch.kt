package com.example.dotanotify

import kotlin.math.abs
import kotlin.random.Random

/** Small autonomous, offline match: movement, targeting and damage are simulated, not scripted. */
internal class BattlefieldMatch(seed: Long = Random.nextLong(),
    private val nextDraft: (Random) -> Draft,
    private val heroStats: Map<Int, BattlefieldLoadouts.Stats>,
) {
    enum class Kind { CREEP, HERO, TOWER, CORE }
    data class Pick(val id: Int, val side: Int, val lane: Int, val offset: Float)
    class Draft(val duration: Int, val firstBlood: Int, val firstTower: Int, val siege: Int,
                val picks: List<Pick>, val plans: Map<Int,List<BattlefieldLoadouts.Item>>) {
        val scale = duration / 52f
    }
    lateinit var draft: Draft
        private set
    private fun equipment(hero: Int) = draft.plans[hero].orEmpty()
    val gameSeconds: Int get() = (elapsed * draft.scale).toInt()
    class Piece(val side: Int, var lane: Int, var p: Float, val kind: Kind, var maxHp: Float,
                var power: Float, var speed: Float, val variation: Float, val pick: Pick? = null) {
        var hp = maxHp
        var armor = 0f
        var evasion = 0f
        var range = .082f
        var recovery = .65f
        var cooldown = 0f
        var age = 0f
        var incoming = 0f
    }
    class Hit(val lane: Int, val from: Float, val to: Float, val side: Int, val emphatic: Boolean) {
        var age = 0f
    }
    private class Respawn(val pick: Pick, val lane: Int, val at: Float)
    private val random = Random(seed)
    private val entities = ArrayList<Piece>(48)
    private val deferred = ArrayList<Respawn>(6)
    private val strikes = ArrayList<Hit>(28)
    private val laneGuard = Array(2) { BooleanArray(3) }
    val pieces: List<Piece> get() = entities
    val hits: List<Hit> get() = strikes
    val kills = IntArray(2)
    val towersLost = IntArray(2)
    var elapsed = 0f
        private set
    var winner: Int? = null
        private set
    var destroyedAncient: Int? = null
        private set
    fun ancientHealth(side: Int): Float = (cores[side].hp / cores[side].maxHp).coerceIn(0f, 1f)

    // Victory is a structural state, not the kill counter. Resolve lethal hits by their
    // crossing fraction within the simulation tick, so only the first Ancient falls.
    private fun resolveAncients() {
        val radiantHit = cores[0].hp <= cores[0].incoming
        val direHit = cores[1].hp <= cores[1].incoming
        val lost = when {
            radiantHit && direHit -> {
                val a = cores[0].hp / cores[0].incoming.coerceAtLeast(.001f)
                val b = cores[1].hp / cores[1].incoming.coerceAtLeast(.001f)
                if (a == b) random.nextInt(2) else if (a < b) 0 else 1
            }
            radiantHit -> 0
            direHit -> 1
            else -> null
        }
        if (lost != null) {
            cores[lost].hp = 0f
            val surviving = 1 - lost
            cores[surviving].incoming = minOf(cores[surviving].incoming,
                (cores[surviving].hp - .001f).coerceAtLeast(0f))
            cores[lost].incoming = 0f
            destroyedAncient = lost
            winner = surviving
        }
    }
    data class PurchaseNotice(val hero: Int, val side: Int, val item: String, val displayedAt: Float, val exact: Boolean)
    var purchase: PurchaseNotice? = null
        private set
    private var appliedSecond = -1

    private fun applyProfile(piece: Piece, second: Int) {
        val pick = piece.pick ?: return
        val stats = heroStats[pick.id] ?: return
        val level = (second / 62).coerceIn(0, 24)
        var hp = 0f; var damage = 0f; var armor = 0f; var haste = 0f
        var move = 0f; var range = 0f; var evasion = 0f
        for (i in equipment(pick.id)) {
            if (i.at > second) break
            hp += i.hp; damage += i.damage; armor += i.armor; haste += i.haste
            move += i.speed; range += i.range; evasion += i.evasion
        }
        val support = pick.offset > 0f
        val oldMax = piece.maxHp
        piece.maxHp = (38f + (stats.health + stats.strGain * level * 22f + hp) * .056f) *
            (if (support) .91f else 1f)
        piece.hp = (piece.hp + (piece.maxHp - oldMax)).coerceAtMost(piece.maxHp)
        piece.power = ((stats.damage + stats.mainGain * level + damage) * .137f + 4f) *
            (if (support) .79f else 1f) * (.93f + piece.variation * .14f)
        piece.speed = ((stats.speed + move).coerceIn(230f, 530f) / 4000f) *
            (.95f + piece.variation * .10f)
        piece.armor = (stats.armor + (stats.agiGain * level) / 6f + armor).coerceIn(-4f, 42f)
        piece.evasion = (evasion / 180f).coerceIn(0f, .34f)
        piece.range = (.049f + (stats.range + range).coerceAtMost(780f) / 13_500f).coerceIn(.054f, .108f)
        piece.recovery = (.50f * stats.attackTime / (1f + (haste + stats.agiGain * level) / 220f))
            .coerceIn(.31f, .92f)
    }

    private fun updateProfiles(second: Int) {
        if (second == appliedSecond) return
        val previous = appliedSecond
        appliedSecond = second
        for (p in entities) if (p.kind == Kind.HERO) applyProfile(p, second)
        if (previous < 0) return
        var newest = -1
        for (pick in draft.picks) for (item in equipment(pick.id)) {
            if (item.at > previous && item.at <= second && item.at > newest) {
                newest = item.at
                purchase = PurchaseNotice(pick.id, pick.side, item.name, elapsed, item.exact)
            }
        }
    }
    private var nextWave = 0f
    private var wave = 0
    private var epilogue = 0f
    private val cores = arrayOf(core(0), core(1))

    init { reset() }

    private fun core(side: Int) = Piece(side, -1, edge(side), Kind.CORE, 125f, 0f, 0f, 0f)
    private fun edge(side: Int) = if (side == 0) .015f else .985f
    private fun dir(side: Int) = if (side == 0) 1f else -1f
    private fun addHero(pick: Pick, lane: Int = pick.lane, forward: Float = 0f) {
        val strength = .82f + random.nextFloat() * .39f
        val side = pick.side
        val support = pick.offset > 0f
        val p = Piece(side, lane, edge(side) + dir(side) * (forward + if (support) -.015f else .015f), Kind.HERO,
            69f + random.nextFloat() * 18f, (if (support) 9.5f else 13f) * strength,
            .062f + random.nextFloat() * .018f, random.nextFloat(), pick)
        applyProfile(p, gameSeconds)
        entities += p
    }
    private fun creeps(initial: Boolean) {
        val surge = random.nextInt(3)
        val powerUp = (elapsed / 45f).coerceAtMost(5f)
        for (side in 0..1) for (lane in 0..2) {
            val count = if (lane == surge && ((side + wave) % 2 == 0)) 4 else 3
            repeat(count) { i ->
                if (entities.count { it.kind == Kind.CREEP && it.side == side && it.lane == lane } < 13) {
                    val advance = if (initial) .16f - i * .035f else -i * .027f
                    val p = edge(side) + dir(side) * advance
                    entities += Piece(side, lane, p, Kind.CREEP, 15f + random.nextFloat() * 7f,
                        (3.3f + random.nextFloat() * 1.8f) * (1f + powerUp * .13f),
                        .072f + random.nextFloat() * .014f, random.nextFloat())
                }
            }
        }
        nextWave = elapsed + 4.1f + random.nextFloat()
        wave++
    }
    private fun reset() {
        draft = nextDraft(random)
        entities.clear(); deferred.clear(); strikes.clear()
        kills.fill(0); towersLost.fill(0)
        elapsed = 0f; epilogue = 0f; winner = null; destroyedAncient = null; wave = 0
        appliedSecond = -1; purchase = null
        for (side in 0..1) {
            cores[side].hp = cores[side].maxHp
            entities += cores[side]
            for (lane in 0..2) {
                val p = if (side == 0) .285f else .715f
                entities += Piece(side, lane, p, Kind.TOWER, 94f, 9.5f, 0f, 0f)
                val inner = if (side == 0) .13f else .87f
                entities += Piece(side, lane, inner, Kind.TOWER, 68f, 8.5f, 0f, 0f)
            }
        }
        for (pick in draft.picks) addHero(pick, forward = .105f + random.nextFloat() * .04f)
        creeps(initial = true)
    }

    fun step(seconds: Float) {
        val dt = seconds.coerceIn(0f, .20f)
        strikes.removeAll { it.age += dt; it.age >= .36f }
        if (winner != null) {
            epilogue += dt
            if (epilogue >= 5.5f) reset()
            return
        }
        elapsed += dt
        updateProfiles(gameSeconds)
        if (elapsed >= nextWave) creeps(initial = false)
        val respawns = deferred.iterator()
        while (respawns.hasNext()) {
            val hero = respawns.next()
            if (elapsed >= hero.at) {
                addHero(hero.pick, if (random.nextFloat() < .72f) hero.lane else random.nextInt(3))
                respawns.remove()
            }
        }
        for (p in entities) {
            p.incoming = 0f
            p.age += dt
        }
        val urgency = ((gameSeconds - draft.siege * .75f) / (draft.duration * .40f)).coerceIn(0f, 4f)
        laneGuard[0].fill(false); laneGuard[1].fill(false)
        for (p in entities) if (p.kind == Kind.TOWER && p.hp > 0f) laneGuard[p.side][p.lane] = true
        for (p in entities) {
            if (p.hp <= 0f || p.kind == Kind.CORE) continue
            p.cooldown = (p.cooldown - dt).coerceAtLeast(0f)
            val range = when (p.kind) {
                Kind.CREEP -> .041f
                Kind.HERO -> p.range
                Kind.TOWER -> .114f
                else -> 0f
            }
            var target: Piece? = null
            var best = Float.POSITIVE_INFINITY
            var blocked = false
            for (q in entities) {
                if (q.hp <= 0f || p === q) continue
                val delta = q.p - p.p
                if (q.side == p.side) {
                    if (q.lane == p.lane && q.kind == Kind.CREEP && delta * dir(p.side) in 0.002f..0.017f) blocked = true
                    continue
                }
                if (q.kind != Kind.CORE && p.lane != q.lane) continue
                if (q.kind == Kind.CORE && (p.kind == Kind.TOWER || laneGuard[q.side][p.lane])) continue
                if (abs(delta) > range) continue
                val priority = abs(delta) + when (q.kind) {
                    Kind.CORE -> .32f
                    Kind.TOWER -> .15f
                    Kind.HERO -> if (p.kind == Kind.HERO) -.055f else .024f
                    Kind.CREEP -> 0f
                }
                if (priority < best) { best = priority; target = q }
            }
            if (target == null) {
                if (p.speed > 0f) p.p = (p.p + dir(p.side) * p.speed * dt *
                    (if (blocked) .32f else 1f)).coerceIn(-.10f, 1.10f)
            } else if (p.cooldown <= 0f) {
                val hit = p.power * (.79f + random.nextFloat() * .45f) * (1f + urgency * .48f)
                val focus = if (target.kind == Kind.CORE || target.kind == Kind.TOWER) 1f + urgency * 1.7f else 1f
                val mitigation = (1f / (1f + .022f * target.armor)).coerceIn(.50f, 1.10f)
                val landed = target.evasion == 0f || random.nextFloat() >= target.evasion
                if (landed) target.incoming += hit * focus * mitigation
                p.cooldown = (if (p.kind == Kind.HERO) p.recovery else .79f) + random.nextFloat() * .30f
                if (strikes.size < 34 && (p.kind != Kind.CREEP || random.nextInt(4) == 0)) {
                    strikes += Hit(p.lane, p.p, target.p, p.side, p.kind == Kind.HERO)
                }
            } else if (p.kind == Kind.HERO && p.hp < p.maxHp * .24f && random.nextFloat() < .36f) {
                p.p = (p.p - dir(p.side) * p.speed * dt * .7f).coerceIn(0f, 1f)
            }
        }
        resolveAncients()
        val stageSeconds = gameSeconds
        for (p in entities) {
            val protected = p.kind == Kind.HERO && stageSeconds < draft.firstBlood ||
                p.kind == Kind.TOWER && stageSeconds < draft.firstTower
            p.hp = if (protected) (p.hp - p.incoming).coerceAtLeast(1f) else p.hp - p.incoming
        }
        val iterator = entities.iterator()
        while (iterator.hasNext()) {
            val p = iterator.next()
            if (p.hp > 0f && !(p.kind == Kind.CREEP && p.age > 19f)) continue
            when (p.kind) {
                Kind.HERO -> {
                    kills[1-p.side]++
                    p.pick?.let { deferred += Respawn(it, p.lane, elapsed + 2.7f + random.nextFloat() * 2f) }
                }
                Kind.TOWER -> towersLost[p.side]++
                Kind.CORE, Kind.CREEP -> Unit
            }
            iterator.remove()
        }
    }
}
