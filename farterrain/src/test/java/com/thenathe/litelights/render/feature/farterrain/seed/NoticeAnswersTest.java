package com.thenathe.litelights.render.feature.farterrain.seed;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotNull;

import com.thenathe.litelights.render.feature.farterrain.seed.NoticeAnswers.Next;
import com.thenathe.litelights.render.feature.farterrain.seed.SeedNoticeScreen.Answer;
import com.thenathe.litelights.render.feature.farterrain.seed.ServerSeeds.Choice;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import java.util.Map;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

/**
 * The notice's answers per server (the owner's rule, notes from play 2026-12-07): Generate is
 * never asked again; No is remembered but asked once more the first time the server's helper
 * gives the seed after it; the second answer is final. 1.2.3's "Don't ask again" carries over.
 */
class NoticeAnswersTest {
    @Test
    void generateIsNeverAskedAgain() {
        Choice remembered = NoticeAnswers.remember(Choice.ASK, Answer.GENERATE);
        assertEquals(Choice.ALWAYS, remembered);
        assertEquals(Next.START, NoticeAnswers.next(remembered, true, false, false));
        assertEquals(Next.START, NoticeAnswers.next(remembered, true, true, false));
    }

    @Test
    void noIsAskedOnceMoreWhenTheHelperGivesTheSeedAndTheSecondAnswerIsFinal() {
        Choice remembered = NoticeAnswers.remember(Choice.ASK, Answer.NO);
        assertEquals(Choice.NO, remembered);
        assertEquals(Next.DECLINE, NoticeAnswers.next(remembered, true, false, false), "a typed seed: not asked again");
        assertEquals(Next.DECLINE, NoticeAnswers.next(remembered, true, true, true), "not again on the connection No was answered on");
        assertEquals(Next.ASK, NoticeAnswers.next(remembered, true, true, false), "the helper gives the seed after the No: asked once more");
        assertEquals(Next.ASK, NoticeAnswers.next(remembered, false, true, false), "even with nothing to warn of");

        Choice second = NoticeAnswers.remember(remembered, Answer.NO);
        assertEquals(Choice.NO_FINAL, second);
        for (boolean helper : new boolean[] {false, true}) {
            assertEquals(Next.DECLINE, NoticeAnswers.next(second, true, helper, false), "final");
        }
        assertEquals(Choice.ALWAYS, NoticeAnswers.remember(remembered, Answer.GENERATE), "a Generate the second time is final too");
    }

    @Test
    void closingTheNoticeRemembersNothing() {
        for (Choice before : Choice.values()) {
            assertEquals(before, NoticeAnswers.remember(before, Answer.CLOSED));
        }
    }

    @Test
    void aServerNeverAnsweredIsAskedOnlyWithSomethingToSay() {
        assertEquals(Next.ASK, NoticeAnswers.next(Choice.ASK, true, false, false));
        assertEquals(Next.START, NoticeAnswers.next(Choice.ASK, false, true, false), "the helper's fingerprint agrees and the seed is right");
    }

    @Test
    void answersSavedBy123CarryOverAndNewOnesLoadBack(@TempDir Path folder) throws IOException {
        Path file = folder.resolve("server-seeds.json");
        Files.writeString(file, """
            {
              "version": 1,
              "servers": {
                "always.example.org:25565": { "seed": "12", "source": "TYPED", "choice": "ALWAYS" },
                "ask.example.org:25565": { "source": "HELPER", "choice": "ASK" }
              }
            }
            """, StandardCharsets.UTF_8);
        ServerSeeds seeds = new ServerSeeds(file);
        assertEquals(Choice.ALWAYS, seeds.get("always.example.org").choice(), "1.2.3's Don't ask again: Generate, never asked");
        assertEquals(12L, seeds.get("always.example.org").seed());
        assertEquals(Choice.ASK, seeds.get("ask.example.org").choice());

        seeds.setChoice("ask.example.org", Choice.NO);
        seeds.setChoice("final.example.org", Choice.NO_FINAL);
        ServerSeeds again = new ServerSeeds(file);
        assertEquals(Choice.NO, again.get("ask.example.org").choice());
        assertEquals(Choice.NO_FINAL, again.get("final.example.org").choice());
        assertEquals(12L, again.get("always.example.org").seed(), "the seeds stay as they were");
    }

    @Test
    void theServersPartsAreListedAsTheyStandHere() {
        GenerationFingerprint here = GenerationFingerprint.of(Map.of("format", "1", "mod:tectonic", "3.0.30", "mod:terralith", "2.5.8",
            "mod:onlyhere", "1.0"));
        GenerationFingerprint server = GenerationFingerprint.of(Map.of("format", "1", "mod:tectonic", "3.0.32", "mod:terralith", "2.5.8",
            "mod:lithostitched", "1.4.1", "pack:castles", "on"));
        List<GenerationFingerprint.Part> parts = here.partsOf(server);
        assertEquals(List.of("lithostitched", "tectonic", "terralith", "castles"), parts.stream().map(GenerationFingerprint.Part::id).toList(),
            "the server's own, mods first; not those only here");
        assertEquals(GenerationFingerprint.Part.Standing.MISSING, parts.get(0).standing());
        assertEquals(GenerationFingerprint.Part.Standing.OTHER_VERSION, parts.get(1).standing());
        assertEquals("3.0.30", parts.get(1).here());
        assertEquals("3.0.32", parts.get(1).there());
        assertEquals(GenerationFingerprint.Part.Standing.SAME, parts.get(2).standing());
        assertEquals(GenerationFingerprint.Part.Standing.MISSING, parts.get(3).standing());
        assertNotNull(parts.get(3).there());
    }
}
