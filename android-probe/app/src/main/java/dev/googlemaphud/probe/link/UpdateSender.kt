package dev.googlemaphud.probe.link

import dev.googlemaphud.probe.RunState
import dev.googlemaphud.probe.log.JsonlLog
import org.json.JSONObject
import java.util.concurrent.Executors
import java.util.concurrent.ScheduledExecutorService
import java.util.concurrent.TimeUnit

/**
 * Sends timestamped `update` messages at 1 or 2 Hz (contracts/link-protocol.md → update).
 * `seq` starts at 1 and increases by 1; nothing is replayed after a reconnect (FR-006).
 */
class UpdateSender(private val runId: String, private val rateHz: Int, private val transport: String) {
    private var executor: ScheduledExecutorService? = null
    private var seq = 0L

    // Includes null so the HUD's "unavailable" rendering is exercised (constitution §3.4).
    private val testSpeeds = arrayOf<Double?>(0.0, 12.5, 37.5, 52.0, null, 88.0, 104.5, 61.0)

    fun start() {
        val periodMs = 1000L / rateHz
        executor = Executors.newSingleThreadScheduledExecutor().also {
            it.scheduleAtFixedRate({ sendOne() }, 0, periodMs, TimeUnit.MILLISECONDS)
        }
    }

    fun stop() {
        executor?.shutdownNow()
        executor = null
    }

    private fun sendOne() {
        seq += 1
        val speed = testSpeeds[(seq % testSpeeds.size).toInt()]
        val sentMonoMs = RunState.monoMs()
        val update = JSONObject().apply {
            put("t", "update")
            put("run", runId)
            put("seq", seq)
            put("rateHz", rateHz)
            put("sentMonoMs", sentMonoMs)
            put("speedKmh", speed ?: JSONObject.NULL)
            put("label", "TEST")
        }
        JsonlLog.write("sent", JSONObject().apply {
            put("seq", seq)
            put("sentMonoMs", sentMonoMs)
            put("transport", transport)
            put("rateHz", rateHz)
        })
        LinkHub.publish(update)
    }
}
