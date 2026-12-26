package io.github.badgersmc.advancements.infrastructure.listeners

import io.github.badgersmc.advancements.application.actions.GrantProgress
import io.github.badgersmc.advancements.application.ports.AdvancementRegistry
import io.github.badgersmc.advancements.domain.RequirementType
import io.github.badgersmc.advancements.infrastructure.plugins.LumaGuildsHook
import net.badgersmc.nexus.annotations.Component
import net.badgersmc.nexus.annotations.PostConstruct
import org.bukkit.Bukkit
import org.bukkit.entity.Player
import org.bukkit.event.EventHandler
import org.bukkit.event.Listener
import org.bukkit.plugin.java.JavaPlugin
import java.util.UUID

/**
 * Grants GUILD_REGION_PURCHASED to a guild's online members when the guild acquires an
 * EnthusiaMarket stall (buyout or auction win).
 *
 * The stall event names only the stall, so the owning guild is found through Market's
 * read-only GuildStallReadApi.
 */
@Component
class GuildStallPurchaseListener(
    private val plugin: JavaPlugin,
    private val registry: AdvancementRegistry,
    private val guildHook: LumaGuildsHook
) : Listener {

    @PostConstruct
    fun initialize() {
        if (!guildHook.isAvailable()) {
            plugin.logger.info("LumaGuilds not available, stall purchase listener disabled")
            return
        }
        try {
            Class.forName("net.badgersmc.em.events.StallStateChangedEvent")
            Class.forName("net.enthusia.market.api.guild.GuildStallReadApi")
            Bukkit.getPluginManager().registerEvents(StallHandler(), plugin)
            plugin.logger.info("EnthusiaMarket stall purchase listener enabled")
        } catch (e: ClassNotFoundException) {
            plugin.logger.info("EnthusiaMarket not available, stall purchase listener disabled")
        }
    }

    private inner class StallHandler : Listener {
        @EventHandler
        fun onStallStateChanged(event: net.badgersmc.em.events.StallStateChangedEvent) {
            if (!isAcquisition(event.previous.name, event.current.name)) return
            val api = Bukkit.getServicesManager()
                .load(net.enthusia.market.api.guild.GuildStallReadApi::class.java) ?: return
            if (api.apiVersion() != net.enthusia.market.api.guild.GuildStallReadApi.API_VERSION) return
            grantOwningGuild(event.stallId, Bukkit.getOnlinePlayers(), guildHook::getPlayerGuildId) { guildId, viewer ->
                api.guildStalls(guildId, viewer).thenApply { stalls -> stalls.map { it.id() } }
            }
        }
    }

    internal fun grantOwningGuild(
        stallId: String,
        online: Collection<Player>,
        guildOf: (UUID) -> UUID?,
        stallIds: (UUID, UUID) -> java.util.concurrent.CompletionStage<List<String>>,
    ) {
        val guilds = online
            .mapNotNull { player -> guildOf(player.uniqueId)?.let { it to player } }
            .groupBy({ it.first }, { it.second })
        for ((guildId, members) in guilds) {
            // Market completes this on the server thread.
            stallIds(guildId, members.first().uniqueId).whenComplete { owned, error ->
                if (error != null) {
                    plugin.logger.warning("Could not read stalls for guild $guildId: ${error.message}")
                } else if (stallId in owned) {
                    members.filter { it.isOnline }.forEach {
                        GrantProgress.execute(registry, RequirementType.GUILD_REGION_PURCHASED, null, it)
                    }
                }
            }
        }
    }

    internal companion object {
        private val FOR_SALE = setOf("UNOWNED", "AUCTIONING", "RE_AUCTIONING", "EMERGENCY_AUCTIONING")

        /** Rent recovery (GRACE) and owner changes on an owned stall are not guild purchases. */
        fun isAcquisition(previous: String, current: String): Boolean =
            current == "OWNED" && previous in FOR_SALE
    }
}
