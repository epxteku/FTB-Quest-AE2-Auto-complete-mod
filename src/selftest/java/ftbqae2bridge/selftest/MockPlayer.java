package ftbqae2bridge.selftest;

import com.mojang.authlib.GameProfile;
import io.netty.channel.embedded.EmbeddedChannel;
import net.minecraft.core.BlockPos;
import net.minecraft.network.Connection;
import net.minecraft.network.protocol.PacketFlow;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;

import java.util.UUID;

/**
 * Same approach as vanilla's GameTestHelper#makeMockServerPlayerInLevel: a real (non-FakePlayer) ServerPlayer with a
 * channel-less connection, added through PlayerList#placeNewPlayer so login events fire (FTB Teams creates the
 * player's team, FTB Quests its team data).
 */
final class MockPlayer {
    private MockPlayer() {
    }

    static ServerPlayer create(ServerLevel level, BlockPos pos) {
        return create(level, pos, "bridge_selftest");
    }

    static ServerPlayer create(ServerLevel level, BlockPos pos, String name) {
        ServerPlayer player = new ServerPlayer(level.getServer(), level, new GameProfile(UUID.randomUUID(), name)) {
            @Override
            public boolean isSpectator() {
                return false;
            }

            @Override
            public boolean isCreative() {
                return false;
            }
        };
        Connection connection = new Connection(PacketFlow.SERVERBOUND);
        // Forge's PlayerList#placeNewPlayer touches connection.channel(); an EmbeddedChannel gives it one.
        // Outgoing packets just pile up in the embedded channel's outbound queue.
        new EmbeddedChannel(connection);
        level.getServer().getPlayerList().placeNewPlayer(connection, player);
        player.teleportTo(level, pos.getX() + 0.5, pos.getY(), pos.getZ() + 0.5, 0, 0);
        return player;
    }
}
