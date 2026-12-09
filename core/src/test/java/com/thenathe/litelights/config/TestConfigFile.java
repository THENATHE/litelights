package com.thenathe.litelights.config;

import java.nio.file.Path;

/**
 * For tests outside this package that reach {@link LiteLightsOptions}: there is no game, so the
 * config needs a file of its own before the options load, whichever test class runs first.
 */
public final class TestConfigFile {
    private TestConfigFile() {
    }

    /** Points the config at a file in {@code folder}, unless an earlier test has loaded it already. */
    public static void useFolder(Path folder) {
        if (!LiteLightsConfig.loaded()) {
            LiteLightsConfig.useFile(folder.resolve(LiteLightsConfig.FILE_NAME));
        }
    }
}
