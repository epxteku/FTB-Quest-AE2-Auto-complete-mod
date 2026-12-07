package ftbqae2bridge;

import net.minecraftforge.common.ForgeConfigSpec;

/**
 * Stored in {@code config/ftbqae2bridge-common.toml} (server side).
 */
public final class BridgeConfig {
    public static final ForgeConfigSpec SPEC;

    public static final ForgeConfigSpec.BooleanValue ENABLED;
    public static final ForgeConfigSpec.IntValue SCAN_INTERVAL_TICKS;
    public static final ForgeConfigSpec.BooleanValue COUNT_OPEN_TERMINAL;
    public static final ForgeConfigSpec.BooleanValue REQUIRE_WIRELESS_RANGE;
    public static final ForgeConfigSpec.BooleanValue INCLUDE_CURIOS;
    public static final ForgeConfigSpec.BooleanValue PLAYER_CHECK_COMMAND;

    static {
        ForgeConfigSpec.Builder b = new ForgeConfigSpec.Builder();

        ENABLED = b.comment("Master switch. When false the bridge does nothing.")
                .define("enabled", true);

        SCAN_INTERVAL_TICKS = b.comment(
                        "How often (in ticks, 20 = 1 second) each online player's AE2 network is checked against",
                        "their open FTB Quests item tasks. Players are staggered so not everyone is scanned on the same tick.")
                .defineInRange("scanIntervalTicks", 100, 20, 12000);

        COUNT_OPEN_TERMINAL = b.comment(
                        "Count the network of any AE2 menu the player has open (ME / Crafting / Pattern terminals, addon",
                        "terminals, ...). The player is scanned right after opening it and on every interval while it stays open.")
                .define("countOpenTerminal", true);

        REQUIRE_WIRELESS_RANGE = b.comment(
                        "If true (default), a linked wireless terminal only counts while the player is in range of an",
                        "active Wireless Access Point of that network (or the terminal has a working ae2wtlib Quantum",
                        "Bridge Card) - the same rule AE2 uses for opening the terminal.",
                        "If false, any linked terminal the player carries counts, regardless of distance or dimension.")
                .define("requireWirelessRange", true);

        INCLUDE_CURIOS = b.comment("Also look for wireless terminals in Curios slots (if Curios is installed).")
                .define("includeCurios", true);

        PLAYER_CHECK_COMMAND = b.comment(
                        "Allow every player to run '/ftbqae2bridge check' to trigger an immediate scan for themselves.",
                        "Operators can always use it.")
                .define("playerCheckCommand", true);

        SPEC = b.build();
    }

    private BridgeConfig() {
    }
}
