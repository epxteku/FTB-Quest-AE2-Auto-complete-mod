package ftbqae2bridge.compat;

import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.item.ItemStack;
import top.theillusivec4.curios.api.CuriosApi;

import java.util.ArrayList;
import java.util.List;

/**
 * Only loaded when Curios is installed.
 */
public final class CuriosCompat {
    private CuriosCompat() {
    }

    public static List<ItemStack> allCurios(ServerPlayer player) {
        List<ItemStack> out = new ArrayList<>();
        CuriosApi.getCuriosInventory(player).ifPresent(handler -> {
            var equipped = handler.getEquippedCurios();
            for (int i = 0; i < equipped.getSlots(); i++) {
                ItemStack s = equipped.getStackInSlot(i);
                if (!s.isEmpty()) {
                    out.add(s);
                }
            }
        });
        return out;
    }
}
