package com.thenathe.litelights.render.shadow;

import com.mojang.renderpearl.api.buffers.GpuBuffer;
import com.mojang.renderpearl.api.buffers.GpuBufferSlice;
import it.unimi.dsi.fastutil.longs.LongArrayList;
import java.util.ArrayList;
import java.util.List;
import net.minecraft.core.SectionPos;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

class ShadowCasterStoreTest {
    /** A page that only knows its size; nothing is read back here. */
    private static final class FakePage implements GpuBuffer {
        final long size;
        boolean closed;

        FakePage(long size) {
            this.size = size;
        }

        @Override
        public long size() {
            return size;
        }

        @Override
        public int usage() {
            return USAGE_VERTEX | USAGE_COPY_DST;
        }

        @Override
        public boolean isClosed() {
            return closed;
        }

        @Override
        public GpuBufferSlice.MappedView map(long offset, long length, boolean read, boolean write) {
            throw new UnsupportedOperationException();
        }

        @Override
        public void close() {
            closed = true;
        }
    }

    private final List<FakePage> pages = new ArrayList<>();
    private final ShadowCasterStore store = new ShadowCasterStore(new CasterBufferPool(new CasterBufferPool.Device() {
        @Override
        public GpuBuffer createPage(long bytes) {
            FakePage page = new FakePage(bytes);
            pages.add(page);
            return page;
        }

        @Override
        public void write(GpuBuffer page, long offset, byte[] data, int length) {
        }
    }));

    private static final long SECTION = SectionPos.asLong(3, 4, -5);

    private static CasterMesh mesh(long key, int quads, long hash) {
        return new CasterMesh(key, new byte[quads * CasterMesh.QUAD_SIZE], quads, hash);
    }

    @AfterEach
    void close() {
        store.close();
    }

    @Test
    void aMeshBuiltForTheCurrentLevelIsKept() {
        store.finishedBuild(mesh(SECTION, 3, 11L), store.generation());
        store.collectFinished();
        assertNotNull(store.get(SECTION));
        assertEquals(1, pages.size());
    }

    @Test
    void aMeshFinishedAfterALevelChangeIsDropped() {
        // The race: a worker started building for the old dimension; the level changes; only then
        // does the worker hand its mesh over. Before 1.0 the worker checked the generation and then
        // queued the mesh, so a change between the two let it through.
        long startedIn = store.generation();
        store.clear();
        store.finishedBuild(mesh(SECTION, 3, 11L), startedIn);
        store.collectFinished();
        assertNull(store.get(SECTION));
        assertEquals(0, store.builtCount());
        assertTrue(pages.isEmpty(), "no GPU memory for the old level's mesh");
    }

    @Test
    void releasingFreesTheMeshesAndMarksTheirSectionsForRebuilding() {
        long other = SectionPos.asLong(0, 0, 0);
        store.finishedBuild(mesh(SECTION, 3, 11L), store.generation());
        store.finishedBuild(mesh(other, 2, 12L), store.generation());
        store.finishedBuild(CasterMesh.empty(SectionPos.asLong(9, 9, 9)), store.generation());
        store.collectFinished();
        assertEquals(2, store.builtCount());
        long startedBefore = store.generation();

        store.releaseMeshes();
        assertEquals(0, store.builtCount());
        assertEquals(0, store.memory().buffers());
        assertTrue(pages.getFirst().closed);
        assertEquals(2, store.dirtyCount(), "the two sections with casters are built again; the empty one stays known");

        // A build that was running when shadows went off doesn't land either.
        store.finishedBuild(mesh(SECTION, 3, 11L), startedBefore);
        store.collectFinished();
        assertEquals(0, store.builtCount());
    }

    @Test
    void aBlockInsideItsSectionMarksOnlyThatSection() {
        store.markBlockDirty(5, 70, 9);
        assertEquals(1, store.dirtyCount());
    }

    @Test
    void aBlockAgainstSectionFacesAlsoMarksTheSectionsAcrossThem() {
        // x = 0 and z = 15 within the section, y = 4 inside: the west and south neighbours too.
        store.markBlockDirty(16, 68, 31);
        assertEquals(3, store.dirtyCount());
        // A corner block: its section and the three across its faces, never the diagonal ones.
        store.clear();
        store.markBlockDirty(-1, 63, -16);
        assertEquals(4, store.dirtyCount());
    }

    @Test
    void thePickIsTheNearestDirtySectionsInOrder() {
        java.util.Random random = new java.util.Random(4);
        for (int i = 0; i < 3000; i++) {
            int x = random.nextInt(81) - 40;
            int z = random.nextInt(81) - 40;
            store.markSectionDirty(x, random.nextInt(8), z);
        }
        LongArrayList pick = store.nearestDirty(5.0, -3.0, 600.0 * 600.0);
        assertEquals(256, pick.size());
        double previous = -1.0;
        double farthestPicked = 0.0;
        for (int i = 0; i < pick.size(); i++) {
            double distance = distance(pick.getLong(i), 5.0, -3.0);
            assertTrue(distance >= previous, "nearest first, at " + i);
            previous = distance;
            farthestPicked = distance;
        }
        // Nothing left out is nearer than the farthest picked.
        it.unimi.dsi.fastutil.longs.LongOpenHashSet picked = new it.unimi.dsi.fastutil.longs.LongOpenHashSet(pick);
        int unpickedNearer = 0;
        for (int x = -40; x <= 40; x++) {
            for (int z = -40; z <= 40; z++) {
                for (int y = 0; y < 8; y++) {
                    long key = SectionPos.asLong(x, y, z);
                    if (store.isDirtyForTests(key) && !picked.contains(key) && distance(key, 5.0, -3.0) < farthestPicked) {
                        unpickedNearer++;
                    }
                }
            }
        }
        assertEquals(0, unpickedNearer);
    }

    private static double distance(long key, double x, double z) {
        double dx = SectionPos.sectionToBlockCoord(SectionPos.x(key)) + 8.0 - x;
        double dz = SectionPos.sectionToBlockCoord(SectionPos.z(key)) + 8.0 - z;
        return dx * dx + dz * dz;
    }
}
