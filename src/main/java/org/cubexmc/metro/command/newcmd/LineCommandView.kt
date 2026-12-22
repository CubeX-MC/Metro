package org.cubexmc.metro.command.newcmd

import net.md_5.bungee.api.chat.ClickEvent
import net.md_5.bungee.api.chat.HoverEvent
import net.md_5.bungee.api.chat.TextComponent
import net.md_5.bungee.api.chat.hover.content.Text
import org.bukkit.Bukkit
import org.bukkit.command.CommandSender
import org.bukkit.entity.Player
import org.cubexmc.metro.Metro
import org.cubexmc.metro.manager.LanguageManager
import org.cubexmc.metro.manager.RailProtectionManager
import org.cubexmc.metro.manager.StopManager
import org.cubexmc.metro.model.Line
import org.cubexmc.metro.model.PriceRule
import org.cubexmc.metro.model.Stop
import org.cubexmc.metro.service.CommandDisplayService
import java.time.Instant
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import java.util.UUID
import kotlin.math.roundToInt

/**
 * Rendering helper for line commands.
 */
internal class LineCommandView(
    private val plugin: Metro,
    private val stopManager: StopManager,
    private val guard: CommandGuard,
    private val displayService: CommandDisplayService,
) {


    fun listLines(sender: CommandSender, lines: List<Line>, page: Int?) {
        if (lines.isEmpty()) {
            sender.sendMessage(plugin.languageManager.getMessage("line.list_empty"))
            return
        }

        val linePage = displayService.paginate(lines, page)
        sender.sendMessage(
            displayService.pageHeader(plugin.languageManager.getMessage("line.list_header"), linePage),
        )
        for (line in linePage.items()) {
            val args = LanguageManager.args()
            LanguageManager.put(args, "line_name", line.name)
            LanguageManager.put(args, "line_id", line.id)
            sender.sendMessage(plugin.languageManager.getMessage("line.list_item_format", args))
        }
    }

    fun sendStops(sender: CommandSender, line: Line, page: Int?) {
        val stopIds = line.orderedStopIds
        if (stopIds.isEmpty()) {
            sender.sendMessage(
                plugin.languageManager.getMessage(
                    "line.stops_list_empty",
                    LanguageManager.put(LanguageManager.args(), "line_name", line.name),
                ),
            )
            return
        }

        val stopPage = displayService.paginate(stopIds, page)
        sender.sendMessage(
            displayService.pageHeader(plugin.languageManager.getMessage("line.stops_list_header"), stopPage),
        )
        val startIndex = (stopPage.page() - 1) * stopPage.pageSize()
        val items = stopPage.items()
        for (index in items.indices) {
            val displayIndex = startIndex + index + 1
            val stopId = items[index]
            val stop = stopManager.getStop(stopId)
            if (stop == null) {
                val args = LanguageManager.args()
                LanguageManager.put(args, "index", displayIndex.toString())
                LanguageManager.put(args, "stop_id", stopId)
                sender.sendMessage(plugin.languageManager.getMessage("line.stops_list_invalid_stop", args))
                continue
            }

            val row =
                TextComponent(
                    plugin.languageManager.getMessage(
                        "line.stops_list_prefix",
                        LanguageManager.put(LanguageManager.args(), "index", displayIndex.toString()),
                    ),
                )
            row.addExtra(createTeleportComponent(stop))

            val status =
                when (displayIndex) {
                    1 -> plugin.languageManager.getMessage("line.stops_status_start")
                    stopIds.size -> plugin.languageManager.getMessage("line.stops_status_end")
                    else -> ""
                }
            val suffixArgs = LanguageManager.args()
            LanguageManager.put(suffixArgs, "stop_id", stopId)
            LanguageManager.put(suffixArgs, "status", status)
            row.addExtra(TextComponent(plugin.languageManager.getMessage("line.stops_list_suffix", suffixArgs)))
            sender.spigot().sendMessage(row)
        }
    }

    fun sendPortals(sender: CommandSender, line: Line, page: Int?) {
        val portalIds = line.portalIds
        if (portalIds.isEmpty()) {
            sender.sendMessage(
                plugin.languageManager.getMessage(
                    "line.portals_list_empty",
                    LanguageManager.put(LanguageManager.args(), "line_name", line.name),
                ),
            )
            return
        }

        val portalPage = displayService.paginate(portalIds, page)
        sender.sendMessage(
            displayService.pageHeader(plugin.languageManager.getMessage("line.portals_list_header"), portalPage),
        )
        for (portalId in portalPage.items()) {
            val portal = plugin.portalManager?.getPortal(portalId)
            if (portal == null) {
                sender.sendMessage(
                    plugin.languageManager.getMessage(
                        "line.portals_list_invalid_portal",
                        LanguageManager.put(LanguageManager.args(), "portal_id", portalId),
                    ),
                )
                continue
            }
            val args = LanguageManager.args()
            LanguageManager.put(args, "portal_id", portal.id)
            LanguageManager.put(args, "world", portal.worldName)
            LanguageManager.put(args, "x", portal.x.toString())
            LanguageManager.put(args, "y", portal.y.toString())
            LanguageManager.put(args, "z", portal.z.toString())
            sender.sendMessage(plugin.languageManager.getMessage("line.portals_list_item", args))
        }
    }

    fun sendInfo(sender: CommandSender, line: Line) {
        val lang = plugin.languageManager
        sender.sendMessage(
            lang.getMessage("line.info_header", LanguageManager.put(LanguageManager.args(), "line_name", line.name)),
        )
        sender.sendMessage(
            lang.getMessage("line.info_id", LanguageManager.put(LanguageManager.args(), "line_id", line.id)),
        )
        sender.sendMessage(
            lang.getMessage("line.info_name", LanguageManager.put(LanguageManager.args(), "line_name", line.name)),
        )
        sender.sendMessage(
            lang.getMessage("line.info_color", LanguageManager.put(LanguageManager.args(), "color", line.color)),
        )
        val terminusName =
            if (line.terminusName.isBlank()) lang.getMessage("line.info_default") else line.terminusName
        sender.sendMessage(
            lang.getMessage(
                "line.info_terminus",
                LanguageManager.put(LanguageManager.args(), "terminus_name", terminusName),
            ),
        )
        sender.sendMessage(
            lang.getMessage(
                "line.info_max_speed",
                LanguageManager.put(LanguageManager.args(), "max_speed", line.getMaxSpeed().toString()),
            ),
        )
        sender.sendMessage(
            lang.getMessage(
                "line.info_owner",
                LanguageManager.put(LanguageManager.args(), "owner", guard.formatOwner(line.owner)),
            ),
        )
        sender.sendMessage(
            lang.getMessage(
                "line.info_admins",
                LanguageManager.put(LanguageManager.args(), "admins", guard.formatAdmins(line.admins)),
            ),
        )

        val stopIds = line.orderedStopIds
        if (stopIds.isEmpty()) {
            sender.sendMessage(lang.getMessage("line.info_no_stops"))
            return
        }

        sender.sendMessage(lang.getMessage("line.info_stops_header"))
        for (index in stopIds.indices) {
            val stopId = stopIds[index]
            val stop = stopManager.getStop(stopId)
            val args = LanguageManager.args()
            LanguageManager.put(args, "index", (index + 1).toString())
            LanguageManager.put(args, "stop_id", stopId)
            if (stop == null) {
                sender.sendMessage(lang.getMessage("line.info_stops_item_invalid", args))
                continue
            }
            LanguageManager.put(args, "stop_name", stop.name)
            sender.sendMessage(lang.getMessage("line.info_stops_item", args))
        }
    }

    fun sendRouteInfo(sender: CommandSender, line: Line) {
        val recorder = plugin.routeRecorder
        sender.sendMessage(msg("line.routeinfo_header", "line_name", line.name, "line_id", line.id))
        sender.sendMessage(msg("line.routeinfo_saved_points", "point_count", line.routePoints.size))
        sender.sendMessage(msg("line.routeinfo_last_recorded_at", "time", formatRouteRecordedAt(line)))
        sender.sendMessage(msg("line.routeinfo_last_recorded_by", "player", formatUuidAsPlayer(line.routeRecordedBy)))
        sender.sendMessage(msg("line.routeinfo_last_cart", "cart_id", formatUuid(line.routeRecordedCartId)))
        sendProtectionStatus(sender, line)
        if (recorder.isRecording(line.id)) {
            val cartId = recorder.getRecordingCartId(line.id)
            sender.sendMessage(msg("line.routeinfo_recording", "state", msg("line.routeinfo_recording_active")))
            sender.sendMessage(
                msg("line.routeinfo_recording_by", "player", formatUuidAsPlayer(recorder.getRecordingPlayerId(line.id))),
            )
            sender.sendMessage(
                msg("line.routeinfo_buffered_points", "point_count", recorder.getActivePointCount(line.id)),
            )
            sender.sendMessage(
                msg("line.routeinfo_bound_cart", "cart_id", cartId?.toString() ?: msg("line.routeinfo_waiting_cart")),
            )
        } else {
            sender.sendMessage(msg("line.routeinfo_recording", "state", msg("line.routeinfo_recording_inactive")))
        }
    }

    fun sendProtectionStatus(sender: CommandSender, line: Line) {
        val protectionManager = plugin.railProtectionManager
        val protectedBlocks = protectionManager?.getProtectedBlockCount(line.id) ?: 0
        val stats =
            protectionManager?.getProtectionIndexStats(line.id)
                ?: RailProtectionManager.ProtectionIndexStats.empty()
        val stateKey = if (line.isRailProtected) "line.protect_state_enabled" else "line.protect_state_disabled"
        sender.sendMessage(msg("line.protect_status", "state", msg(stateKey)))
        sender.sendMessage(msg("line.protect_blocks", "count", protectedBlocks))
        if (line.isRailProtected) {
            sender.sendMessage(
                msg("line.protect_index_samples", "sampled", stats.sampledPoints(), "skipped", stats.skippedTotal()),
            )
            if (stats.skippedWorldMismatch() > 0) {
                sender.sendMessage(msg("line.protect_skipped_world_mismatch", "count", stats.skippedWorldMismatch()))
            }
            if (stats.skippedMissingWorld() > 0) {
                sender.sendMessage(msg("line.protect_skipped_missing_world", "count", stats.skippedMissingWorld()))
            }
            if (stats.skippedNoRail() > 0) {
                sender.sendMessage(msg("line.protect_skipped_no_rail", "count", stats.skippedNoRail()))
            }
        }
        if (line.isRailProtected && protectedBlocks == 0) {
            sender.sendMessage(msg("line.protect_no_blocks"))
        }
    }

    fun msg(key: String, vararg replacements: Any?): String {
        if (replacements.isEmpty()) {
            return plugin.languageManager.getMessage(key)
        }
        val args = LanguageManager.args()
        var index = 0
        while (index < replacements.size - 1) {
            LanguageManager.put(args, replacements[index].toString(), replacements[index + 1])
            index += 2
        }
        return plugin.languageManager.getMessage(key, args)
    }

    private fun formatRouteRecordedAt(line: Line): String {
        val recordedAt = line.routeRecordedAtEpochMillis ?: return msg("line.routeinfo_never_recorded")
        return ROUTE_TIME_FORMATTER.format(Instant.ofEpochMilli(recordedAt))
    }

    private fun formatUuidAsPlayer(playerId: UUID?): String {
        if (playerId == null) {
            return msg("line.routeinfo_unknown")
        }
        val name = Bukkit.getOfflinePlayer(playerId).name
        return if (name.isNullOrBlank()) playerId.toString() else name
    }

    private fun formatUuid(value: UUID?): String = value?.toString() ?: msg("line.routeinfo_unknown")

    private fun createTeleportComponent(stop: Stop): TextComponent {
        val stopComponent = TextComponent(stop.name)
        if (stop.stopPointLocation != null) {
            stopComponent.clickEvent = ClickEvent(ClickEvent.Action.RUN_COMMAND, "/metro stop tp " + stop.id)
            val hoverText =
                plugin.languageManager.getMessage(
                    "command.teleport_to",
                    LanguageManager.put(LanguageManager.args(), "stop_name", stop.name),
                )
            stopComponent.hoverEvent = HoverEvent(HoverEvent.Action.SHOW_TEXT, Text(hoverText))
        }
        return stopComponent
    }

    fun sendPriceInfo(sender: CommandSender, line: Line) {
        val lang = plugin.languageManager
        sender.sendMessage(
            lang.getMessage(
                "line.priceinfo_header",
                LanguageManager.put(LanguageManager.args(), "line_name", line.name),
            ),
        )

        val rule = line.priceRule
        if (rule == null) {
            sender.sendMessage(
                lang.getMessage(
                    "line.priceinfo_mode",
                    LanguageManager.put(LanguageManager.args(), "mode", lang.getMessage("line.priceinfo_mode_flat")),
                ),
            )
            sender.sendMessage(
                lang.getMessage(
                    "line.priceinfo_base",
                    LanguageManager.put(LanguageManager.args(), "base", line.ticketPrice.toString()),
                ),
            )
            return
        }

        sender.sendMessage(
            lang.getMessage(
                "line.priceinfo_mode",
                LanguageManager.put(LanguageManager.args(), "mode", rule.getMode().name),
            ),
        )
        sender.sendMessage(
            lang.getMessage(
                "line.priceinfo_base",
                LanguageManager.put(LanguageManager.args(), "base", rule.getBasePrice().toString()),
            ),
        )

        if (rule.getMode() == PriceRule.PricingMode.DISTANCE) {
            sender.sendMessage(
                lang.getMessage(
                    "line.priceinfo_per_block",
                    LanguageManager.put(LanguageManager.args(), "per_block", rule.getPerBlockRate().toString()),
                ),
            )
        } else if (rule.getMode() == PriceRule.PricingMode.INTERVAL) {
            sender.sendMessage(
                lang.getMessage(
                    "line.priceinfo_per_interval",
                    LanguageManager.put(LanguageManager.args(), "per_interval", rule.getPerIntervalRate().toString()),
                ),
            )
        }

        if (rule.getMaxPrice() > 0.0) {
            sender.sendMessage(
                lang.getMessage(
                    "line.priceinfo_max",
                    LanguageManager.put(LanguageManager.args(), "max", rule.getMaxPrice().toString()),
                ),
            )
        }

        sendDiscountInfo(sender, rule)
    }

    private fun sendDiscountInfo(sender: CommandSender, rule: PriceRule) {
        val lang = plugin.languageManager
        val discounts = rule.getTimeDiscounts()
        if (discounts.isEmpty()) {
            return
        }

        sender.sendMessage(lang.getMessage("line.priceinfo_discounts"))
        for (discount in discounts) {
            val percent = ((1.0 - discount.getDiscountMultiplier()) * PERCENT_SCALE).roundToInt()
            val args = LanguageManager.args()
            LanguageManager.put(args, "start_time", formatTicksToTime(discount.getStartTick()))
            LanguageManager.put(args, "end_time", formatTicksToTime(discount.getEndTick()))
            LanguageManager.put(args, "percent", percent.toString())
            sender.sendMessage(lang.getMessage("line.priceinfo_discount_item", args))
        }

        // Discounts follow the world time where the rider stands; the console stands nowhere.
        val world = (sender as? Player)?.world ?: return
        val activeMultiplier = rule.getActiveDiscountMultiplier(world.time)
        if (activeMultiplier < 1.0) {
            val activePercent = ((1.0 - activeMultiplier) * PERCENT_SCALE).roundToInt()
            sender.sendMessage(
                lang.getMessage(
                    "line.priceinfo_active_discount",
                    LanguageManager.put(LanguageManager.args(), "percent", activePercent.toString()),
                ),
            )
        }
    }

    private fun formatTicksToTime(ticks: Int): String {
        val totalMinutes = ((ticks / TICKS_PER_DAY) * HOURS_PER_DAY * MINUTES_PER_HOUR).roundToInt()
        val hours = (totalMinutes / MINUTES_PER_HOUR) % HOURS_PER_DAY
        val minutes = totalMinutes % MINUTES_PER_HOUR
        return String.format("%02d:%02d", hours, minutes)
    }

    private companion object {
        val ROUTE_TIME_FORMATTER: DateTimeFormatter =
            DateTimeFormatter.ofPattern("yyyy-MM-dd HH:mm:ss z").withZone(ZoneId.systemDefault())

        const val PERCENT_SCALE = 100
        const val TICKS_PER_DAY = 24000.0
        const val HOURS_PER_DAY = 24
        const val MINUTES_PER_HOUR = 60

    }
}
