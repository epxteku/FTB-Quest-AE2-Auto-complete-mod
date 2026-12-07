package ftbqae2bridge;

import appeng.menu.AEBaseMenu;
import com.mojang.logging.LogUtils;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerPlayer;
import net.minecraftforge.common.MinecraftForge;
import net.minecraftforge.event.RegisterCommandsEvent;
import net.minecraftforge.event.TagsUpdatedEvent;
import net.minecraftforge.event.TickEvent;
import net.minecraftforge.event.entity.player.PlayerContainerEvent;
import net.minecraftforge.event.server.ServerStoppedEvent;
import net.minecraftforge.fml.IExtensionPoint;
import net.minecraftforge.fml.ModLoadingContext;
import net.minecraftforge.fml.common.Mod;
import net.minecraftforge.fml.config.ModConfig;
import net.minecraftforge.network.NetworkConstants;
import org.slf4j.Logger;

import java.util.HashSet;
import java.util.Set;
import java.util.UUID;

@Mod(FtbqAe2Bridge.MOD_ID)
public class FtbqAe2Bridge {
    public static final String MOD_ID = "ftbqae2bridge";
    public static final Logger LOGGER = LogUtils.getLogger();

    public FtbqAe2Bridge() {
        ModLoadingContext ctx = ModLoadingContext.get();
        ctx.registerConfig(ModConfig.Type.COMMON, BridgeConfig.SPEC);
        // Server-side only mod: don't require it on clients (no red X in the server list, vanilla-compatible handshake)
        ctx.registerExtensionPoint(IExtensionPoint.DisplayTest.class,
                () -> new IExtensionPoint.DisplayTest(() -> NetworkConstants.IGNORESERVERONLY, (remote, isServer) -> true));

        MinecraftForge.EVENT_BUS.addListener(this::onServerTick);
        MinecraftForge.EVENT_BUS.addListener(this::onRegisterCommands);
        MinecraftForge.EVENT_BUS.addListener(this::onContainerOpen);
        // cached filter verdicts depend on item tags and on the loaded server
        MinecraftForge.EVENT_BUS.addListener((TagsUpdatedEvent e) -> FilterIndex.INSTANCE.clear());
        MinecraftForge.EVENT_BUS.addListener((ServerStoppedEvent e) -> FilterIndex.INSTANCE.clear());
    }

    /** Players who just opened an AE2 menu; scanned at the end of the tick (once the menu is fully set up). */
    private final Set<UUID> scanSoon = new HashSet<>();

    private void onContainerOpen(PlayerContainerEvent.Open event) {
        if (event.getEntity() instanceof ServerPlayer player && event.getContainer() instanceof AEBaseMenu
                && BridgeConfig.ENABLED.get() && BridgeConfig.COUNT_OPEN_TERMINAL.get()) {
            scanSoon.add(player.getUUID());
        }
    }

    private void onServerTick(TickEvent.ServerTickEvent event) {
        if (event.phase != TickEvent.Phase.END || !BridgeConfig.ENABLED.get()) {
            return;
        }

        MinecraftServer server = event.getServer();
        if (!scanSoon.isEmpty()) {
            for (UUID id : scanSoon) {
                ServerPlayer player = server.getPlayerList().getPlayer(id);
                if (player != null) {
                    QuestScanner.scanSafely(player);
                }
            }
            scanSoon.clear();
        }
        int interval = BridgeConfig.SCAN_INTERVAL_TICKS.get();
        int tick = server.getTickCount();

        for (ServerPlayer player : server.getPlayerList().getPlayers()) {
            // stagger players over the interval so a busy server does not scan everyone on the same tick
            if (Math.floorMod(tick + player.getId() * 7, interval) == 0) {
                QuestScanner.scanSafely(player);
            }
        }
    }

    private void onRegisterCommands(RegisterCommandsEvent event) {
        BridgeCommand.register(event.getDispatcher());
    }
}
