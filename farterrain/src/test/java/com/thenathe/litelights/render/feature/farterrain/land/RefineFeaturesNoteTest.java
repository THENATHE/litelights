package com.thenathe.litelights.render.feature.farterrain.land;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.io.IOException;
import java.io.InputStream;
import java.nio.charset.StandardCharsets;
import java.util.Set;
import net.minecraft.network.chat.Component;
import net.minecraft.network.chat.contents.TranslatableContents;
import org.junit.jupiter.api.Test;

class RefineFeaturesNoteTest {
    private static final String NOTE_KEY = "litelights.option.far_terrain.seed_refine_features.streams_reflowing";

    @Test
    void streamsReflowingInstalledShowsTheNote() {
        Component note = FarLandSettings.refineFeaturesNote(Set.of("fabric-api", "streamsreflowing")::contains);
        assertNotNull(note);
        TranslatableContents contents = (TranslatableContents) note.getContents();
        assertEquals(NOTE_KEY, contents.getKey());
    }

    @Test
    void withoutStreamsReflowingThereIsNoNote() {
        assertNull(FarLandSettings.refineFeaturesNote(Set.of("fabric-api", "sodium")::contains));
    }

    @Test
    void theNoteHasItsWording() throws IOException {
        try (InputStream lang = getClass().getResourceAsStream("/assets/litelights_farterrain/lang/en_us.json")) {
            assertNotNull(lang);
            String text = new String(lang.readAllBytes(), StandardCharsets.UTF_8);
            assertTrue(text.contains("\"" + NOTE_KEY + "\""));
        }
    }
}
