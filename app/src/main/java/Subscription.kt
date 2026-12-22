package fr.phoneauto.brightness

/** Un seul abonnement actif. Un capteur sur changement gère lui-même sa cadence. */
class Subscription(private val register: (Int) -> Boolean, private val remove: () -> Unit) {
    private var period = 0
    private var fixed = false

    fun stop() {
        if (period != 0) remove()
        period = 0
        fixed = false
    }

    private fun start(us: Int): Boolean {
        if (!runCatching { register(us) }.getOrDefault(false)) return false
        period = us
        return true
    }

    fun request(us: Int, onChange: Boolean): Boolean {
        if (period == us || (period != 0 && (onChange || fixed))) return true
        val previous = period
        stop()
        if (start(us)) return true
        // Éviter de retenter continuellement une cadence refusée par le pilote.
        fixed = true
        if (previous != 0 && start(previous)) return true
        return us != 200000 && start(200000)
    }
}
