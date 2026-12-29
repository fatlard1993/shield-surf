package justfatlard.shield_surf.gametest;

import justfatlard.shield_surf.Rides;
import net.fabricmc.fabric.api.client.gametest.v1.FabricClientGameTest;
import net.fabricmc.fabric.api.client.gametest.v1.context.ClientGameTestContext;
import net.fabricmc.fabric.api.client.gametest.v1.context.TestSingleplayerContext;
import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.server.level.TicketType;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.ChunkPos;
import net.minecraft.world.phys.Vec3;

/** A player standing where the land is still on its way is no reason for the server to stop and make it. */
public final class NoWaitForLand implements FabricClientGameTest {

	private static final int UNMADE = 100_000;

	@Override
	public void runTest(ClientGameTestContext context) {
		if (!"full".equals(System.getProperty("pandorical.test.level", "smoke"))) return;

		try (TestSingleplayerContext world = context.worldBuilder().create()) {
			world.getConnection().waitForChunksRender();
			world.getServer().runOnServer(server -> {
				ServerPlayer player = world.getConnection().getServerPlayer();
				ServerLevel level = player.level();
				Vec3 home = player.position();
				BlockPos far = player.blockPosition().offset(UNMADE, 0, 0);
				boolean made;
				player.setItemInHand(InteractionHand.OFF_HAND, new ItemStack(Items.SHIELD));
				player.startUsingItem(InteractionHand.OFF_HAND);
				player.setOnGround(false);
				Rides.tick(server);
				if (!Rides.riding(player.getUUID())) throw new AssertionError("nobody rides the shield, so this shows nothing");
				player.setKnownMovement(new Vec3(0.6, 0, 0));
				try {
					player.setPos(Vec3.atBottomCenterOf(far));
					player.setOnGround(true);
					level.getChunkSource().addTicketWithRadius(TicketType.PORTAL, ChunkPos.containing(far), 1);
					level.getChunkSource().tick(() -> false, false);
					if (!level.hasChunkAt(far) || level.getChunkSource().getChunkNow(far.getX() >> 4, far.getZ() >> 4) != null) throw new AssertionError("the land is not on its way, so this shows nothing");
					Rides.tick(server);
					made = level.getChunkSource().getChunkNow(far.getX() >> 4, far.getZ() >> 4) != null;
				} finally {
					level.getChunkSource().removeTicketWithRadius(TicketType.PORTAL, ChunkPos.containing(far), 1);
					player.setPos(home);
				}
				if (made) throw new AssertionError("the server stopped to make the land under a player");
			});
		}
		System.out.println("[shield-surf test] PASSED NoWaitForLand");
	}
}
