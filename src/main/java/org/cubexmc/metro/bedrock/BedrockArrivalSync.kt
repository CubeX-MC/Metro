package org.cubexmc.metro.bedrock

import java.util.UUID
import java.util.concurrent.ConcurrentHashMap
import org.bukkit.entity.Minecart
import org.bukkit.entity.Player
import org.bukkit.util.Vector
import org.cubexmc.metro.Metro
import org.cubexmc.scheduler.CubexTask

/**
 * Periodically pushes a zero-velocity update to a stopped minecart so that Bedrock
 * clients (via Geyser) stop predicting forward motion while the train waits at a
 * station.
 *
 * Bedrock minecarts have no `maxSpeed` concept, so Geyser cannot translate
 * `setMaxSpeed(0)`. The Bedrock client keeps simulating the last received
 * velocity forward, which desynchronizes the mounted player and can drop them into
 * the void. Bukkit's `setVelocity` sets the entity's `hasImpulse` flag, which
 * forces the entity tracker to broadcast a velocity packet; repeating that each
 * tick suppresses the client-side extrapolation.
 */
class BedrockArrivalSync {
    private val activeTasks = ConcurrentHashMap<UUID, CubexTask>()

    fun start(plugin: Metro?, passenger: Player?, minecart: Minecart?) {
        if (plugin == null || passenger == null || minecart == null) {
            return
        }
        stop(minecart)

        val cartId = minecart.uniqueId
        val zero = Vector(0, 0, 0)
        val handleHolder = arrayOfNulls<CubexTask>(1)
        val tick = Runnable {
            val current = handleHolder[0]
            if (minecart.isDead || !minecart.isValid) {
                cancelByHandle(cartId, current)
                return@Runnable
            }
            if (passenger.vehicle != minecart) {
                cancelByHandle(cartId, current)
                return@Runnable
            }
            val velocity = minecart.velocity
            if (velocity.lengthSquared() > DEPARTURE_VELOCITY_EPSILON_SQ) {
                cancelByHandle(cartId, current)
                return@Runnable
            }
            minecart.velocity = zero
        }
        val scheduled = plugin.taskScheduler.runAtEntityTimer(minecart, tick, PERIOD_TICKS, PERIOD_TICKS)
        handleHolder[0] = scheduled
        activeTasks[cartId] = scheduled
    }

    fun stop(minecart: Minecart?) {
        if (minecart == null) {
            return
        }
        val handle = activeTasks.remove(minecart.uniqueId)
        handle?.cancel()
    }

    private fun cancelByHandle(cartId: UUID, handle: CubexTask?) {
        if (handle == null) {
            return
        }
        activeTasks.remove(cartId, handle)
        handle.cancel()
    }

    companion object {
        private const val PERIOD_TICKS = 2L
        private const val DEPARTURE_VELOCITY_EPSILON_SQ = 1.0E-6
    }
}
