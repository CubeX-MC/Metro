package org.cubexmc.metro.command.newcmd

import org.bukkit.command.CommandSender
import org.bukkit.entity.Player
import org.cubexmc.config.MigrationException
import org.cubexmc.metro.Metro
import org.cubexmc.metro.manager.LineManager
import org.cubexmc.metro.manager.StopManager
import org.cubexmc.metro.update.DataFileUpdater
import org.cubexmc.metro.update.MetroMigrations
import org.cubexmc.metro.util.OwnershipUtil
import org.incendo.cloud.annotation.specifier.Greedy
import org.incendo.cloud.annotations.Argument
import org.incendo.cloud.annotations.Command
import org.incendo.cloud.annotations.CommandDescription
import org.incendo.cloud.annotations.Permission

class MetroMainCommand(
    private val plugin: Metro,
    lineManager: LineManager?,
    stopManager: StopManager?,
) {

    private val help = MetroCommandHelp(plugin)
    private val lineManagerRef: LineManager? = lineManager
    private val stopManagerRef: StopManager? = stopManager

    private val lineManager: LineManager
        get() = lineManagerRef ?: throw NullPointerException("lineManager")

    private val stopManager: StopManager
        get() = stopManagerRef ?: throw NullPointerException("stopManager")

    @Command("m|metro")
    @CommandDescription("Metro Main Command")
    fun root(sender: CommandSender) {
        if (sender is Player) {
            if (!sender.hasPermission("metro.gui")) {
                sender.sendMessage(plugin.languageManager.getMessage("plugin.no_permission"))
                return
            }
            gui(sender)
            return
        }
        help(sender)
    }

    @Command("m|metro help")
    @CommandDescription("Show Metro Help Menu")
    fun help(sender: CommandSender) {
        help.sendHelp(sender, emptyList())
    }

    @Command("m|metro help <topic>")
    @CommandDescription("Show Help For One Command")
    fun helpTopic(sender: CommandSender, @Greedy @Argument(value = "topic", suggestions = "helpTopics") topic: String) {
        help.sendHelp(sender, topic.split(' ').filter(String::isNotEmpty))
    }

    @Command("m|metro gui")
    @CommandDescription("Open the Metro GUI")
    @Permission("metro.gui")
    fun gui(player: Player) {
        plugin.guiManager.openMainMenu(player)
    }

    @Command("m|metro reload")
    @CommandDescription("Reload Metro configuration")
    @Permission("metro.admin")
    fun reload(sender: CommandSender) {
        if (sender is Player && !OwnershipUtil.hasAdminBypass(sender)) {
            sender.sendMessage(plugin.languageManager.getMessage("plugin.no_permission"))
            return
        }

        plugin.flushPersistentData()
        plugin.ensureDefaultConfigs()
        try {
            MetroMigrations.migrateConfig(plugin)
            MetroMigrations.ensureLanguageResources(plugin)
            MetroMigrations.migrateBundledLanguages(plugin)
        } catch (ex: MigrationException) {
            plugin.logger.warning("Failed to migrate Metro configuration during reload: " + ex.message)
            sender.sendMessage(plugin.languageManager.getMessage("plugin.reload_failed"))
            return
        }
        plugin.reloadConfig()
        plugin.configFacade.reload()
        plugin.refreshVaultIntegration()
        DataFileUpdater.migrateAll(plugin)
        lineManager.reload()
        stopManager.reload()
        plugin.portalManager?.load()
        plugin.languageManager.loadLanguages()

        plugin.refreshMapIntegrations()

        sender.sendMessage(plugin.languageManager.getMessage("plugin.reload"))
    }
}
