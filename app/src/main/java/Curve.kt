package fr.phoneauto.brightness

import kotlin.math.*

val levels = listOf(0,10,100,1000,10000)
val profiles = linkedMapOf(
    "Automatique intelligent" to listOf(2,9,28,62,100),
    "Économie d’énergie" to listOf(1,6,18,40,78),
    "Confort visuel" to listOf(4,12,25,48,85),
    "Nuit" to listOf(1,3,7,15,28),
    "Extérieur" to listOf(8,24,52,85,100),
    "Personnalisé" to listOf(2,9,28,62,100)
)
fun target(lux: Float, points: List<Int>, low: Int, high: Int): Int {
    val i = levels.indexOfFirst { it >= lux }.let { if (it < 0) 4 else max(1,it) }
    val start = ln(1f + levels[i-1])
    val t = ((ln(1f+lux)-start)/(ln(1f+levels[i])-start)).coerceIn(0f,1f)
    val pct = points[i-1] + t*(points[i]-points[i-1])
    return (pct.coerceIn(low.toFloat(),high.toFloat())*2.55f).roundToInt()
}
fun learn(old: Int, delta: Int) = (old + (delta*0.25).roundToInt()).coerceIn(-20,20)

class Filter {
    var value = Float.NaN
    private var noise = 0f
    fun accept(raw: Float, sensitivity: Int): Boolean {
        if (!raw.isFinite() || raw < 0) return false
        if (value.isFinite()) {
            val relative = abs(raw-value)/(value+4)
            if (relative < .10f) noise = .9f*noise + .1f*relative
            if (relative < max(noise*1.5f,.14f-.0012f*sensitivity)) return false
        }
        value = raw
        return true
    }
}
