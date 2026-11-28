package dev.theycreeper.murdermystery.model;

import dev.theycreeper.murdermystery.MurderMystery;
import org.bukkit.Bukkit;
import org.bukkit.Location;
import org.bukkit.NamespacedKey;
import org.bukkit.World;
import org.bukkit.block.Block;
import org.bukkit.entity.Entity;
import org.bukkit.entity.ItemDisplay;
import org.bukkit.entity.Player;
import org.bukkit.persistence.PersistentDataContainer;
import org.bukkit.persistence.PersistentDataType;
import org.bukkit.plugin.PluginManager;
import org.bukkit.plugin.java.JavaPlugin;
import org.bukkit.scheduler.BukkitScheduler;
import org.bukkit.scheduler.BukkitTask;
import org.bukkit.util.BoundingBox;
import org.bukkit.util.VoxelShape;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;
import org.mockito.MockedStatic;

import java.util.List;
import java.util.UUID;

import static org.junit.jupiter.api.Assertions.assertSame;
import static org.mockito.ArgumentMatchers.*;
import static org.mockito.Mockito.*;

class CollisionTaskTest {
    @Test
    void ignoresCreatorAndStillChecksOtherPlayers() {
        try (Fixture f = new Fixture()) {
            UUID creatorId = UUID.randomUUID();
            Player creator = f.player(creatorId);
            Player other = f.player(UUID.randomUUID());
            when(f.data.has(MurderMystery.CREATOR_KEY, PersistentDataType.STRING)).thenReturn(true);
            when(f.data.get(MurderMystery.CREATOR_KEY, PersistentDataType.STRING)).thenReturn(creatorId.toString());

            when(f.display.getNearbyEntities(1.0, 1.0, 1.0)).thenReturn(List.of(creator));
            f.task.run();
            verify(f.manager, never()).callEvent(any());
            verify(f.display, never()).remove();

            when(f.display.getNearbyEntities(1.0, 1.0, 1.0)).thenReturn(List.of(creator, other));
            f.task.run();
            ArgumentCaptor<ItemDisplayCollideEvent> event = ArgumentCaptor.forClass(ItemDisplayCollideEvent.class);
            verify(f.manager).callEvent(event.capture());
            assertSame(other, event.getValue().getPlayer());
            verify(f.display).remove();
        }
    }

    @Test
    void displayWithoutCreatorStillCollidesWithPlayer() {
        try (Fixture f = new Fixture()) {
            Player player = f.player(UUID.randomUUID());
            when(f.display.getNearbyEntities(1.0, 1.0, 1.0)).thenReturn(List.of(player));

            f.task.run();

            ArgumentCaptor<ItemDisplayCollideEvent> event = ArgumentCaptor.forClass(ItemDisplayCollideEvent.class);
            verify(f.manager).callEvent(event.capture());
            assertSame(player, event.getValue().getPlayer());
            verify(f.display).remove();
        }
    }

    @Test
    void droppedBowIgnoresBlocksEntitiesAndRejectedPlayersButAllowsAnotherPlayer() {
        try (Fixture f = new Fixture()) {
            when(f.data.has(MurderMystery.DETECTIVE_BOW_KEY, PersistentDataType.BYTE)).thenReturn(true);
            when(f.display.getLocation()).thenReturn(new Location(f.world, 0, 0, 0));
            Entity corpse = mock(Entity.class);
            Player rejected = f.player(UUID.randomUUID());
            Player accepted = f.player(UUID.randomUUID());
            when(rejected.getBoundingBox()).thenReturn(new BoundingBox(-0.5, -0.5, -0.5, 0.5, 1, 0.5));
            when(accepted.getBoundingBox()).thenReturn(new BoundingBox(-0.5, -0.5, -0.5, 0.5, 1, 0.5));
            when(f.display.getNearbyEntities(1.0, 1.0, 1.0)).thenReturn(List.of(corpse, rejected, accepted));
            doAnswer(invocation -> {
                ItemDisplayCollideEvent event = invocation.getArgument(0);
                if (event.getPlayer() == rejected) event.setCancelled(true);
                return null;
            }).when(f.manager).callEvent(any(ItemDisplayCollideEvent.class));

            f.task.run();

            verify(f.world, never()).getBlockAt(anyInt(), anyInt(), anyInt());
            ArgumentCaptor<ItemDisplayCollideEvent> events = ArgumentCaptor.forClass(ItemDisplayCollideEvent.class);
            verify(f.manager, times(2)).callEvent(events.capture());
            assertSame(accepted, events.getAllValues().getLast().getPlayer());
            verify(f.display).remove();
        }
    }

    private static class Fixture implements AutoCloseable {
        final MockedStatic<Bukkit> bukkit = mockStatic(Bukkit.class);
        final NamespacedKey originalKey = MurderMystery.CREATOR_KEY;
        final NamespacedKey originalBowKey = MurderMystery.DETECTIVE_BOW_KEY;
        final World world = mock(World.class);
        final ItemDisplay display = mock(ItemDisplay.class);
        final PersistentDataContainer data = mock(PersistentDataContainer.class);
        final PluginManager manager = mock(PluginManager.class);
        final CollisionTask task;

        Fixture() {
            MurderMystery.CREATOR_KEY = NamespacedKey.minecraft("item_display_creator");
            MurderMystery.DETECTIVE_BOW_KEY = NamespacedKey.minecraft("detective_bow");
            BukkitScheduler scheduler = mock(BukkitScheduler.class);
            bukkit.when(Bukkit::getScheduler).thenReturn(scheduler);
            bukkit.when(Bukkit::getPluginManager).thenReturn(manager);
            bukkit.when(Bukkit::getWorlds).thenReturn(List.of(world));
            when(scheduler.runTaskTimer(any(JavaPlugin.class), any(Runnable.class), eq(0L), eq(1L)))
                    .thenReturn(mock(BukkitTask.class));
            when(world.getEntities()).thenReturn(List.of(display));
            when(display.getWorld()).thenReturn(world);
            when(display.getBoundingBox()).thenReturn(new BoundingBox(0, 0, 0, 0.1, 0.1, 0.1));
            when(display.getPersistentDataContainer()).thenReturn(data);
            Block block = mock(Block.class);
            VoxelShape shape = mock(VoxelShape.class);
            when(world.getBlockAt(anyInt(), anyInt(), anyInt())).thenReturn(block);
            when(block.getCollisionShape()).thenReturn(shape);
            when(shape.getBoundingBoxes()).thenReturn(List.of());
            task = new CollisionTask(mock(JavaPlugin.class), 1L);
        }

        Player player(UUID id) {
            Player player = mock(Player.class);
            when(player.getUniqueId()).thenReturn(id);
            return player;
        }

        @Override
        public void close() {
            MurderMystery.CREATOR_KEY = originalKey;
            MurderMystery.DETECTIVE_BOW_KEY = originalBowKey;
            bukkit.close();
        }
    }
}
