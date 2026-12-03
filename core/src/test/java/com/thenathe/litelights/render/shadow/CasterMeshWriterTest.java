package com.thenathe.litelights.render.shadow;

import org.junit.jupiter.api.Test;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

class CasterMeshWriterTest {
    private static CasterMesh quad(float x, float uvOffset) {
        CasterMeshWriter writer = new CasterMeshWriter(new CasterArrayPool());
        writer.vertex(x, 0, 0, uvOffset, 0, 0);
        writer.vertex(x + 1, 0, 0, uvOffset, 0, 0);
        writer.vertex(x + 1, 1, 0, uvOffset, 0, 0);
        writer.vertex(x, 1, 0, uvOffset, 0, 0);
        writer.endQuad();
        return writer.finish(42L);
    }

    @Test
    void sameGeometryHashesTheSame() {
        assertEquals(quad(3, 0.25f).hash(), quad(3, 0.25f).hash());
    }

    @Test
    void differentGeometryHashesDifferently() {
        assertNotEquals(quad(3, 0.25f).hash(), quad(4, 0.25f).hash());
        assertNotEquals(quad(3, 0.25f).hash(), quad(3, 0.5f).hash());
    }

    @Test
    void positionsRoundTripAtOneSixtyFourthOfABlock() {
        for (float blocks : new float[] {-8f, -0.5f, 0f, 1f / 16, 0.3125f, 15.9375f, 16f, 40f}) {
            int encoded = CasterMeshWriter.encodePosition(blocks);
            float decoded = encoded / (float) CasterMesh.POSITION_SCALE - CasterMesh.POSITION_OFFSET;
            assertTrue(Math.abs(decoded - blocks) <= 0.5f / CasterMesh.POSITION_SCALE, "position " + blocks);
        }
    }

    @Test
    void emptyWriterGivesAnEmptyMesh() {
        CasterMesh mesh = new CasterMeshWriter(new CasterArrayPool()).finish(1L);
        assertTrue(mesh.isEmpty());
        assertEquals(0L, mesh.hash());
    }

    @Test
    void aVertexIsSixLittleEndianShorts() {
        CasterMeshWriter writer = new CasterMeshWriter(new CasterArrayPool());
        for (int corner = 0; corner < 4; corner++) {
            writer.vertex(1.5f + corner, -2f, 17.25f, 0.5f, 0.125f, CasterMesh.FLAG_ALPHA_TEST);
        }
        writer.endQuad();
        CasterMesh mesh = writer.finish(7L);
        byte[] bytes = mesh.vertices();
        int[] expected = {
            CasterMeshWriter.encodePosition(1.5f), CasterMeshWriter.encodePosition(-2f), CasterMeshWriter.encodePosition(17.25f),
            CasterMesh.FLAG_ALPHA_TEST, CasterMeshWriter.encodeUnit(0.5f), CasterMeshWriter.encodeUnit(0.125f)};
        for (int i = 0; i < expected.length; i++) {
            int value = (bytes[2 * i] & 0xFF) | (bytes[2 * i + 1] & 0xFF) << 8;
            assertEquals(expected[i], value, "short " + i);
        }
        assertEquals(CasterMeshWriter.encodePosition(2.5f), (bytes[12] & 0xFF) | (bytes[13] & 0xFF) << 8, "the second vertex starts at byte 12");
    }

    @Test
    void everyFieldReachesTheHash() {
        long base = quad(3, 0.25f).hash();
        CasterMeshWriter writer = new CasterMeshWriter(new CasterArrayPool());
        writer.vertex(3, 0, 0, 0.25f, 0, CasterMesh.FLAG_ALPHA_TEST);
        writer.vertex(4, 0, 0, 0.25f, 0, 0);
        writer.vertex(4, 1, 0, 0.25f, 0, 0);
        writer.vertex(3, 1, 0, 0.25f, 0, 0);
        writer.endQuad();
        assertNotEquals(base, writer.finish(42L).hash(), "the flags");
        writer.reset();
        writer.vertex(3, 0, 0, 0.25f, 0, 0);
        writer.vertex(4, 0, 0, 0.25f, 0, 0);
        writer.vertex(4, 1, 0, 0.25f, 0, 0);
        writer.vertex(3, 1, 0, 0.25f, 1, 0);
        writer.endQuad();
        assertNotEquals(base, writer.finish(42L).hash(), "the last v");
    }
}
