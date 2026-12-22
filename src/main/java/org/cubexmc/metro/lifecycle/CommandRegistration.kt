package org.cubexmc.metro.lifecycle

import org.bukkit.Bukkit
import org.bukkit.command.CommandSender
import org.bukkit.entity.Entity
import org.cubexmc.metro.Metro
import org.cubexmc.metro.command.newcmd.LineCommand
import org.cubexmc.metro.command.newcmd.MetroCommandHelp
import org.cubexmc.metro.command.newcmd.MetroMainCommand
import org.cubexmc.metro.command.newcmd.PortalCommand
import org.cubexmc.metro.command.newcmd.StopCommand
import org.cubexmc.metro.manager.LineManager
import org.cubexmc.metro.manager.PortalManager
import org.cubexmc.metro.manager.StopManager
import org.cubexmc.metro.util.VersionUtil
import org.incendo.cloud.CommandManager
import org.incendo.cloud.SenderMapper
import org.incendo.cloud.annotations.AnnotationParser
import org.incendo.cloud.bukkit.CloudBukkitCapabilities
import org.incendo.cloud.execution.ExecutionCoordinator
import org.incendo.cloud.paper.LegacyPaperCommandManager
import org.incendo.cloud.suggestion.Suggestion
import java.lang.reflect.Proxy
import java.util.concurrent.CompletableFuture

/**
 * Registers Cloud commands and suggestion providers.
 */
class CommandRegistration(
    private val plugin: Metro,
    private val lineManager: LineManager,
    private val stopManager: StopManager,
    private val portalManager: PortalManager,
) {

    fun register(): Result? {
        if (VersionUtil.isVersionAtLeast(FALLBACK_MAJOR, FALLBACK_MINOR, FALLBACK_PATCH)) {
            try {
                BukkitFallbackCommandRegistration(plugin, lineManager, stopManager, portalManager).register()
                plugin.logger.info("已为 Minecraft 26.1+ 启用 Bukkit 命令兼容层。")
                return Result(null, null)
            } catch (e: Exception) {
                plugin.logger.severe("Failed to initialize Bukkit command fallback:")
                e.printStackTrace()
                Bukkit.getPluginManager().disablePlugin(plugin)
                return null
            }
        }

        return try {
            val commandManager = createCommandManager()
            val annotationParser = AnnotationParser(commandManager, CommandSender::class.java)

            val help = MetroCommandHelp(plugin)
            registerSuggestionProviders(commandManager, help)
            CloudCommandErrors(plugin, help).install(commandManager)
            annotationParser.parse(
                MetroMainCommand(plugin, lineManager, stopManager),
                LineCommand(plugin, lineManager, stopManager),
                StopCommand(plugin, stopManager, lineManager),
                PortalCommand(plugin),
            )

            plugin.logger.info("Cloud Command Framework initialized successfully.")
            Result(commandManager, annotationParser)
        } catch (e: Exception) {
            registerBukkitFallbackAfterCloudFailure(e)
        } catch (e: LinkageError) {
            registerBukkitFallbackAfterCloudFailure(e)
        }
    }

    private fun registerBukkitFallbackAfterCloudFailure(cause: Throwable): Result? {
        plugin.logger.warning(
            "Cloud Command Framework 初始化失败，将尝试 Bukkit fallback。原因: " +
                cause.javaClass.simpleName + ": " + cause.message,
        )
        return try {
            BukkitFallbackCommandRegistration(plugin, lineManager, stopManager, portalManager).register()
            Result(null, null)
        } catch (fallbackError: Exception) {
            plugin.logger.severe("Failed to initialize Cloud Command Framework and Bukkit fallback:")
            fallbackError.printStackTrace()
            Bukkit.getPluginManager().disablePlugin(plugin)
            null
        }
    }

    private fun createCommandManager(): CommandManager<CommandSender> {
        try {
            Class.forName("io.papermc.paper.plugin.lifecycle.event.LifecycleEventManager")
            val commandSourceStackClass = Class.forName("io.papermc.paper.command.brigadier.CommandSourceStack")

            val mapper: SenderMapper<Any, CommandSender> =
                SenderMapper.create(
                    { source ->
                        try {
                            source.javaClass.getMethod("getSender").invoke(source) as CommandSender
                        } catch (e: Exception) {
                            throw RuntimeException("Failed to map CommandSourceStack to CommandSender", e)
                        }
                    },
                    { sender ->
                        Proxy.newProxyInstance(
                            commandSourceStackClass.classLoader,
                            arrayOf<Class<*>>(commandSourceStackClass),
                        ) { proxy, method, args ->
                            when (method.name) {
                                "getSender" -> sender
                                "getLocation" -> (sender as? Entity)?.location
                                "getExecutor" -> if (sender is Entity) sender else null
                                "toString" -> "CommandSourceStackProxy[" + sender.name + "]"
                                "equals" -> args != null && args.size == 1 && proxy === args[0]
                                "hashCode" -> System.identityHashCode(proxy)
                                else -> null
                            }
                        }
                    },
                )

            return try {
                val manager = PaperCommandManagerBootstrap.buildOnEnable(plugin, mapper)
                plugin.logger.info("已加载新版 PaperCommandManager (1.20.5+)")
                manager
            } catch (e: RuntimeException) {
                warnModernManagerFailure(e)
                createLegacyCommandManager(false)
            } catch (e: LinkageError) {
                warnModernManagerFailure(e)
                createLegacyCommandManager(false)
            }
        } catch (_: ClassNotFoundException) {
            return createLegacyCommandManager(true)
        }
    }

    private fun warnModernManagerFailure(cause: Throwable) {
        plugin.logger.warning(
            "新版 PaperCommandManager 初始化失败，将降级为兼容命令注册。原因: " +
                cause.javaClass.simpleName + ": " + cause.message,
        )
    }

    private fun createLegacyCommandManager(enableNativeBrigadier: Boolean): LegacyPaperCommandManager<CommandSender> {
        val legacyManager =
            LegacyPaperCommandManager(
                plugin,
                ExecutionCoordinator.simpleCoordinator(),
                SenderMapper.identity<CommandSender>(),
            )

        if (enableNativeBrigadier && legacyManager.hasCapability(CloudBukkitCapabilities.NATIVE_BRIGADIER)) {
            try {
                legacyManager.registerBrigadier()
            } catch (e: RuntimeException) {
                warnBrigadierFailure(e)
            } catch (e: LinkageError) {
                warnBrigadierFailure(e)
            }
        }
        if (legacyManager.hasCapability(CloudBukkitCapabilities.ASYNCHRONOUS_COMPLETION)) {
            try {
                legacyManager.registerAsynchronousCompletions()
            } catch (e: RuntimeException) {
                warnAsynchronousCompletionFailure(e)
            } catch (e: LinkageError) {
                warnAsynchronousCompletionFailure(e)
            }
        }

        plugin.logger.info(
            if (enableNativeBrigadier) {
                "已加载兼容版 LegacyPaperCommandManager (1.20.4 及以下)"
            } else {
                "已加载降级版 LegacyPaperCommandManager (Bukkit command fallback)"
            },
        )
        return legacyManager
    }

    private fun warnBrigadierFailure(cause: Throwable) {
        plugin.logger.warning(
            "Legacy Brigadier 注册失败，将继续使用 Bukkit 命令。原因: " +
                cause.javaClass.simpleName + ": " + cause.message,
        )
    }

    private fun warnAsynchronousCompletionFailure(cause: Throwable) {
        plugin.logger.warning(
            "异步命令补全注册失败，将继续使用同步补全。原因: " +
                cause.javaClass.simpleName + ": " + cause.message,
        )
    }

    private fun registerSuggestionProviders(commandManager: CommandManager<CommandSender>, help: MetroCommandHelp) {
        val sources = CommandSuggestionSources(plugin, help)
        for (name in sources.names) {
            commandManager.parserRegistry().registerSuggestionProvider(name) { context, _ ->
                val values = sources.values(name, context.sender())
                CompletableFuture.completedFuture(values.map { Suggestion.suggestion(it) })
            }
        }
    }

    data class Result(
        private val commandManager: CommandManager<CommandSender>?,
        private val annotationParser: AnnotationParser<CommandSender>?,
    ) {
        fun commandManager(): CommandManager<CommandSender>? = commandManager

        fun annotationParser(): AnnotationParser<CommandSender>? = annotationParser
    }

    private companion object {
        const val FALLBACK_MAJOR = 26
        const val FALLBACK_MINOR = 1
        const val FALLBACK_PATCH = 0
    }
}
