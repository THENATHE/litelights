package com.thenathe.litelights.render.feature.farterrain.seed;

/**
 * How the notice's answers are remembered per server (the owner's rule, litelights-idea.md, notes
 * from play 2026-12-07): Generate is never asked again; No is remembered, but asked once more the
 * first time that server's helper gives the seed after it, and the second answer is final. Escape
 * only closes the notice for this connection. Pure, for the unit tests.
 */
public final class NoticeAnswers {
    /** What seed generation does once it is ready to predict for a server. */
    public enum Next { START, ASK, DECLINE }

    private NoticeAnswers() {
    }

    /**
     * {@code somethingToSay}: the notice has a warning (the seed or the mods can't be checked, or
     * differ); {@code helperGaveSeed}: the server's helper gave the seed for this connection;
     * {@code declinedThisConnection}: No was answered already since joining.
     */
    public static Next next(ServerSeeds.Choice remembered, boolean somethingToSay, boolean helperGaveSeed, boolean declinedThisConnection) {
        return switch (remembered) {
            case ALWAYS -> Next.START;
            case NO_FINAL -> Next.DECLINE;
            case NO -> helperGaveSeed && !declinedThisConnection ? Next.ASK : Next.DECLINE;
            case ASK -> somethingToSay ? Next.ASK : Next.START;
        };
    }

    /** What is remembered for the server after an answer. */
    public static ServerSeeds.Choice remember(ServerSeeds.Choice before, SeedNoticeScreen.Answer answer) {
        return switch (answer) {
            case GENERATE -> ServerSeeds.Choice.ALWAYS;
            case NO -> before == ServerSeeds.Choice.NO || before == ServerSeeds.Choice.NO_FINAL ? ServerSeeds.Choice.NO_FINAL : ServerSeeds.Choice.NO;
            case CLOSED -> before;
        };
    }
}
