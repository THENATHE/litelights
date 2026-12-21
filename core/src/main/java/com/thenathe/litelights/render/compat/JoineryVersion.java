package com.thenathe.litelights.render.compat;

import java.util.Optional;
import net.fabricmc.loader.api.FabricLoader;
import net.fabricmc.loader.api.Version;
import net.fabricmc.loader.api.VersionParsingException;

/**
 * Which Joinery is installed, asked once. Its API ({@code JoineryApi.piecesAt}) came with 0.2.0,
 * so an older Joinery counts as absent, as does none at all. Names no Joinery class, so it is safe
 * to load anywhere.
 */
public final class JoineryVersion {
    public static final String JOINERY_ID = "joinery";
    /** The first Joinery with the API LiteLights calls; any later one is accepted. */
    public static final String MINIMUM = "0.2.0";

    private static Optional<Version> installed;

    private JoineryVersion() {
    }

    /** Whether a Joinery new enough for LiteLights is installed. */
    public static boolean supported() {
        return atLeast(installed(), MINIMUM);
    }

    /** The installed Joinery's version, for the log; empty without Joinery. */
    public static Optional<String> installedName() {
        return installed().map(Version::getFriendlyString);
    }

    private static Optional<Version> installed() {
        if (installed == null) {
            installed = FabricLoader.getInstance().getModContainer(JOINERY_ID)
                .map(joinery -> joinery.getMetadata().getVersion());
        }
        return installed;
    }

    /** Joinery's versions look like {@code 0.2.0+26.4}; the part after {@code +} doesn't count. */
    static boolean atLeast(Optional<Version> version, String wanted) {
        if (version.isEmpty()) {
            return false;
        }
        try {
            return version.get().compareTo(Version.parse(wanted)) >= 0;
        } catch (VersionParsingException unreadable) {
            return false;
        }
    }
}
