package org.cubexmc.metro.lifecycle

import org.bukkit.command.CommandSender
import org.bukkit.entity.Player
import org.incendo.cloud.annotations.Argument
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertFalse
import org.junit.jupiter.api.Assertions.assertSame
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test
import org.mockito.Mockito.mock

/**
 * Regression for the Bukkit fallback command bridge (2026-10-18 isolated-server smoke found
 * `IllegalArgumentException: argument type mismatch` for console `/m gui`, `/m line info l1`).
 *
 * Root cause: `Player` extends `CommandSender` and the old argument builder checked
 * `CommandSender` first, so a console sender was passed into a `Player` parameter.
 */
class FallbackCommandInvocationTest {

    private class Handlers {
        fun playerCommand(@Argument("player") player: Player, @Argument("text") text: String) = Unit

        fun consoleCommand(@Argument("text") text: String) = Unit

        fun typedCommand(@Argument("amount") amount: Int, @Argument("ratio") ratio: Double) = Unit
    }

    @Test
    fun `player parameter is detected as requiring a player`() {
        assertTrue(FallbackCommandInvocation.requiresPlayer(playerCommand()))
    }

    @Test
    fun `console-only command does not require a player`() {
        assertFalse(FallbackCommandInvocation.requiresPlayer(consoleCommand()))
    }

    @Test
    fun `player parameter receives the player sender instead of a type mismatch`() {
        val player = mock(Player::class.java)

        val arguments = FallbackCommandInvocation.buildArguments(
            playerCommand(),
            player,
            mapOf("player" to "ignored", "text" to "hello"),
        )

        assertEquals(2, arguments.size)
        assertSame(player, arguments[0])
        assertEquals("hello", arguments[1])
    }

    @Test
    fun `command sender parameter receives the sender`() {
        val sender = mock(CommandSender::class.java)

        val arguments = FallbackCommandInvocation.buildArguments(
            consoleCommand(),
            sender,
            mapOf("text" to "world"),
        )

        assertEquals(1, arguments.size)
        assertEquals("world", arguments[0])
    }

    @Test
    fun `typed arguments are converted for reflection`() {
        val sender = mock(CommandSender::class.java)

        val arguments = FallbackCommandInvocation.buildArguments(
            typedCommand(),
            sender,
            mapOf("amount" to "7", "ratio" to "0.5"),
        )

        assertEquals(7, arguments[0])
        assertEquals(0.5, arguments[1])
    }

    private fun playerCommand() =
        Handlers::class.java.getDeclaredMethod("playerCommand", Player::class.java, String::class.java)

    private fun consoleCommand() =
        Handlers::class.java.getDeclaredMethod("consoleCommand", String::class.java)

    private fun typedCommand() =
        Handlers::class.java.getDeclaredMethod("typedCommand", Int::class.javaPrimitiveType, Double::class.javaPrimitiveType)
}
