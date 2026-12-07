package dev.theycreeper.murdermystery.game;

import dev.theycreeper.murdermystery.MurderMystery;
import dev.theycreeper.murdermystery.manager.CorpseManager;
import dev.theycreeper.murdermystery.model.MurderMysteryGame;
import dev.theycreeper.murdermystery.model.MurderMysteryZone;
import dev.theycreeper.murdermystery.model.PlayerState;
import dev.theycreeper.murdermystery.model.PlayerType;
import net.md_5.bungee.api.ChatMessageType;
import net.md_5.bungee.api.chat.BaseComponent;
import org.bukkit.Bukkit;
import org.bukkit.Location;
import org.bukkit.Material;
import org.bukkit.World;
import org.bukkit.entity.ItemDisplay;
import org.bukkit.entity.Player;
import org.bukkit.event.player.PlayerInteractEvent;
import org.bukkit.inventory.ItemStack;
import org.bukkit.persistence.PersistentDataContainer;
import org.bukkit.scheduler.BukkitScheduler;
import org.bukkit.scheduler.BukkitTask;
import org.bukkit.scoreboard.Scoreboard;
import org.bukkit.scoreboard.ScoreboardManager;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;
import org.mockito.MockedStatic;

import java.util.ArrayList;
import java.util.List;
import java.util.UUID;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.ArgumentMatchers.*;
import static org.mockito.Mockito.*;

class SwordThrowRechargeTest {
    @Test
    void swordRechargeCompletesAndAllowsAnotherThrow() {
        try (Fixture f = new Fixture()) {
            f.game.handleSwordThrow(f.event);
            assertEquals(1, f.timers.size());
            f.game.handleSwordThrow(f.event);
            assertEquals(1, f.timers.size());
            verify(f.world, times(1)).spawn(any(Location.class), eq(ItemDisplay.class));

            for (int i = 0; i < 5; i++) f.timers.getFirst().run();
            verify(f.tasks.getFirst()).cancel();
            ArgumentCaptor<BaseComponent[]> messages = ArgumentCaptor.forClass(BaseComponent[].class);
            verify(f.spigot, atLeastOnce()).sendMessage(eq(ChatMessageType.ACTION_BAR), messages.capture());
            assertTrue(messages.getAllValues().stream()
                    .anyMatch(components -> BaseComponent.toPlainText(components).equals("Throw ready!")));

            f.game.handleSwordThrow(f.event);
            assertEquals(2, f.timers.size());
            verify(f.world, times(2)).spawn(any(Location.class), eq(ItemDisplay.class));
        }
    }

    @Test
    void invalidThrowsDoNotStartCooldownAndDeathCancelsPendingRecharge() {
        try (Fixture f = new Fixture()) {
            when(f.event.getItem()).thenReturn(null);
            f.game.handleSwordThrow(f.event);
            when(f.event.getItem()).thenReturn(f.item);
            when(f.item.getType()).thenReturn(Material.BOW);
            f.game.handleSwordThrow(f.event);
            f.game.getMmPlayer(f.player).setPlayerState(PlayerState.dead);
            when(f.item.getType()).thenReturn(Material.STONE_SWORD);
            f.game.handleSwordThrow(f.event);
            assertTrue(f.timers.isEmpty());

            f.game.getMmPlayer(f.player).setPlayerState(PlayerState.alive);
            f.game.handleSwordThrow(f.event);
            f.game.getMmPlayer(f.player).setPlayerState(PlayerState.dead);
            f.timers.getFirst().run();
            verify(f.tasks.getFirst()).cancel();

            f.game.getMmPlayer(f.player).setPlayerState(PlayerState.alive);
            f.game.handleSwordThrow(f.event);
            assertEquals(2, f.timers.size());
        }
    }

    @Test
    void cooldownsAreIndependentForDifferentPlayers() {
        try (Fixture f = new Fixture()) {
            Player other = f.player();
            PlayerInteractEvent otherEvent = mock(PlayerInteractEvent.class);
            when(otherEvent.getPlayer()).thenReturn(other);
            when(otherEvent.getItem()).thenReturn(f.item);
            f.game.handleSwordThrow(f.event);
            f.game.handleSwordThrow(otherEvent);
            assertEquals(2, f.timers.size());
            for (int i = 0; i < 5; i++) f.timers.getFirst().run();
            f.game.handleSwordThrow(f.event);
            f.game.handleSwordThrow(otherEvent);
            assertEquals(3, f.timers.size());
        }
    }

    @Test
    void gameEndCancelsPendingThrowRecharge() {
        try (Fixture f = new Fixture()) {
            f.game.handleSwordThrow(f.event);
            f.game.endGame();
            verify(f.tasks.getFirst()).cancel();
        }
    }

    private static class Fixture implements AutoCloseable {
        final MockedStatic<Bukkit> bukkit = mockStatic(Bukkit.class);
        final MockedStatic<MurderMystery> instance = mockStatic(MurderMystery.class);
        final World world = mock(World.class);
        final MurderMysteryZone zone = new MurderMysteryZone();
        final MurderMysteryGame game = new MurderMysteryGame(zone);
        final Player.Spigot spigot = mock(Player.Spigot.class);
        final ItemStack item = mock(ItemStack.class);
        final List<Runnable> timers = new ArrayList<>();
        final List<BukkitTask> tasks = new ArrayList<>();
        final Player player;
        final PlayerInteractEvent event = mock(PlayerInteractEvent.class);

        Fixture() {
            MurderMystery plugin = mock(MurderMystery.class);
            BukkitScheduler scheduler = mock(BukkitScheduler.class);
            instance.when(MurderMystery::getInstance).thenReturn(plugin);
            bukkit.when(Bukkit::getScheduler).thenReturn(scheduler);
            ScoreboardManager scoreboards = mock(ScoreboardManager.class);
            when(scoreboards.getNewScoreboard()).thenReturn(mock(Scoreboard.class));
            bukkit.when(Bukkit::getScoreboardManager).thenReturn(scoreboards);
            when(plugin.getCorpseManager()).thenReturn(mock(CorpseManager.class));
            when(scheduler.runTaskTimer(eq(plugin), any(Runnable.class), eq(20L), eq(20L)))
                    .thenAnswer(invocation -> {
                        timers.add(invocation.getArgument(1));
                        BukkitTask task = mock(BukkitTask.class);
                        tasks.add(task);
                        return task;
                    });
            when(scheduler.runTaskTimer(eq(plugin), any(Runnable.class), eq(0L), eq(1L)))
                    .thenReturn(mock(BukkitTask.class));
            ItemDisplay display = mock(ItemDisplay.class);
            when(display.getPersistentDataContainer()).thenReturn(mock(PersistentDataContainer.class));
            when(world.spawn(any(Location.class), eq(ItemDisplay.class))).thenReturn(display);
            when(item.getType()).thenReturn(Material.STONE_SWORD);
            when(item.clone()).thenReturn(mock(ItemStack.class));
            zone.setLobbySpawnPoint(new Location(world, 0, 0, 0));
            player = player();
            when(event.getPlayer()).thenReturn(player);
            when(event.getItem()).thenReturn(item);
        }

        Player player() {
            Player result = mock(Player.class);
            when(result.getUniqueId()).thenReturn(UUID.randomUUID());
            when(result.isOnline()).thenReturn(true);
            when(result.getWorld()).thenReturn(world);
            when(result.getEyeLocation()).thenReturn(new Location(world, 0, 0, 0));
            when(result.spigot()).thenReturn(spigot);
            game.addPlayer(result);
            game.getMmPlayer(result).setPlayerType(PlayerType.murderer);
            return result;
        }

        @Override
        public void close() {
            instance.close();
            bukkit.close();
        }
    }
}
