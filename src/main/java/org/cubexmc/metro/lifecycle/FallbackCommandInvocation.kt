package org.cubexmc.metro.lifecycle

import java.lang.reflect.Method
import org.bukkit.command.CommandSender
import org.bukkit.entity.Player
import org.incendo.cloud.annotations.Argument

/**
 * Pure reflection helpers for the Bukkit fallback command bridge.
 *
 * Extracted so the argument-type rules are unit-testable without a live plugin.
 * The fallback bridge is what actually serves `/m` and `/rw` on servers where
 * cloud-bukkit is incompatible with the current Minecraft internals, so a console
 * regression there is user-visible.
 */
internal object FallbackCommandInvocation {

    /** True when the handler needs a player context (console cannot execute it). */
    fun requiresPlayer(method: Method): Boolean =
        method.parameterTypes.any { Player::class.java.isAssignableFrom(it) }

    /**
     * Builds the reflective invocation arguments for [method].
     *
     * `Player` extends `CommandSender`, so the narrower type must be handled first:
     * otherwise a console sender is passed into a `Player` parameter and reflection
     * fails with `IllegalArgumentException: argument type mismatch` (2026-10-18 smoke
     * found this via `/m gui` / `/rw board` on the console). Callers must reject
     * non-player senders via [requiresPlayer] before invoking.
     */
    fun buildArguments(
        method: Method,
        sender: CommandSender,
        values: Map<String, String?>,
    ): Array<Any?> {
        val parameters = method.parameters
        val arguments = arrayOfNulls<Any>(parameters.size)
        for (index in parameters.indices) {
            val type = parameters[index].type
            if (Player::class.java.isAssignableFrom(type)) {
                arguments[index] = sender
                continue
            }
            if (CommandSender::class.java.isAssignableFrom(type)) {
                arguments[index] = sender
                continue
            }

            val argument = parameters[index].getAnnotation(Argument::class.java)
            val rawValue = if (argument == null) null else values[argument.value]
            arguments[index] = convertValue(type, rawValue)
        }
        return arguments
    }

    private fun convertValue(type: Class<*>, rawValue: String?): Any? {
        if (rawValue == null) {
            return null
        }
        return when (type) {
            Integer::class.java, Integer.TYPE -> number(rawValue, rawValue.toIntOrNull())
            java.lang.Double::class.java, java.lang.Double.TYPE -> number(rawValue, rawValue.toDoubleOrNull())
            java.lang.Float::class.java, java.lang.Float.TYPE -> number(rawValue, rawValue.toFloatOrNull())
            else -> rawValue
        }
    }

    private fun number(rawValue: String, parsed: Number?): Number = parsed ?: throw InvalidNumberException(rawValue)
}

/** The player typed [input] where a number belongs. */
internal class InvalidNumberException(val input: String) : IllegalArgumentException("Not a number: $input")
