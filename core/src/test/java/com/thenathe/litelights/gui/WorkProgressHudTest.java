package com.thenathe.litelights.gui;

import static org.junit.jupiter.api.Assertions.assertEquals;

import org.junit.jupiter.api.Test;

/**
 * The progress display's boss bar goes under the game's own, which stop a third of the way down,
 * and the display goes under debug lines pinned to show always wherever it would cover them.
 */
class WorkProgressHudTest {
    @Test
    void countsTheBossBarsTheGameDraws() {
        assertEquals(0, WorkProgressHud.bossBarsDrawn(0, 240));
        assertEquals(1, WorkProgressHud.bossBarsDrawn(1, 240));
        assertEquals(3, WorkProgressHud.bossBarsDrawn(3, 240), "at 240 high (854 by 480 at scale 2) three fit");
        assertEquals(4, WorkProgressHud.bossBarsDrawn(9, 240), "the fourth starts before 80 and is drawn; no more after it");
        assertEquals(1, WorkProgressHud.bossBarsDrawn(5, 60), "a tiny screen: the first is always drawn");
    }

    @Test
    void goesUnderPinnedDebugLinesOnlyWhereItWouldCoverThem() {
        int none = Integer.MAX_VALUE;
        // The frame rate pinned on the left: 2 to 120 across, down to 11.
        assertEquals(13, WorkProgressHud.clearOfPinnedLines(4, 4, 150, 120, 11, none, 0), "compact at the top left starts under it");
        assertEquals(12, WorkProgressHud.clearOfPinnedLines(122, 12, 182, 120, 11, none, 0), "a boss bar beside it stays");
        assertEquals(13, WorkProgressHud.clearOfPinnedLines(100, 3, 182, 120, 11, none, 0), "a narrow window: the bar reaches the line, so it moves");
        assertEquals(40, WorkProgressHud.clearOfPinnedLines(4, 40, 150, 120, 11, none, 0), "already lower: stays");
        assertEquals(4, WorkProgressHud.clearOfPinnedLines(4, 4, 150, 0, 0, none, 0), "nothing pinned: stays");
    }

    @Test
    void clearsTheRightColumnAndBothInTurn() {
        assertEquals(31, WorkProgressHud.clearOfPinnedLines(500, 4, 150, 0, 0, 560, 29), "top right under the right column");
        assertEquals(4, WorkProgressHud.clearOfPinnedLines(300, 4, 150, 0, 0, 560, 29), "left of the right column: stays");
        // A wide box under both goes under the taller.
        assertEquals(31, WorkProgressHud.clearOfPinnedLines(4, 4, 600, 120, 11, 560, 29));
        assertEquals(31, WorkProgressHud.clearOfPinnedLines(4, 4, 600, 120, 29, 560, 11), "and the other way round");
    }
}
