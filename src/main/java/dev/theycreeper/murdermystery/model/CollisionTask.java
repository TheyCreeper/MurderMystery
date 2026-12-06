package dev.theycreeper.murdermystery.model;

import dev.theycreeper.murdermystery.MurderMystery;
import dev.theycreeper.murdermystery.utils.MethodHelper;
import org.bukkit.Bukkit;
import org.bukkit.World;
import org.bukkit.block.Block;
import org.bukkit.entity.Entity;
import org.bukkit.entity.ItemDisplay;
import org.bukkit.entity.Player;
import org.bukkit.persistence.PersistentDataType;
import org.bukkit.plugin.java.JavaPlugin;
import org.bukkit.scheduler.BukkitRunnable;
import org.bukkit.util.BoundingBox;
import org.bukkit.util.VoxelShape;

import java.util.UUID;

public class CollisionTask extends BukkitRunnable {

    public CollisionTask(JavaPlugin plugin, long tickInterval) {
        // Automatically schedules the repeating task upon instantiation
        this.runTaskTimer(plugin, 0L, tickInterval);
    }

    @Override
    public void run() {
        for (World world : Bukkit.getWorlds()) {
            for (Entity entity : world.getEntities()) {
                if (!(entity instanceof ItemDisplay display)) {
                    continue;
                }

                BoundingBox displayBox = display.getBoundingBox();
                boolean detectiveBow = display.getPersistentDataContainer()
                        .has(MurderMystery.DETECTIVE_BOW_KEY, PersistentDataType.BYTE);
                if (!detectiveBow && collidesWithBlock(display, displayBox)) {
                    display.remove();
                    continue;
                }

                for (Entity nearby : display.getNearbyEntities(1.0, 1.0, 1.0)) {
                    if (nearby instanceof Player player) {
                        if (detectiveBow && !player.getBoundingBox().expand(0.1)
                                .contains(display.getLocation().toVector())) {
                            continue;
                        }
                        UUID creator = MethodHelper.getDisplayCreator(display);
                        if (player.getUniqueId().equals(creator)) {
                            continue;
                        }
                        ItemDisplayCollideEvent event = new ItemDisplayCollideEvent(player, display);
                        Bukkit.getPluginManager().callEvent(event);
                        if (!event.isCancelled()) {
                            display.remove();
                        } else if (detectiveBow) {
                            continue;
                        }
                    } else {
                        if (detectiveBow) continue;
                        display.remove();
                    }
                    break;
                }
            }
        }
    }

    private boolean collidesWithBlock(ItemDisplay display, BoundingBox displayBox) {
        World world = display.getWorld();
        for (int x = (int) Math.floor(displayBox.getMinX()); x <= (int) Math.floor(displayBox.getMaxX()); x++) {
            for (int y = (int) Math.floor(displayBox.getMinY()); y <= (int) Math.floor(displayBox.getMaxY()); y++) {
                for (int z = (int) Math.floor(displayBox.getMinZ()); z <= (int) Math.floor(displayBox.getMaxZ()); z++) {
                    Block block = world.getBlockAt(x, y, z);
                    VoxelShape collisionShape = block.getCollisionShape();
                    for (BoundingBox shapeBox : collisionShape.getBoundingBoxes()) {
                        if (displayBox.overlaps(shapeBox.clone().shift(x, y, z))) {
                            return true;
                        }
                    }
                }
            }
        }
        return false;
    }
}
