package ftbqae2bridge;

import com.mojang.brigadier.CommandDispatcher;
import com.mojang.brigadier.exceptions.CommandSyntaxException;
import net.minecraft.commands.CommandSourceStack;
import net.minecraft.commands.Commands;
import net.minecraft.commands.arguments.EntityArgument;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerPlayer;

/**
 * /ftbqae2bridge check            - scan yourself now (any player, unless disabled in config)
 * /ftbqae2bridge check &lt;player&gt;   - scan another player now (operators)
 */
public final class BridgeCommand {
    private BridgeCommand() {
    }

    public static void register(CommandDispatcher<CommandSourceStack> dispatcher) {
        dispatcher.register(Commands.literal(FtbqAe2Bridge.MOD_ID)
                .then(Commands.literal("check")
                        .executes(ctx -> {
                            CommandSourceStack src = ctx.getSource();
                            if (!BridgeConfig.PLAYER_CHECK_COMMAND.get() && !src.hasPermission(2)) {
                                src.sendFailure(Component.literal("This command is disabled on this server."));
                                return 0;
                            }
                            return check(src, src.getPlayerOrException());
                        })
                        .then(Commands.argument("player", EntityArgument.player())
                                .requires(src -> src.hasPermission(2))
                                .executes(ctx -> check(ctx.getSource(), EntityArgument.getPlayer(ctx, "player"))))));
    }

    private static int check(CommandSourceStack src, ServerPlayer player) throws CommandSyntaxException {
        if (!BridgeConfig.ENABLED.get()) {
            src.sendFailure(Component.literal("FTBQ-AE2 bridge is disabled in its config."));
            return 0;
        }
        int terminals = NetworkFinder.findTerminals(player).size();
        boolean openMenu = NetworkFinder.gridOfOpenMenu(player) != null;
        QuestScanner.Result r = QuestScanner.scanSafely(player);
        src.sendSuccess(() -> Component.literal(String.format(
                "[FTBQ-AE2] %s: %d wireless terminal(s)%s, %d reachable network(s), %d open item task(s) checked, %d updated.",
                player.getGameProfile().getName(), terminals, openMenu ? " + open AE2 terminal" : "",
                r.networks(), r.candidateTasks(), r.updatedTasks())), false);
        if (terminals == 0 && !openMenu) {
            src.sendSuccess(() -> Component.literal(
                    "[FTBQ-AE2] No network reachable: open an ME terminal (it is checked automatically when you open it) or carry a linked wireless terminal."), false);
        } else if (r.networks() == 0) {
            src.sendSuccess(() -> Component.literal(
                    "[FTBQ-AE2] No network reachable: is the terminal linked, and are you in range of a powered Wireless Access Point?"), false);
        }
        return r.updatedTasks();
    }
}
