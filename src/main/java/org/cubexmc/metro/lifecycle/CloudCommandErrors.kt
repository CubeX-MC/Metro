package org.cubexmc.metro.lifecycle

import org.bukkit.command.CommandSender
import org.cubexmc.metro.Metro
import org.cubexmc.metro.command.newcmd.MetroCommandHelp
import org.incendo.cloud.CommandManager
import org.incendo.cloud.context.CommandContext
import org.incendo.cloud.exception.ArgumentParseException
import org.incendo.cloud.exception.InvalidCommandSenderException
import org.incendo.cloud.exception.InvalidSyntaxException
import org.incendo.cloud.exception.NoPermissionException
import org.incendo.cloud.exception.NoSuchCommandException
import org.incendo.cloud.exception.parsing.NumberParseException

/** Replaces Cloud's built-in English errors with the plugin's own texts and command guide. */
internal class CloudCommandErrors(private val plugin: Metro, private val help: MetroCommandHelp) {

    fun install(manager: CommandManager<CommandSender>) {
        val errors = manager.exceptionController()
        errors.registerHandler(NoSuchCommandException::class.java) { explain(it.context()) }
        errors.registerHandler(InvalidSyntaxException::class.java) { explain(it.context()) }
        errors.registerHandler(ArgumentParseException::class.java) { failure ->
            val cause = failure.exception().cause
            if (cause is NumberParseException) sendInvalidNumber(failure.context().sender(), cause.input())
            explain(failure.context())
        }
        errors.registerHandler(NoPermissionException::class.java) { send(it.context(), "plugin.no_permission") }
        errors.registerHandler(InvalidCommandSenderException::class.java) { send(it.context(), "plugin.players_only") }
    }

    private fun explain(context: CommandContext<CommandSender>) {
        val words = context.rawInput().input().trim().split(' ').filter(String::isNotEmpty)
        help.explain(context.sender(), words.drop(1))
    }

    private fun sendInvalidNumber(sender: CommandSender, input: String) {
        sender.sendMessage(plugin.languageManager.getMessage("command.guide.invalid_number", mapOf("input" to input)))
    }

    private fun send(context: CommandContext<CommandSender>, key: String) {
        context.sender().sendMessage(plugin.languageManager.getMessage(key))
    }
}
