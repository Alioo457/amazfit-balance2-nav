package id.amazfit.navcompanion

/** Keep a short-lived event across multiple Zepp polls, including a step change. */
internal class WatchAlerts {
    private var session = 0L
    private var route = 0
    private var lastTurn = -1
    private var detours = 0
    private var offRoute = false
    private var backSince = 0L
    private var arrived = false
    private var event = ""
    private var expires = 0L

    @Synchronized fun start() {
        session = maxOf(session + 1, System.currentTimeMillis())
        route = 0
        lastTurn = -1
        offRoute = false
        backSince = 0L
        arrived = false
        detours = 0
        event = ""
    }

    @Synchronized fun reroute() {
        route++
        lastTurn = -1
    }

    @Synchronized fun current(now: Long) = if (now < expires) event else ""

    @Synchronized fun observe(now: Long, index: Int, maneuver: String, distance: Double,
                              limit: Int, deviation: Double, gpx: Boolean, located: Boolean) {
        if (!located || arrived) return
        val threshold = if (gpx) 55.0 else 65.0
        if (deviation > threshold) {
            backSince = 0L
            if (!offRoute) {
                offRoute = true
                emit(now, "off", ++detours)
            }
            return
        }
        if (offRoute) {
            if (deviation > threshold - 10) backSince = 0L
            else if (backSince == 0L) backSince = now
            else if (now - backSince >= 3000L) offRoute = false
        }
        if (maneuver == "arrive" && distance <= 35.0) {
            arrived = true
            emit(now, "arrive", index)
        } else if (!offRoute && index > lastTurn && distance <= limit &&
            maneuver in turns) {
            lastTurn = index
            emit(now, "turn", index)
        }
    }

    private fun emit(now: Long, kind: String, index: Int) {
        event = "$kind:$session:$route:$index"
        expires = now + 4000L
    }

    private companion object {
        val turns = setOf("turn-left", "turn-right", "slight-left", "slight-right",
            "sharp-left", "sharp-right", "uturn", "roundabout")
    }
}
