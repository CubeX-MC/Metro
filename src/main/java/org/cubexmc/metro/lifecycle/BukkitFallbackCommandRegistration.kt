package org.cubexmc.metro.lifecycle

import org.bukkit.Bukkit
import org.bukkit.command.Command
import org.bukkit.command.CommandMap
import org.bukkit.command.CommandSender
import org.bukkit.entity.Player
import org.cubexmc.core.CubexCommandSuggestions
import org.cubexmc.metro.Metro
import org.cubexmc.metro.command.newcmd.LineCommand
import org.cubexmc.metro.command.newcmd.MetroCommandHelp
import org.cubexmc.metro.command.newcmd.MetroMainCommand
import org.cubexmc.metro.command.newcmd.PortalCommand
import org.cubexmc.metro.command.newcmd.StopCommand
import org.cubexmc.metro.manager.LineManager
import org.cubexmc.metro.manager.PortalManager
import org.cubexmc.metro.manager.StopManager
import org.incendo.cloud.annotation.specifier.Greedy
import org.incendo.cloud.annotations.Argument
import org.incendo.cloud.annotations.Permission
import java.lang.reflect.Method
import java.util.Locale
import java.util.logging.Level

/**
 * Minimal Bukkit command bridge used when cloud-bukkit is incompatible with a
 * newly released Minecraft server internals.
 */
internal class BukkitFallbackCommandRegistration(
    private val plugin: Metro,
    lineManager: LineManager,
    stopManager: StopManager,
    portalManager: PortalManager,
) {

    private val help = MetroCommandHelp(plugin)
    private val suggestions = CommandSuggestionSources(plugin, help)
    private val entries: List<Entry> =
        discoverEntries(
            listOf(
                MetroMainCommand(plugin, lineManager, stopManager),
                LineCommand(plugin, lineManager, stopManager),
                StopCommand(plugin, stopManager, lineManager),
                PortalCommand(plugin),
            ),
        )

    @Throws(ReflectiveOperationException::class)
    fun register() {
        val commandMap = resolveCommandMap()
        commandMap.register(plugin.name.lowercase(Locale.ROOT), createCommand())
        plugin.logger.info("Registered Metro Bukkit fallback commands.")
    }

    fun createCommand(): Command = MetroFallbackCommand(plugin, entries, help, suggestions)

    @Throws(ReflectiveOperationException::class)
    private fun resolveCommandMap(): CommandMap {
        val getCommandMap = Bukkit.getServer().javaClass.getMethod("getCommandMap")
        return getCommandMap.invoke(Bukkit.getServer()) as CommandMap
    }

    private fun discoverEntries(handlers: List<Any>): List<Entry> {
        val discovered = ArrayList<Entry>()
        for (handler in handlers) {
            for (method in handler.javaClass.declaredMethods) {
                val command = method.getAnnotation(org.incendo.cloud.annotations.Command::class.java) ?: continue
                method.isAccessible = true
                discovered.add(
                    Entry(handler, method, parsePattern(command.value), method.getAnnotation(Permission::class.java)),
                )
            }
        }
        discovered.sortWith(
            compareByDescending<Entry> { it.literalCount() }.thenByDescending { it.pattern.size },
        )
        return discovered
    }

    private fun parsePattern(pattern: String): List<Token> {
        val rawTokens = pattern.trim().split(Regex("\\s+"))
        val tokens = ArrayList<Token>()
        for (index in 1 until rawTokens.size) {
            val rawToken = rawTokens[index]
            if (rawToken.startsWith("<") && rawToken.endsWith(">")) {
                tokens.add(Token.required(rawToken.substring(1, rawToken.length - 1)))
            } else if (rawToken.startsWith("[") && rawToken.endsWith("]")) {
                tokens.add(Token.optional(rawToken.substring(1, rawToken.length - 1)))
            } else {
                tokens.add(Token.literal(rawToken))
            }
        }
        return tokens
    }

    private class Token(val type: TokenType, val name: String, val aliases: Set<String>) {
        fun primaryName(): String = name.substringBefore('|').lowercase(Locale.ROOT)

        companion object {
            fun literal(raw: String): Token {
                val aliases = HashSet<String>()
                for (alias in raw.split("|")) {
                    aliases.add(alias.lowercase(Locale.ROOT))
                }
                return Token(TokenType.LITERAL, raw, aliases)
            }

            fun required(name: String): Token = Token(TokenType.REQUIRED, name, emptySet())

            fun optional(name: String): Token = Token(TokenType.OPTIONAL, name, emptySet())
        }
    }

    private enum class TokenType {
        LITERAL,
        REQUIRED,
        OPTIONAL,
    }

    private class Entry(
        val handler: Any,
        val method: Method,
        val pattern: List<Token>,
        val permission: Permission?,
    ) {
        fun leadingWords(): List<String> =
            pattern.takeWhile { it.type == TokenType.LITERAL }.map { it.primaryName() }

        fun literalCount(): Int = pattern.count { it.type == TokenType.LITERAL }
    }

    private class Match(val entry: Entry, val arguments: Map<String, String?>)

    private class MetroFallbackCommand(
        private val plugin: Metro,
        private val entries: List<Entry>,
        private val help: MetroCommandHelp,
        private val suggestionSources: CommandSuggestionSources,
    ) : Command("metro", "Metro command", "/metro help", listOf("m")) {

        init {
            permission = null
        }

        override fun execute(sender: CommandSender, commandLabel: String, args: Array<out String>): Boolean {
            val match = findMatch(args)
            if (match == null) {
                help.explain(sender, args.toList())
                return true
            }

            val permission = firstPermission(match.entry.permission)
            if (permission != null && permission.isNotBlank() && !sender.hasPermission(permission)) {
                sender.sendMessage(plugin.languageManager.getMessage("plugin.no_permission"))
                return true
            }

            // 需要玩家上下文的子命令（打开 GUI / 登车等）在控制台无法执行。旧实现把控制台
            // CommandSender 塞进 Player 参数，反射抛 "argument type mismatch" 并把栈打成 SEVERE；
            // 这里直接给本地化的“仅玩家可用”提示。
            if (FallbackCommandInvocation.requiresPlayer(match.entry.method) && sender !is Player) {
                sender.sendMessage(plugin.languageManager.getMessage("plugin.players_only"))
                return true
            }

            try {
                match.entry.method.invoke(
                    match.entry.handler,
                    *FallbackCommandInvocation.buildArguments(match.entry.method, sender, match.arguments),
                )
            } catch (e: InvalidNumberException) {
                sender.sendMessage(
                    plugin.languageManager.getMessage("command.guide.invalid_number", mapOf("input" to e.input)),
                )
                help.explain(sender, args.toList())
            } catch (e: ReflectiveOperationException) {
                reportFailure(sender, e)
            } catch (e: RuntimeException) {
                reportFailure(sender, e)
            }
            return true
        }

        private fun reportFailure(sender: CommandSender, error: Throwable) {
            plugin.logger.log(Level.SEVERE, "Failed to execute Metro command", error.cause ?: error)
            sender.sendMessage(plugin.languageManager.getMessage("command.guide.failed"))
        }

        override fun tabComplete(sender: CommandSender, alias: String, args: Array<out String>): List<String> {
            val suggestions = ArrayList<String>()
            for (entry in entries) {
                if (help.isVisible(sender, entry.leadingWords())) addTabSuggestions(entry, sender, args, suggestions)
            }
            return suggestions.distinct().sorted()
        }

        private fun findMatch(args: Array<out String>): Match? {
            for (entry in entries) {
                val match = matchEntry(entry, args)
                if (match != null) {
                    return match
                }
            }
            return null
        }

        private fun matchEntry(entry: Entry, args: Array<out String>): Match? {
            val values = HashMap<String, String?>()
            var argIndex = 0
            for (token in entry.pattern) {
                if (token.type == TokenType.LITERAL) {
                    if (argIndex >= args.size || !token.aliases.contains(args[argIndex].lowercase(Locale.ROOT))) {
                        return null
                    }
                    argIndex++
                    continue
                }

                val greedy = isGreedyArgument(entry.method, token.name)
                if (argIndex >= args.size) {
                    if (token.type == TokenType.OPTIONAL) {
                        values[token.name] = null
                        continue
                    }
                    return null
                }
                if (greedy) {
                    values[token.name] = args.copyOfRange(argIndex, args.size).joinToString(" ")
                    argIndex = args.size
                } else {
                    values[token.name] = args[argIndex]
                    argIndex++
                }
            }
            return if (argIndex == args.size) Match(entry, values) else null
        }

        private fun isGreedyArgument(method: Method, argumentName: String): Boolean {
            for (parameter in method.parameters) {
                val argument = parameter.getAnnotation(Argument::class.java)
                if (argument != null && argumentName == argument.value) {
                    return parameter.isAnnotationPresent(Greedy::class.java)
                }
            }
            return false
        }

        private fun firstPermission(permission: Permission?): String? {
            if (permission == null || permission.value.isEmpty()) {
                return null
            }
            return permission.value[0]
        }

        private fun addTabSuggestions(entry: Entry, sender: CommandSender, args: Array<out String>, suggestions: MutableList<String>) {
            if (args.isEmpty()) {
                return
            }
            var argIndex = 0
            for (token in entry.pattern) {
                val current = argIndex == args.size - 1
                if (token.type == TokenType.LITERAL) {
                    if (current) {
                        // Only the full name: offering its one-letter alias too is noise.
                        addMatching(suggestions, listOf(token.primaryName()), args[argIndex])
                        return
                    }
                    if (argIndex >= args.size || !token.aliases.contains(args[argIndex].lowercase(Locale.ROOT))) {
                        return
                    }
                    argIndex++
                    continue
                }
                if (current) {
                    addMatching(suggestions, suggestionsFor(entry.method, token.name, sender), args[argIndex])
                    return
                }
                argIndex++
            }
        }

        private fun addMatching(suggestions: MutableList<String>, candidates: Collection<String>, prefix: String) {
            suggestions.addAll(CubexCommandSuggestions.matching(candidates, prefix))
        }

        private fun suggestionsFor(method: Method, argumentName: String, sender: CommandSender): Collection<String> {
            val argument = method.parameters.firstNotNullOfOrNull { parameter ->
                parameter.getAnnotation(Argument::class.java)?.takeIf { it.value == argumentName }
            }
            return argument?.let { suggestionSources.values(it.suggestions, sender) }.orEmpty()
        }
    }
}
