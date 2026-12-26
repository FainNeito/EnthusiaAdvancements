package io.github.badgersmc.advancements.infrastructure.listeners

import com.fren_gor.ultimateAdvancementAPI.advancement.Advancement
import io.github.badgersmc.advancements.application.ports.AdvancementRegistry
import io.github.badgersmc.advancements.domain.RequirementType
import io.mockk.every
import io.mockk.mockk
import io.mockk.verify
import org.bukkit.entity.Player
import java.util.UUID
import java.util.concurrent.CompletableFuture
import kotlin.test.Test
import kotlin.test.assertFalse
import kotlin.test.assertTrue

class GuildStallPurchaseListenerTest {
    private val registry = mockk<AdvancementRegistry>()
    private val guilds = mutableMapOf<UUID, UUID?>()
    private val advancement = mockk<Advancement>(relaxed = true)
    private val listener = GuildStallPurchaseListener(mockk(relaxed = true), registry, mockk())

    private fun member(guild: UUID?): Player {
        val id = UUID.randomUUID()
        val player = mockk<Player>(relaxed = true)
        every { player.uniqueId } returns id
        every { player.isOnline } returns true
        guilds[id] = guild
        return player
    }

    @Test
    fun `grants only the online members of the guild that owns the stall`() {
        val buyers = UUID.randomUUID()
        val others = UUID.randomUUID()
        val first = member(buyers)
        val second = member(buyers)
        val outsider = member(others)
        val guildless = member(null)
        every { registry.findByRequirement(RequirementType.GUILD_REGION_PURCHASED, null) } returns
            listOf("guilds" to "prime_real_estate")
        every { registry.getAdvancement("guilds", "prime_real_estate") } returns advancement
        every { advancement.isGranted(any<Player>()) } returns true

        listener.grantOwningGuild("stall-7", listOf(first, second, outsider, guildless), guilds::get) { guildId, _ ->
            CompletableFuture.completedFuture(if (guildId == buyers) listOf("stall-7") else listOf("stall-1"))
        }

        verify(exactly = 1) { advancement.incrementProgression(first) }
        verify(exactly = 1) { advancement.incrementProgression(second) }
        verify(exactly = 0) { advancement.incrementProgression(outsider) }
        verify(exactly = 0) { advancement.incrementProgression(guildless) }
    }

    @Test
    fun `counts purchases and auction wins but not rent recovery or owned transfers`() {
        assertTrue(GuildStallPurchaseListener.isAcquisition("UNOWNED", "OWNED"))
        assertTrue(GuildStallPurchaseListener.isAcquisition("AUCTIONING", "OWNED"))
        assertFalse(GuildStallPurchaseListener.isAcquisition("GRACE", "OWNED"))
        assertFalse(GuildStallPurchaseListener.isAcquisition("OWNED", "OWNED"))
        assertFalse(GuildStallPurchaseListener.isAcquisition("OWNED", "UNOWNED"))
    }
}
