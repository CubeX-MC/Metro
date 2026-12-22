package org.cubexmc.metro.lifecycle

import java.io.File
import org.bukkit.command.CommandSender
import org.bukkit.configuration.file.YamlConfiguration
import org.bukkit.entity.Player
import org.cubexmc.metro.Metro
import org.cubexmc.metro.command.newcmd.LineCommand
import org.cubexmc.metro.command.newcmd.MetroCommandHelp
import org.cubexmc.metro.command.newcmd.MetroMainCommand
import org.cubexmc.metro.command.newcmd.PortalCommand
import org.cubexmc.metro.command.newcmd.StopCommand
import org.cubexmc.metro.manager.LanguageManager
import org.cubexmc.metro.manager.LineManager
import org.cubexmc.metro.manager.PortalManager
import org.cubexmc.metro.manager.StopManager
import org.cubexmc.metro.update.MetroMigrations
import org.incendo.cloud.CommandManager
import org.incendo.cloud.annotations.AnnotationParser
import org.incendo.cloud.annotations.Argument
import org.incendo.cloud.annotations.Command
import org.incendo.cloud.execution.ExecutionCoordinator
import org.incendo.cloud.internal.CommandRegistrationHandler
import org.incendo.cloud.suggestion.Suggestion
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertFalse
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test
import org.mockito.ArgumentMatchers.anyMap
import org.mockito.ArgumentMatchers.anyString
import org.mockito.Mockito.mock
import org.mockito.Mockito.`when`

/** The command surface as a user meets it, through both the Bukkit fallback and Cloud. */
class CommandGuidanceTest {
    private val sent = ArrayList<String>()
    private val lines = mock(LineManager::class.java)
    private val stops = mock(StopManager::class.java)
    private val portals = mock(PortalManager::class.java)
    private val lang = mock(LanguageManager::class.java)
    private val plugin = mock(Metro::class.java).also { plugin ->
        // Renders as "key{placeholders}", so assertions name the message instead of its wording.
        `when`(lang.getMessage(anyString())).thenAnswer { it.getArgument<String>(0) }
        `when`(lang.getMessage(anyString(), anyMap())).thenAnswer { "${it.getArgument<String>(0)}${it.getArgument<Any>(1)}" }
        `when`(plugin.languageManager).thenReturn(lang)
        `when`(plugin.lineManager).thenReturn(lines)
        `when`(plugin.stopManager).thenReturn(stops)
        `when`(plugin.portalManager).thenReturn(portals)
        `when`(plugin.name).thenReturn("Metro")
        `when`(plugin.logger).thenReturn(java.util.logging.Logger.getAnonymousLogger())
    }
    private val fallback = BukkitFallbackCommandRegistration(plugin, lines, stops, portals).createCommand()

    @Test
    fun `a typo gets one correction instead of the whole help`() {
        run(console("metro.admin"), "lin", "list")
        assertEquals(listOf("command.guide.unknown{input=lin list}", "command.guide.did_you_mean{command=/m line list}"), sent)

        sent.clear()
        run(console("metro.admin"), "l", "lst", "2")
        assertEquals("command.guide.did_you_mean{command=/m line list 2}", sent.last())
    }

    @Test
    fun `missing arguments show the usage of that command only`() {
        run(console("metro.admin"), "line", "info")
        assertEquals(listOf("command.guide.usage", "line.help_info"), sent)
    }

    @Test
    fun `a word where a number belongs is named and does not reach the log`() {
        run(player("metro.admin"), "line", "setmaxspeed", "red", "fast")
        assertEquals("command.guide.invalid_number{input=fast}", sent.first())
        assertTrue("command.guide.usage" in sent)
    }

    @Test
    fun `console is told when a command needs a player`() {
        run(console("metro.admin"), "line", "create")
        assertEquals(listOf("plugin.players_only"), sent)
    }

    @Test
    fun `console can list stops`() {
        run(console("metro.admin"), "stop", "list")
        assertEquals(listOf("stop.list_empty"), sent)
    }

    @Test
    fun `completion follows permissions`() {
        val visitor = player("metro.gui")
        assertFalse("reload" in complete(visitor, ""))
        assertFalse("setprice" in complete(visitor, "line", ""))
        assertTrue("info" in complete(visitor, "line", ""))
        assertFalse("l" in complete(visitor, ""))

        val admin = player("metro.gui", "metro.admin")
        assertTrue("reload" in complete(admin, ""))
        assertTrue("setprice" in complete(admin, "line", ""))
        assertEquals(listOf("maintenance", "normal", "suspended"), complete(admin, "line", "setstatus", "red", ""))
        assertEquals(listOf("confirm"), complete(admin, "line", "delete", "red", ""))
    }

    @Test
    fun `cloud reports the same guidance as the fallback`() {
        val manager = TestCommandManager()
        val help = MetroCommandHelp(plugin)
        for (name in CommandSuggestionSources(plugin, help).names) {
            manager.parserRegistry().registerSuggestionProvider(name) { _, _ ->
                java.util.concurrent.CompletableFuture.completedFuture(emptyList<Suggestion>())
            }
        }
        AnnotationParser(manager, CommandSender::class.java).parse(*handlers().toTypedArray())
        CloudCommandErrors(plugin, help).install(manager)

        val expected = mapOf(
            "m line lst" to "command.guide.did_you_mean{command=/m line list}",
            "m line info" to "line.help_info",
            "m lin" to "command.guide.did_you_mean{command=/m line}",
            "m line create" to "plugin.players_only",
        )
        for ((input, last) in expected) {
            sent.clear()
            manager.commandExecutor().executeCommand(console("metro.admin"), input).exceptionally { null }.join()
            assertEquals(last, sent.lastOrNull(), input)
        }
        sent.clear()
        manager.commandExecutor().executeCommand(player("metro.admin"), "m line setmaxspeed red fast")
            .exceptionally { null }.join()
        assertEquals("command.guide.invalid_number{input=fast}", sent.first())
    }

    @Test
    fun `every command is documented and every suggestion name is known`() {
        val names = CommandSuggestionSources(plugin, MetroCommandHelp(plugin)).names
        val help = MetroCommandHelp(plugin)
        val admin = player("metro.admin", "metro.gui", "metro.use", "metro.tp")
        for (method in handlers().flatMap { it.javaClass.declaredMethods.toList() }) {
            val pattern = method.getAnnotation(Command::class.java)?.value ?: continue
            val words = pattern.split(' ').drop(1).takeWhile { it.first().isLetter() }.map { it.substringBefore('|') }
            assertTrue(help.isVisible(admin, words.take(2)), pattern)
            for (parameter in method.parameters) {
                val suggestions = parameter.getAnnotation(Argument::class.java)?.suggestions.orEmpty()
                assertTrue(suggestions.isEmpty() || suggestions in names, "$pattern: $suggestions")
            }
        }
    }

    @Test
    fun `every language documents every command under its real name`() {
        val help = MetroCommandHelp(plugin)
        val admin = player("metro.admin", "metro.gui", "metro.use", "metro.tp")
        for (language in MetroMigrations.BUNDLED_LANGUAGES) {
            val texts = YamlConfiguration.loadConfiguration(resource("lang/$language.yml"))
            for (group in listOf("line", "stop", "portal")) {
                for (name in help.visibleNames(admin, group)) {
                    val text = texts.getString("$group.help_$name").orEmpty()
                    assertTrue(text.contains("/m $group $name"), "$language $group.help_$name: $text")
                }
            }
            for (name in help.visibleNames(admin, null)) {
                assertTrue(texts.getString("command.help_$name").orEmpty().contains("/m $name"), "$language $name")
            }
            for (key in listOf("unknown", "did_you_mean", "usage", "click_hint", "page", "invalid_number", "failed")) {
                assertTrue(texts.isString("command.guide.$key"), "$language $key")
            }
            assertTrue(texts.isString("plugin.reload_failed"), language)
        }
    }

    private fun handlers(): List<Any> = listOf(
        MetroMainCommand(plugin, lines, stops),
        LineCommand(plugin, lines, stops),
        StopCommand(plugin, stops, lines),
        PortalCommand(plugin),
    )

    private fun run(sender: CommandSender, vararg args: String) = fallback.execute(sender, "m", arrayOf(*args))

    private fun complete(sender: CommandSender, vararg args: String): List<String> =
        fallback.tabComplete(sender, "m", arrayOf(*args))

    private fun console(vararg permissions: String): CommandSender = mock(CommandSender::class.java).record(permissions)

    private fun player(vararg permissions: String): Player {
        val player = mock(Player::class.java).record(permissions)
        val chat = mock(Player.Spigot::class.java)
        `when`(player.spigot()).thenReturn(chat)
        return player
    }

    private fun <T : CommandSender> T.record(permissions: Array<out String>): T = also { sender ->
        permissions.forEach { `when`(sender.hasPermission(it)).thenReturn(true) }
        `when`(sender.sendMessage(anyString())).thenAnswer { sent.add(it.getArgument(0)); null }
    }

    private fun resource(path: String): File =
        listOf(File("src/main/resources/$path"), File("Metro/src/main/resources/$path")).first(File::exists)

    private class TestCommandManager : CommandManager<CommandSender>(
        ExecutionCoordinator.simpleCoordinator(),
        CommandRegistrationHandler.nullCommandRegistrationHandler(),
    ) {
        override fun hasPermission(sender: CommandSender, permission: String): Boolean =
            permission.isEmpty() || sender.hasPermission(permission)
    }
}
