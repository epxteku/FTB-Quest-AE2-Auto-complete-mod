package ftbqae2bridge;

import appeng.api.networking.IGrid;
import dev.ftb.mods.ftbquests.item.MissingItem;
import dev.ftb.mods.ftbquests.quest.Quest;
import dev.ftb.mods.ftbquests.quest.ServerQuestFile;
import dev.ftb.mods.ftbquests.quest.TeamData;
import dev.ftb.mods.ftbquests.quest.task.ItemTask;
import dev.ftb.mods.ftbquests.quest.task.Task;
import dev.ftb.mods.ftbteams.api.FTBTeamsAPI;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.item.ItemStack;
import net.minecraftforge.common.util.FakePlayer;

import java.util.ArrayList;
import java.util.List;
import java.util.Set;

/**
 * Raises the progress of open, non-consuming FTB Quests item tasks to
 * {@code min(required, items in inventory + items in reachable AE2 networks)}.
 * <p>
 * Progress is only ever raised, never lowered - the same rule FTB Quests itself applies to these tasks.
 * Consuming tasks ({@code consume_items}), "only from crafting" tasks and task-screen-only tasks are never touched.
 */
public final class QuestScanner {
    private static boolean loggedError = false;

    private QuestScanner() {
    }

    public record Result(int networks, int candidateTasks, int updatedTasks, int distinctNetworkItems) {
        static final Result NOTHING = new Result(0, 0, 0, 0);
    }

    /** Never throws: a bug here must not crash the server tick. */
    public static Result scanSafely(ServerPlayer player) {
        try {
            return scan(player);
        } catch (Throwable t) {
            if (!loggedError) {
                loggedError = true;
                FtbqAe2Bridge.LOGGER.error("FTBQ-AE2 bridge scan failed (further errors are suppressed)", t);
            }
            return Result.NOTHING;
        }
    }

    public static Result scan(ServerPlayer player) {
        ServerQuestFile file = ServerQuestFile.INSTANCE;
        if (file == null || player instanceof FakePlayer || player.hasDisconnected()) {
            return Result.NOTHING;
        }

        TeamData data = FTBTeamsAPI.api().getManager().getTeamForPlayer(player)
                .map(team -> file.getNullableTeamData(team.getId()))
                .orElse(null);
        if (data == null || data.isLocked()) {
            return Result.NOTHING;
        }

        // cheapest checks first: most of the time a player has no reachable network
        Set<IGrid> grids = NetworkFinder.findReachableGrids(player);
        if (grids.isEmpty()) {
            return Result.NOTHING;
        }

        List<ItemTask> candidates = collectCandidates(file, data);
        if (candidates.isEmpty()) {
            return new Result(grids.size(), 0, 0, 0);
        }

        NetworkSnapshot snapshot = new NetworkSnapshot(grids);
        if (snapshot.isEmpty()) {
            return new Result(grids.size(), candidates.size(), 0, 0);
        }

        int[] updated = {0};
        file.withPlayerContext(player, () -> {
            for (ItemTask task : candidates) {
                // re-check: completing one task can complete/lock others during this loop
                if (data.isCompleted(task)) {
                    continue;
                }
                long max = task.getMaxProgress();
                long current = data.getProgress(task);
                long inInventory = countInventory(player, task, max);
                long inNetwork = snapshot.count(task, max);
                long target = Math.min(max, saturatedAdd(inInventory, inNetwork));
                if (target > current) {
                    data.setProgress(task, target);
                    updated[0]++;
                }
            }
        });

        return new Result(grids.size(), candidates.size(), updated[0], snapshot.distinctKeys());
    }

    /** Open item tasks of this team that the bridge may raise. */
    public static List<ItemTask> collectCandidates(ServerQuestFile file, TeamData data) {
        FilterIndex.INSTANCE.ensureIndexed(file);
        List<ItemTask> candidates = new ArrayList<>();
        for (Task task : file.getSubmitTasks()) {
            if (task instanceof ItemTask itemTask && isEligible(itemTask, data)) {
                candidates.add(itemTask);
            }
        }
        return candidates;
    }

    /** The same guards FTB Quests applies in ItemTask#submitTask / FTBQuestsInventoryListener#detect. */
    static boolean isEligible(ItemTask task, TeamData data) {
        ItemStack filter = task.getItemStack();
        return !filter.isEmpty()
                && !(filter.getItem() instanceof MissingItem)
                && !task.consumesResources()
                && !task.isOnlyFromCrafting()
                && !task.isTaskScreenOnly()
                && !data.isCompleted(task)
                && data.canStartTasks(task.getQuest())
                && sequenceAllows(task, data);
    }

    /** Re-implementation of the protected Task#checkTaskSequence. */
    private static boolean sequenceAllows(Task task, TeamData data) {
        Quest quest = task.getQuest();
        if (!quest.getRequireSequentialTasks()) {
            return true;
        }
        List<Task> tasks = quest.getTasksAsList();
        int idx = tasks.indexOf(task);
        return idx >= 0 && (idx == 0 || data.isCompleted(tasks.get(idx - 1)));
    }

    /** Matches FTB Quests: only the main inventory + hotbar is counted. */
    private static long countInventory(ServerPlayer player, ItemTask task, long cap) {
        long total = 0;
        for (ItemStack stack : player.getInventory().items) {
            if (!stack.isEmpty() && task.test(stack)) {
                total += stack.getCount();
                if (total >= cap) {
                    return cap;
                }
            }
        }
        return total;
    }

    private static long saturatedAdd(long a, long b) {
        long r = a + b;
        return r < 0 ? Long.MAX_VALUE : r;
    }
}
