package dev.theycreeper.murdermystery.utils;

import com.sk89q.worldedit.EditSession;
import com.sk89q.worldedit.WorldEdit;
import com.sk89q.worldedit.WorldEditException;
import com.sk89q.worldedit.bukkit.BukkitAdapter;
import com.sk89q.worldedit.extent.clipboard.BlockArrayClipboard;
import com.sk89q.worldedit.extent.clipboard.Clipboard;
import com.sk89q.worldedit.extent.clipboard.io.ClipboardFormat;
import com.sk89q.worldedit.extent.clipboard.io.ClipboardFormats;
import com.sk89q.worldedit.extent.clipboard.io.ClipboardReader;
import com.sk89q.worldedit.extent.clipboard.io.ClipboardWriter;
import com.sk89q.worldedit.function.operation.Operation;
import com.sk89q.worldedit.function.operation.Operations;
import com.sk89q.worldedit.math.BlockVector3;
import com.sk89q.worldedit.regions.CuboidRegion;
import com.sk89q.worldedit.regions.Region;
import com.sk89q.worldedit.session.ClipboardHolder;
import com.sk89q.worldedit.session.PasteBuilder;
import com.sk89q.worldedit.world.block.BaseBlock;
import dev.theycreeper.murdermystery.MurderMystery;
import org.bukkit.Bukkit;
import org.bukkit.Location;
import org.bukkit.World;
import org.bukkit.scheduler.BukkitScheduler;
import org.bukkit.scheduler.BukkitTask;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;
import org.mockito.MockedConstruction;
import org.mockito.MockedStatic;

import java.util.HashSet;
import java.util.Set;
import java.util.concurrent.atomic.AtomicBoolean;
import java.util.concurrent.atomic.AtomicReference;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.*;

class WorldEditHelperTest {
    @Test
    void missingDestinationWorldIsReportedBeforeScheduling() {
        try (MockedStatic<Bukkit> bukkit = mockStatic(Bukkit.class)) {
            bukkit.when(() -> Bukkit.getWorld("world")).thenReturn(null);
            IllegalStateException error = assertThrows(IllegalStateException.class, () ->
                    WorldEditHelper.pasteSchematic(new byte[]{1}, new Location(null, 0, 0, 0),
                            () -> {}, failure -> {}));
            assertTrue(error.getMessage().contains("not loaded"));
            assertFalse(WorldEditHelper.isPasting());
        }
    }

    @Test
    void copiesWorldBlocksBeforeWritingClipboard() throws Exception {
        World bukkitWorld = mock(World.class);
        com.sk89q.worldedit.world.World world = mock(com.sk89q.worldedit.world.World.class);
        BaseBlock firstBlock = mock(BaseBlock.class);
        BaseBlock secondBlock = mock(BaseBlock.class);
        BlockVector3 first = BlockVector3.at(1, 2, 3);
        BlockVector3 second = BlockVector3.at(2, 2, 3);
        when(world.getMinY()).thenReturn(-64);
        when(world.getMaxY()).thenReturn(320);
        when(world.getFullBlock(any())).thenAnswer(invocation -> {
            BlockVector3 position = invocation.getArgument(0);
            return position.x() == 1 ? firstBlock : secondBlock;
        });
        ClipboardFormat format = mock(ClipboardFormat.class);
        ClipboardWriter writer = mock(ClipboardWriter.class);
        when(format.getWriter(any())).thenReturn(writer);

        try (MockedStatic<BukkitAdapter> adapter = mockStatic(BukkitAdapter.class);
             MockedStatic<ClipboardFormats> formats = mockStatic(ClipboardFormats.class);
             MockedConstruction<BlockArrayClipboard> clipboards = mockConstruction(BlockArrayClipboard.class)) {
            adapter.when(() -> BukkitAdapter.adapt(bukkitWorld)).thenReturn(world);
            formats.when(() -> ClipboardFormats.findByAlias("schem")).thenReturn(format);
            WorldEditHelper.getRegionBytes(new Location(bukkitWorld, 1, 2, 3),
                    new Location(bukkitWorld, 2, 2, 3), bukkitWorld);
            BlockArrayClipboard clipboard = clipboards.constructed().getFirst();
            verify(clipboard).setBlock(first, firstBlock);
            verify(clipboard).setBlock(second, secondBlock);
            verify(writer).write(clipboard);
            verify(writer).close();
        }
    }

    @Test
    void pastesBoundedNonOverlappingBatchesAndReportsCompletionOrFailure() throws Exception {
        World bukkitWorld = mock(World.class);
        com.sk89q.worldedit.world.World world = mock(com.sk89q.worldedit.world.World.class);
        MurderMystery plugin = mock(MurderMystery.class);
        BukkitScheduler scheduler = mock(BukkitScheduler.class);
        BukkitTask task = mock(BukkitTask.class);
        WorldEdit worldEdit = mock(WorldEdit.class);
        EditSession session = mock(EditSession.class);
        ClipboardFormat format = mock(ClipboardFormat.class);
        ClipboardReader reader = mock(ClipboardReader.class);
        Clipboard clipboard = mock(Clipboard.class);
        PasteBuilder builder = mock(PasteBuilder.class);
        Operation operation = mock(Operation.class);
        CuboidRegion region = new CuboidRegion(BlockVector3.at(-3, 4, 7), BlockVector3.at(16, 21, 24));
        when(clipboard.getRegion()).thenReturn(region);
        when(format.getReader(any())).thenReturn(reader);
        when(reader.read()).thenReturn(clipboard);
        when(worldEdit.newEditSession(world)).thenReturn(session);
        when(scheduler.runTaskTimer(eq(plugin), any(Runnable.class), eq(1L), eq(1L))).thenReturn(task);
        when(builder.copyRegion(any())).thenReturn(builder);
        when(builder.to(any())).thenReturn(builder);
        when(builder.ignoreAirBlocks(false)).thenReturn(builder);
        when(builder.build()).thenReturn(operation);
        AtomicBoolean completed = new AtomicBoolean();
        AtomicReference<Exception> failure = new AtomicReference<>();

        try (MockedStatic<Bukkit> bukkit = mockStatic(Bukkit.class);
             MockedStatic<BukkitAdapter> adapter = mockStatic(BukkitAdapter.class);
             MockedStatic<ClipboardFormats> formats = mockStatic(ClipboardFormats.class);
             MockedStatic<MurderMystery> plugins = mockStatic(MurderMystery.class);
             MockedStatic<WorldEdit> worldEdits = mockStatic(WorldEdit.class);
             MockedStatic<Operations> operations = mockStatic(Operations.class);
             MockedConstruction<ClipboardHolder> holders = mockConstruction(ClipboardHolder.class,
                     (holder, context) -> when(holder.createPaste(session)).thenReturn(builder))) {
            bukkit.when(() -> Bukkit.getWorld("world")).thenReturn(bukkitWorld);
            bukkit.when(Bukkit::getScheduler).thenReturn(scheduler);
            adapter.when(() -> BukkitAdapter.adapt(bukkitWorld)).thenReturn(world);
            formats.when(() -> ClipboardFormats.findByAlias("schem")).thenReturn(format);
            plugins.when(MurderMystery::getInstance).thenReturn(plugin);
            worldEdits.when(WorldEdit::getInstance).thenReturn(worldEdit);

            Location target = new Location(null, 100, 50, 200);
            WorldEditHelper.pasteSchematic(new byte[]{1}, target, () -> completed.set(true), failure::set);
            assertTrue(WorldEditHelper.isPasting());
            assertThrows(IllegalStateException.class, () -> WorldEditHelper.pasteSchematic(
                    new byte[]{1}, target, () -> {}, failure::set));
            ArgumentCaptor<Runnable> jobs = ArgumentCaptor.forClass(Runnable.class);
            verify(scheduler).runTaskTimer(eq(plugin), jobs.capture(), eq(1L), eq(1L));
            Runnable job = jobs.getValue();
            operations.verifyNoInteractions();
            for (int i = 0; i < 8; i++) job.run();
            assertTrue(completed.get());
            assertNull(failure.get());
            assertFalse(WorldEditHelper.isPasting());
            verify(task).cancel();
            verify(session, times(8)).close();
            verify(builder, times(8)).to(BlockVector3.at(100, 50, 200));
            ArgumentCaptor<Region> batches = ArgumentCaptor.forClass(Region.class);
            verify(builder, times(8)).copyRegion(batches.capture());
            Set<BlockVector3> visited = new HashSet<>();
            for (Region batch : batches.getAllValues()) {
                assertTrue(batch.getVolume() <= 4096);
                for (BlockVector3 block : batch) assertTrue(visited.add(BlockVector3.at(block.x(), block.y(), block.z())));
            }
            assertEquals(20 * 18 * 18, visited.size());

            operations.when(() -> Operations.complete(operation)).thenThrow(mock(WorldEditException.class));
            WorldEditHelper.pasteSchematic(new byte[]{1}, target, () -> fail("Unexpected completion"), failure::set);
            verify(scheduler, times(2)).runTaskTimer(eq(plugin), jobs.capture(), eq(1L), eq(1L));
            jobs.getValue().run();
            assertFalse(WorldEditHelper.isPasting());
            assertTrue(failure.get().getMessage().contains("partially updated"));

            failure.set(null);
            WorldEditHelper.pasteSchematic(new byte[]{1}, target, () -> fail("Unexpected completion"), failure::set);
            WorldEditHelper.cancelPaste();
            assertFalse(WorldEditHelper.isPasting());
            assertTrue(failure.get().getMessage().contains("partially updated"));
            verify(task, times(3)).cancel();
        } finally {
            WorldEditHelper.cancelPaste();
        }
    }

    @Test
    void batchedPastePreservesClipboardOriginAcrossBatchBoundaries() throws Exception {
        World bukkitWorld = mock(World.class);
        com.sk89q.worldedit.world.World world = mock(com.sk89q.worldedit.world.World.class);
        MurderMystery plugin = mock(MurderMystery.class);
        BukkitScheduler scheduler = mock(BukkitScheduler.class);
        BukkitTask task = mock(BukkitTask.class);
        WorldEdit worldEdit = mock(WorldEdit.class);
        EditSession session = mock(EditSession.class);
        ClipboardFormat format = mock(ClipboardFormat.class);
        ClipboardReader reader = mock(ClipboardReader.class);
        Clipboard clipboard = mock(Clipboard.class);
        BaseBlock block = mock(BaseBlock.class);
        BlockVector3 origin = BlockVector3.at(-3, 4, 7);
        when(clipboard.getOrigin()).thenReturn(origin);
        when(clipboard.getRegion()).thenReturn(new CuboidRegion(origin, BlockVector3.at(13, 4, 7)));
        when(clipboard.getFullBlock(any())).thenReturn(block);
        when(format.getReader(any())).thenReturn(reader);
        when(reader.read()).thenReturn(clipboard);
        when(worldEdit.newEditSession(world)).thenReturn(session);
        when(scheduler.runTaskTimer(eq(plugin), any(Runnable.class), eq(1L), eq(1L))).thenReturn(task);
        AtomicBoolean completed = new AtomicBoolean();

        try (MockedStatic<Bukkit> bukkit = mockStatic(Bukkit.class);
             MockedStatic<BukkitAdapter> adapter = mockStatic(BukkitAdapter.class);
             MockedStatic<ClipboardFormats> formats = mockStatic(ClipboardFormats.class);
             MockedStatic<MurderMystery> plugins = mockStatic(MurderMystery.class);
             MockedStatic<WorldEdit> worldEdits = mockStatic(WorldEdit.class)) {
            bukkit.when(() -> Bukkit.getWorld("world")).thenReturn(bukkitWorld);
            bukkit.when(Bukkit::getScheduler).thenReturn(scheduler);
            adapter.when(() -> BukkitAdapter.adapt(bukkitWorld)).thenReturn(world);
            formats.when(() -> ClipboardFormats.findByAlias("schem")).thenReturn(format);
            plugins.when(MurderMystery::getInstance).thenReturn(plugin);
            worldEdits.when(WorldEdit::getInstance).thenReturn(worldEdit);

            WorldEditHelper.pasteSchematic(new byte[]{1}, new Location(null, 100, 50, 200),
                    () -> completed.set(true), error -> fail(error));
            ArgumentCaptor<Runnable> jobs = ArgumentCaptor.forClass(Runnable.class);
            verify(scheduler).runTaskTimer(eq(plugin), jobs.capture(), eq(1L), eq(1L));
            jobs.getValue().run();
            assertFalse(completed.get());
            jobs.getValue().run();
            assertTrue(completed.get());
            for (int x = 100; x <= 116; x++) verify(session).setBlock(BlockVector3.at(x, 50, 200), block);
            verify(session, times(17)).setBlock(any(BlockVector3.class), eq(block));
        } finally {
            WorldEditHelper.cancelPaste();
        }
    }
}
