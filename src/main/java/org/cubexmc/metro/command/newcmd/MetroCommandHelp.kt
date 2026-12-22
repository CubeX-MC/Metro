package org.cubexmc.metro.command.newcmd

import java.util.Locale
import org.bukkit.command.CommandSender
import org.bukkit.entity.Player
import org.cubexmc.command.CommandGuide
import org.cubexmc.command.CommandGuideKeys
import org.cubexmc.command.CommandGuideView
import org.cubexmc.command.CommandTopic
import org.cubexmc.metro.Metro
import org.cubexmc.metro.util.OwnershipUtil

/**
 * Help, usage hints and typo correction for `/m` and its `line`, `stop` and `portal` groups.
 *
 * Each command states who may run it, and help, completion and corrections all follow that. Commands
 * on a single line or stop are shown to anyone who may create one or already manages one.
 */
class MetroCommandHelp(private val plugin: Metro) {
    private val root = group(
        "m",
        "command",
        listOf(
            CommandTopic("gui", "command.help_gui") { it is Player && it.hasPermission("metro.gui") },
            CommandTopic("line", "command.help_line", null),
            CommandTopic("stop", "command.help_stop", null),
            CommandTopic("portal", "command.help_portal", null),
            CommandTopic("reload", "command.help_reload", OwnershipUtil.PERMISSION_ADMIN),
        ),
    )
    private val groups: Map<String, Group> = mapOf("line" to lineGroup(), "stop" to stopGroup(), "portal" to portalGroup())

    /** `/m help [page | command words...]`. */
    fun sendHelp(sender: CommandSender, words: List<String>) {
        val group = groups[canonical(words.firstOrNull())]
        if (group == null) root.view.sendHelp(sender, words) else group.view.sendHelp(sender, words.drop(1))
    }

    /** Nothing matched [words]: shows the usage of the command that was meant, or corrects the typo. */
    fun explain(sender: CommandSender, words: List<String>) {
        val group = groups[canonical(words.firstOrNull())]
        if (group == null) explain(sender, root, words) else explain(sender, group, words.drop(1))
    }

    private fun explain(sender: CommandSender, group: Group, words: List<String>) {
        val name = words.firstOrNull()?.lowercase(Locale.ROOT)
        when {
            name == null || name == HELP -> group.view.sendHelp(sender)
            name !in group.names -> group.view.sendUnknown(sender, words)
            name !in group.guide.literals(sender) -> sendDenied(sender)
            else -> group.view.sendUsage(sender, words)
        }
    }

    private fun sendDenied(sender: CommandSender) {
        val key = if (sender is Player) "plugin.no_permission" else "plugin.players_only"
        sender.sendMessage(plugin.languageManager.getMessage(key))
    }

    /** Whether completion may offer the command named by the literal [words] (`line`, `setprice`). */
    fun isVisible(sender: CommandSender, words: List<String>): Boolean {
        val group = groups[words.firstOrNull()]
        val name = (if (group == null) words.firstOrNull() else words.getOrNull(1)) ?: return true
        return name == HELP || name in (group ?: root).guide.literals(sender)
    }

    /** Command names of [group] (`line`, `stop`, `portal`), or the top-level ones for `null`. */
    fun visibleNames(sender: CommandSender, group: String?): List<String> =
        (groups[group] ?: root).guide.literals(sender)

    private fun lineGroup(): Group {
        val create: Visibility = { it is Player && OwnershipUtil.canCreateLine(it) }
        val manage: Visibility = { sender ->
            create(sender) ||
                sender is Player && plugin.lineManager.getAllLines().any { OwnershipUtil.canManageLine(sender, it) }
        }
        fun topic(name: String, takesArguments: Boolean = true, visible: Visibility) =
            CommandTopic(name, "line.help_$name", takesArguments, visible = visible)
        val topics = listOf(
            topic("list", takesArguments = false, visible = everyone),
            topic("create", visible = create),
            topic("info", visible = everyone),
            topic("stops", visible = everyone),
            topic("addstop", visible = manage),
            topic("delstop", visible = manage),
            topic("rename", visible = manage),
            topic("setcolor", visible = manage),
            topic("setterminus", visible = manage),
            topic("setmaxspeed", visible = manage),
            topic("setprice", visible = manage),
            topic("priceinfo", visible = everyone),
            topic("setstatus", visible = manage),
            topic("recordroute", visible = manage),
            topic("routeinfo", visible = everyone),
            topic("clearroute", visible = manage),
            topic("protect", visible = manage),
            topic("addportal", visible = manage),
            topic("delportal", visible = manage),
            topic("portals", visible = everyone),
            topic("clonereverse", visible = manage),
            topic("trust", visible = manage),
            topic("untrust", visible = manage),
            topic("owner", visible = manage),
            topic("delete", visible = manage),
        )
        return group("m line", "line", topics)
    }

    private fun stopGroup(): Group {
        val create: Visibility = { it is Player && OwnershipUtil.canCreateStop(it) }
        val manage: Visibility = { sender ->
            val stops = plugin.stopManager
            create(sender) ||
                sender is Player && stops.getAllStopIds().any { OwnershipUtil.canManageStop(sender, stops.getStop(it)) }
        }
        val teleport: Visibility = { it is Player && it.hasPermission("metro.tp") }
        fun topic(name: String, takesArguments: Boolean = true, visible: Visibility) =
            CommandTopic(name, "stop.help_$name", takesArguments, visible = visible)
        val topics = listOf(
            topic("list", takesArguments = false, visible = everyone),
            topic("create", visible = create),
            topic("info", visible = everyone),
            topic("tp", visible = teleport),
            topic("setcorners", visible = manage),
            topic("setpoint", visible = manage),
            topic("rename", visible = manage),
            topic("addtransfer", visible = manage),
            topic("deltransfer", visible = manage),
            topic("listtransfers", visible = everyone),
            topic("settitle", visible = manage),
            topic("deltitle", visible = manage),
            topic("listtitles", visible = everyone),
            topic("link", visible = manage),
            topic("trust", visible = manage),
            topic("untrust", visible = manage),
            topic("owner", visible = manage),
            topic("delete", visible = manage),
        )
        return group("m stop", "stop", topics)
    }

    private fun portalGroup(): Group {
        val create: Visibility = { it is Player && OwnershipUtil.canCreatePortal(it) }
        val manage: Visibility = { sender ->
            create(sender) ||
                sender is Player && plugin.portalManager?.getAllPortals().orEmpty().any { OwnershipUtil.canManagePortal(sender, it) }
        }
        val admin: Visibility = { it.hasPermission(OwnershipUtil.PERMISSION_ADMIN) }
        fun topic(name: String, takesArguments: Boolean = true, visible: Visibility) =
            CommandTopic(name, "portal.help_$name", takesArguments, visible = visible)
        val topics = listOf(
            topic("list", takesArguments = false, visible = everyone),
            topic("create", visible = create),
            topic("setdest", visible = manage),
            topic("trust", visible = manage),
            topic("untrust", visible = manage),
            topic("owner", visible = manage),
            topic("delete", visible = manage),
            topic("reload", takesArguments = false, visible = admin),
        )
        return group("m portal", "portal", topics)
    }

    private fun group(label: String, section: String, topics: List<CommandTopic>): Group {
        val guide = CommandGuide(label, topics)
        val keys = CommandGuideKeys(
            header = "$section.help_header",
            unknown = "command.guide.unknown",
            didYouMean = "command.guide.did_you_mean",
            usage = "command.guide.usage",
            clickHint = "command.guide.click_hint",
            page = "command.guide.page",
        )
        val view = CommandGuideView(guide, keys) { _, key, values ->
            val lang = plugin.languageManager
            if (values.isEmpty()) lang.getMessage(key) else lang.getMessage(key, values)
        }
        return Group(guide, view, topics.map { it.path }.toSet())
    }

    private class Group(val guide: CommandGuide, val view: CommandGuideView, val names: Set<String>)

    companion object {
        private const val HELP = "help"
        private val everyone: Visibility = { true }

        private fun canonical(word: String?): String? =
            when (val name = word?.lowercase(Locale.ROOT)) {
                "l" -> "line"
                "s" -> "stop"
                else -> name
            }
    }
}

private typealias Visibility = (CommandSender) -> Boolean
