package ftbqae2bridge.compat;

import appeng.api.networking.IGrid;
import appeng.api.networking.IGridNode;
import appeng.api.networking.security.IActionHost;
import de.mari_023.ae2wtlib.terminal.ItemWT;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.item.ItemStack;

/**
 * Only loaded when ae2wtlib is installed.
 */
public final class WtlibCompat {
    private WtlibCompat() {
    }

    /**
     * Mirrors ae2wtlib's WTMenuHost#isQuantumLinked: the terminal has a Quantum Bridge Card whose frequency points at
     * a quantum bridge that belongs to {@code grid}, and that grid is powered.
     */
    public static boolean isQuantumLinked(ItemStack stack, ServerPlayer player, IGrid grid) {
        if (!(stack.getItem() instanceof ItemWT) || !stack.hasTag()) {
            return false;
        }
        IActionHost bridge = ItemWT.getQuantumBridge(stack, player.level(), null, null);
        if (bridge == null) {
            return false;
        }
        IGridNode node = bridge.getActionableNode();
        return node != null && node.getGrid() == grid && grid.getEnergyService().isNetworkPowered();
    }
}
