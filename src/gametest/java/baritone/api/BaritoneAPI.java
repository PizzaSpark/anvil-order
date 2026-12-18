package baritone.api;

/**
 * Test stand-in for Baritone's API (no Baritone build exists for this Minecraft version). It has the same
 * class and method names our reflection calls, so the game test runs the mod's real Baritone code path.
 */
public final class BaritoneAPI {
    private static final IBaritoneProvider PROVIDER = () -> dev.anvilorder.test.FakeBaritone.INSTANCE;

    public static IBaritoneProvider getProvider() {
        return PROVIDER;
    }
}
