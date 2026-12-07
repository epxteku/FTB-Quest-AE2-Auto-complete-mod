package ftbqae2bridge;

import appeng.api.implementations.blockentities.IWirelessAccessPoint;
import appeng.api.networking.IGrid;
import appeng.api.networking.IGridNode;
import appeng.api.networking.security.IActionHost;
import appeng.blockentity.networking.WirelessAccessPointBlockEntity;
import appeng.items.tools.powered.WirelessTerminalItem;
import appeng.menu.AEBaseMenu;
import ftbqae2bridge.compat.CuriosCompat;
import ftbqae2bridge.compat.WtlibCompat;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.item.ItemStack;
import net.minecraftforge.fml.ModList;
import org.jetbrains.annotations.Nullable;

import java.util.ArrayList;
import java.util.Collections;
import java.util.IdentityHashMap;
import java.util.List;
import java.util.Set;

/**
 * Finds the AE2 grids a player can currently reach: the network of an open AE2 terminal menu, and - following
 * AE2's own rules for wireless terminals -
 * the terminal must be linked to a network, and the player must be within range of an active Wireless
 * Access Point of that network (or, for ae2wtlib terminals, have a working Quantum Bridge Card).
 */
public final class NetworkFinder {
    private static final boolean WTLIB = ModList.get().isLoaded("ae2wtlib");
    private static final boolean CURIOS = ModList.get().isLoaded("curios");

    private NetworkFinder() {
    }

    /** All wireless terminals the player carries (main inventory, armor/offhand, Curios). */
    public static List<ItemStack> findTerminals(ServerPlayer player) {
        List<ItemStack> result = new ArrayList<>();
        var inv = player.getInventory();
        for (ItemStack s : inv.items) {
            addIfTerminal(result, s);
        }
        for (ItemStack s : inv.offhand) {
            addIfTerminal(result, s);
        }
        for (ItemStack s : inv.armor) {
            addIfTerminal(result, s);
        }
        if (CURIOS && BridgeConfig.INCLUDE_CURIOS.get()) {
            for (ItemStack s : CuriosCompat.allCurios(player)) {
                addIfTerminal(result, s);
            }
        }
        return result;
    }

    private static void addIfTerminal(List<ItemStack> list, ItemStack stack) {
        if (!stack.isEmpty() && stack.getItem() instanceof WirelessTerminalItem) {
            list.add(stack);
        }
    }

    /**
     * Distinct grids the player can reach right now: the network of an AE2 menu they have open (any terminal,
     * pattern terminal, ae2wtlib menu, ... - they are physically using it), plus networks reached through linked
     * wireless terminals they carry. Empty if none.
     */
    public static Set<IGrid> findReachableGrids(ServerPlayer player) {
        IGrid openMenuGrid = gridOfOpenMenu(player);
        List<ItemStack> terminals = findTerminals(player);
        if (terminals.isEmpty()) {
            return openMenuGrid == null ? Collections.emptySet() : Collections.singleton(openMenuGrid);
        }

        Set<IGrid> grids = Collections.newSetFromMap(new IdentityHashMap<>());
        if (openMenuGrid != null) {
            grids.add(openMenuGrid);
        }
        boolean requireRange = BridgeConfig.REQUIRE_WIRELESS_RANGE.get();

        for (ItemStack stack : terminals) {
            WirelessTerminalItem item = (WirelessTerminalItem) stack.getItem();
            // null player => AE2 / ae2wtlib do not send "not linked / out of range" messages to the action bar.
            // ae2wtlib's ItemWT overrides this to also resolve Quantum Bridge links.
            IGrid grid = item.getLinkedGrid(stack, player.level(), null);
            if (grid == null || grids.contains(grid)) {
                continue;
            }
            if (!requireRange || isInWapRange(grid, player) || (WTLIB && WtlibCompat.isQuantumLinked(stack, player, grid))) {
                grids.add(grid);
            }
        }
        return grids;
    }

    /**
     * The network behind the AE2 menu the player currently has open, if its node is active (powered, has a channel).
     * Works for every menu built on AE2's AEBaseMenu whose host is part of a grid: ME / Crafting / Pattern Encoding /
     * Pattern Access terminals, terminals from addons such as ExtendedAE, and wireless/ae2wtlib menus (whose host
     * only returns a node while in range, as AE2 enforces anyway). Portable cells have no grid and are ignored.
     */
    @Nullable
    public static IGrid gridOfOpenMenu(ServerPlayer player) {
        if (BridgeConfig.COUNT_OPEN_TERMINAL.get()
                && player.containerMenu instanceof AEBaseMenu menu
                && menu.getTarget() instanceof IActionHost host) {
            IGridNode node = host.getActionableNode();
            if (node != null && node.isActive()) {
                return node.getGrid();
            }
        }
        return null;
    }

    /** Same check AE2's WirelessTerminalMenuHost#rangeCheck performs. */
    public static boolean isInWapRange(IGrid grid, ServerPlayer player) {
        for (IWirelessAccessPoint wap : grid.getMachines(WirelessAccessPointBlockEntity.class)) {
            var loc = wap.getLocation();
            if (loc.getLevel() != player.level() || !wap.isActive()) {
                continue;
            }
            double range = wap.getRange();
            double dx = loc.getPos().getX() - player.getX();
            double dy = loc.getPos().getY() - player.getY();
            double dz = loc.getPos().getZ() - player.getZ();
            if (dx * dx + dy * dy + dz * dz < range * range) {
                return true;
            }
        }
        return false;
    }
}
