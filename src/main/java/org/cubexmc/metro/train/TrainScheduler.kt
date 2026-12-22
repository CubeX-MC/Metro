package org.cubexmc.metro.train

import java.util.concurrent.ConcurrentHashMap
import org.bukkit.entity.Entity
import org.cubexmc.metro.Metro
import org.cubexmc.scheduler.CubexTask

/**
 * Tracks scheduled work owned by one train session so cancellation is centralized.
 */
open class TrainScheduler(private val plugin: Metro) {
    private val tasks: MutableSet<Any> = ConcurrentHashMap.newKeySet()

    open fun entityRun(entity: Entity, task: Runnable, delay: Long, period: Long): Any? {
        // Bukkit's `runTaskTimer(delay = 0, ...)` fires on the next tick, which is what the
        // native timer's `max(1, delay)` clamp also guarantees; the adapter's legacy
        // `period <= 0` one-shot path is preserved by the explicit branch below.
        val taskId = if (period <= 0L) {
            plugin.taskScheduler.runAtEntityLater(entity, task, delay)
        } else {
            plugin.taskScheduler.runAtEntityTimer(entity, task, delay, period)
        }
        if (taskId != null) {
            tasks.add(taskId)
        }
        return taskId
    }

    open fun cancel(taskId: Any?) {
        if (taskId == null) {
            return
        }
        tasks.remove(taskId)
        (taskId as? CubexTask)?.cancel()
    }

    fun cancelAll() {
        for (taskId in tasks) {
            (taskId as? CubexTask)?.cancel()
        }
        tasks.clear()
    }
}
