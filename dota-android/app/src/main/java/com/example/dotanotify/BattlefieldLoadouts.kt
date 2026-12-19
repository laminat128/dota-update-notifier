package com.example.dotanotify

/** Compact values used for hero cards and simulated gear. */
internal object BattlefieldLoadouts {
    data class Stats(val strGain: Float, val agiGain: Float, val mainGain: Float, val damage: Float,
        val attackTime: Float, val range: Float, val armor: Float, val speed: Float, val health: Float)
    data class Item(val at: Int, val name: String, val hp: Float, val damage: Float, val armor: Float,
        val haste: Float, val speed: Float, val range: Float, val evasion: Float, val exact: Boolean = false)
}
