package dev.theycreeper.murdermystery.utils;

import com.sk89q.worldedit.EditSession;
import com.sk89q.worldedit.WorldEdit;
import com.sk89q.worldedit.WorldEditException;
import com.sk89q.worldedit.extent.clipboard.BlockArrayClipboard;
import com.sk89q.worldedit.extent.clipboard.Clipboard;
import com.sk89q.worldedit.extent.clipboard.io.ClipboardFormats;
import com.sk89q.worldedit.function.operation.ForwardExtentCopy;
import com.sk89q.worldedit.function.operation.Operations;
import com.sk89q.worldedit.math.BlockVector3;
import com.sk89q.worldedit.regions.CuboidRegion;
import com.sk89q.worldedit.regions.Region;
import com.sk89q.worldedit.session.ClipboardHolder;
import dev.theycreeper.murdermystery.MurderMystery;
import org.bukkit.Bukkit;
import org.bukkit.Location;
import org.bukkit.World;
import com.sk89q.worldedit.bukkit.BukkitAdapter;
import org.bukkit.scheduler.BukkitTask;

import java.io.ByteArrayInputStream;
import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.util.function.Consumer;

public class WorldEditHelper {
    private static final int PASTE_BATCH_SIDE = 16;
    private static PasteJob activePaste;

    public static byte[] getRegionBytes(Location corner1, Location corner2, World bukkitWorld) throws IOException {
        // Get the WorldEdit world
        com.sk89q.worldedit.world.World world = BukkitAdapter.adapt(bukkitWorld);

        // Create a region
        BlockVector3 min = BlockVector3.at(corner1.x(), corner1.y(), corner1.z());
        BlockVector3 max = BlockVector3.at(corner2.x(), corner2.y(), corner2.z());

        Region region = new CuboidRegion(world, min, max);

        BlockArrayClipboard clipboard =
                new BlockArrayClipboard(region);
        try {
            Operations.complete(new ForwardExtentCopy(world, region, clipboard, region.getMinimumPoint()));
        } catch (WorldEditException e) {
            throw new IOException("Failed to copy region into schematic", e);
        }

        try (ByteArrayOutputStream output = new ByteArrayOutputStream()) {
            try (var writer = ClipboardFormats.findByAlias("schem").getWriter(output)) {
                writer.write(clipboard);
            }
            return output.toByteArray();
        }
    }

    public static void pasteSchematic(byte[] schematicData, Location destCorner,
                                      Runnable onComplete, Consumer<Exception> onFailure) throws IOException {
        if (activePaste != null) throw new IllegalStateException("A map update is already in progress");
        World targetWorld = Bukkit.getWorld("world");
        if (targetWorld == null) throw new IllegalStateException("Destination world 'world' is not loaded");
        Clipboard clipboard;
        try (ByteArrayInputStream input = new ByteArrayInputStream(schematicData);
             var reader = ClipboardFormats.findByAlias("schem").getReader(input)) {
            clipboard = reader.read();
        }
        if (!(clipboard.getRegion() instanceof CuboidRegion region)) {
            throw new IllegalArgumentException("Schematic region must be cuboid");
        }
        PasteJob job = new PasteJob(clipboard, region, BukkitAdapter.adapt(targetWorld),
                BlockVector3.at(destCorner.x(), destCorner.y(), destCorner.z()), onComplete, onFailure);
        activePaste = job;
        try {
            job.task = Bukkit.getScheduler().runTaskTimer(MurderMystery.getInstance(), job, 1L, 1L);
        } catch (RuntimeException e) {
            activePaste = null;
            throw e;
        }
    }

    public record VerifyResult(long checked, long mismatches, BlockVector3 firstMismatch) {
        public boolean matches() {
            return mismatches == 0;
        }
    }

    /**
     * Compares the world against a schematic in time-boxed slices so the server thread is never stalled.
     */
    public static void verifySchematic(byte[] schematicData, Location destCorner,
                                       Consumer<VerifyResult> onComplete, Consumer<Exception> onFailure) throws IOException {
        World targetWorld = Bukkit.getWorld("world");
        if (targetWorld == null) throw new IllegalStateException("Destination world 'world' is not loaded");
        Clipboard clipboard;
        try (ByteArrayInputStream input = new ByteArrayInputStream(schematicData);
             var reader = ClipboardFormats.findByAlias("schem").getReader(input)) {
            clipboard = reader.read();
        }
        Region region = clipboard.getRegion();
        BlockVector3 offset = BlockVector3.at(destCorner.x(), destCorner.y(), destCorner.z())
                .subtract(clipboard.getOrigin());
        BlockVector3 min = region.getMinimumPoint();
        BlockVector3 size = region.getMaximumPoint().subtract(min).add(1, 1, 1);
        long volume = (long) size.x() * size.y() * size.z();
        var world = BukkitAdapter.adapt(targetWorld);
        new org.bukkit.scheduler.BukkitRunnable() {
            private long index;
            private long mismatches;
            private BlockVector3 first;

            @Override
            public void run() {
                try {
                    long deadline = System.nanoTime() + 20_000_000L;
                    while (index < volume) {
                        long i = index++;
                        int dx = (int) (i % size.x());
                        int dz = (int) (i / size.x() % size.z());
                        int dy = (int) (i / ((long) size.x() * size.z()));
                        BlockVector3 source = min.add(dx, dy, dz);
                        BlockVector3 target = source.add(offset);
                        if (!clipboard.getBlock(source).equals(world.getBlock(target))) {
                            if (mismatches++ == 0) first = target;
                        }
                        if ((i & 1023) == 0 && System.nanoTime() > deadline) return;
                    }
                    cancel();
                    onComplete.accept(new VerifyResult(volume, mismatches, first));
                } catch (RuntimeException e) {
                    cancel();
                    onFailure.accept(e);
                }
            }
        }.runTaskTimer(MurderMystery.getInstance(), 1L, 1L);
    }

    public static boolean isPasting() {
        return activePaste != null;
    }

    public static void cancelPaste() {
        if (activePaste != null) {
            activePaste.fail(new IllegalStateException("Server stopped during map update; the world may be partially updated"));
        }
    }

    private static final class PasteJob implements Runnable {
        private final ClipboardHolder holder;
        private final com.sk89q.worldedit.world.World world;
        private final BlockVector3 target;
        private final BlockVector3 min;
        private final BlockVector3 max;
        private final Runnable onComplete;
        private final Consumer<Exception> onFailure;
        private long x, y, z;
        private BukkitTask task;

        private PasteJob(Clipboard clipboard, Region region, com.sk89q.worldedit.world.World world,
                         BlockVector3 target, Runnable onComplete, Consumer<Exception> onFailure) {
            this.holder = new ClipboardHolder(clipboard);
            this.world = world;
            this.target = target;
            this.min = region.getMinimumPoint();
            this.max = region.getMaximumPoint();
            this.x = min.x();
            this.y = min.y();
            this.z = min.z();
            this.onComplete = onComplete;
            this.onFailure = onFailure;
        }

        @Override
        public void run() {
            int endX = (int) Math.min(x + PASTE_BATCH_SIDE - 1, max.x());
            int endY = (int) Math.min(y + PASTE_BATCH_SIDE - 1, max.y());
            int endZ = (int) Math.min(z + PASTE_BATCH_SIDE - 1, max.z());
            Region batch = new CuboidRegion(BlockVector3.at((int) x, (int) y, (int) z),
                    BlockVector3.at(endX, endY, endZ));
            try (EditSession session = WorldEdit.getInstance().newEditSession(world)) {
                Operations.complete(holder.createPaste(session).copyRegion(batch).to(target)
                        .ignoreAirBlocks(false).build());
            } catch (WorldEditException | RuntimeException e) {
                fail(new IllegalStateException("Map update failed; the world may be partially updated", e));
                return;
            }
            x = (long) endX + 1;
            if (x > max.x()) {
                x = min.x();
                z = (long) endZ + 1;
                if (z > max.z()) {
                    z = min.z();
                    y = (long) endY + 1;
                    if (y > max.y()) {
                        task.cancel();
                        activePaste = null;
                        onComplete.run();
                    }
                }
            }
        }

        private void fail(Exception error) {
            task.cancel();
            activePaste = null;
            onFailure.accept(error);
        }
    }
}
