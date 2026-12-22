package org.cubexmc.metro.lifecycle

import org.bukkit.Bukkit
import org.bukkit.command.CommandSender
import org.cubexmc.metro.Metro
import org.cubexmc.metro.command.newcmd.MetroCommandHelp
import org.cubexmc.metro.service.StopCommandService

/**
 * Completion values by the provider name that commands use in `@Argument(suggestions = ...)`.
 * Cloud and the Bukkit fallback both read this one table, so they cannot drift apart.
 */
internal class CommandSuggestionSources(private val plugin: Metro, private val help: MetroCommandHelp) {
    private val sources: Map<String, (CommandSender) -> Collection<String>> =
        mapOf(
            "lineIds" to { plugin.lineManager.getAllLines().map { it.id } },
            "stopIds" to { plugin.stopManager.getAllStopIds() },
            "portalIds" to { plugin.portalManager?.getAllPortals().orEmpty().map { it.id }.sorted() },
            "playerNames" to { Bukkit.getOnlinePlayers().map { it.name }.sorted() },
            "helpTopics" to { help.visibleNames(it, null) },
            "lineTopics" to { help.visibleNames(it, "line") },
            "stopTopics" to { help.visibleNames(it, "stop") },
            "portalTopics" to { help.visibleNames(it, "portal") },
            "confirm" to { listOf("confirm") },
            "lineColors" to { LINE_COLORS },
            "protectModes" to { listOf("status", "on", "off") },
            "titleTypes" to { StopCommandService.TITLE_TYPES.sorted() },
            "titleKeys" to { StopCommandService.TITLE_KEYS.sorted() },
            "linkActions" to { listOf("allow", "deny") },
            "pageNumbers" to { (1..10).map { it.toString() } },
            "stopIndexes" to { listOf("0", "1", "2", "3", "4", "5", "10") },
            "yawValues" to { listOf("0", "90", "180", "-90") },
            "speedValues" to { listOf("0.4", "0.8", "1.0", "1.2") },
            "priceValues" to { listOf("0", "1", "2", "5", "10") },
            "lineStatusValues" to { listOf("normal", "suspended", "maintenance") },
        )

    val names: Set<String> get() = sources.keys

    fun values(name: String, sender: CommandSender): Collection<String> = sources[name]?.invoke(sender).orEmpty()

    private companion object {
        val LINE_COLORS = "0123456789abcdef".map { "&$it" } + "&#55AAFF"
    }
}
