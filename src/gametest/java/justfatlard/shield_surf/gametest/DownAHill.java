package justfatlard.shield_surf.gametest;

import justfatlard.pandorical.gametest.Smoke;
import justfatlard.shield_surf.Rides;
import net.fabricmc.fabric.api.client.gametest.v1.FabricClientGameTest;
import net.fabricmc.fabric.api.client.gametest.v1.context.ClientGameTestContext;
import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.block.Blocks;

/**
 * A drop too small to hurt still pays out its speed, and a hillside of one-block steps is ridden to the
 * bottom, faster than it was begun. The speeds are the rider's own client's, which is what moves them:
 * a fall that hurts has the game send them their speed anyway, and hides whether the ride did.
 */
public final class DownAHill implements FabricClientGameTest {
	private static final double SET_OFF = 0.3;
	private static final int STEPS = 15;

	@Override
	public void runTest(ClientGameTestContext context) {
		Smoke.run(context, "shield-surf", session -> {
			mount(session, 3.5);
			double before = 0, after = 0;
			for (int tick = 0, down = 0; tick < 60 && down < 5; tick++) {
				session.waitTicks(1);
				double[] now = speedAndGround(session);
				if (now[1] == 0 && down == 0) before = now[0];
				else {
					down++;
					after = Math.max(after, now[0]);
				}
			}
			unhurt(session);
			if (after < before + 0.2) throw new AssertionError("a drop of three blocks took the rider from " + before + " to " + after);
			session.context().getInput().releaseKey(options -> options.keyUse);
			session.waitTicks(15);

			double[] foot = new double[1];
			session.onServer(server -> {
				ServerPlayer player = session.player();
				BlockPos at = player.blockPosition();
				foot[0] = at.getY();
				for (int x = -2; x < STEPS * 2; x++) for (int z = -2; z <= 2; z++) for (int y = 0; y < STEPS - Math.max(0, x) / 2; y++) {
					player.level().setBlockAndUpdate(at.offset(x, y, z), Blocks.STONE.defaultBlockState());
				}
				player.teleportTo(at.getX() + 0.5, at.getY() + STEPS, at.getZ() + 0.5);
			});
			session.waitTicks(5);
			mount(session, 1.2);
			double top = 0;
			for (int tick = 0; tick < 160; tick++) {
				session.waitTicks(1);
				top = Math.max(top, speedAndGround(session)[0]);
			}
			unhurt(session);
			double y = session.context().computeOnClient(client -> client.player.getY());
			if (y > foot[0] + 0.1) throw new AssertionError("the ride down " + STEPS + " steps stopped " + (y - foot[0]) + " blocks short of the bottom");
			if (top < SET_OFF * 1.5) throw new AssertionError("a hillside took the rider no faster than " + top);
			session.context().getInput().releaseKey(options -> options.keyUse);
			System.out.printf("[shield-surf test] PASSED DownAHill: %.2f to %.2f off a ledge, %.2f at most down the hill%n", before, after, top);
		});
	}

	/** Lifted this far, shield up and riding, and set off along. */
	private static void mount(Smoke.Session session, double lift) {
		session.onServer(server -> {
			ServerPlayer player = session.player();
			player.setItemInHand(InteractionHand.MAIN_HAND, new ItemStack(Items.SHIELD));
			player.setHealth(player.getMaxHealth());
			player.teleportTo(player.getX(), player.getY() + lift, player.getZ());
		});
		session.waitTicks(1);
		session.context().getInput().holdKey(options -> options.keyUse);
		boolean[] riding = new boolean[1];
		for (int tick = 0; tick < 12 && !riding[0]; tick++) {
			session.waitTicks(1);
			session.onServer(server -> riding[0] = Rides.riding(session.player().getUUID()));
		}
		if (!riding[0]) throw new AssertionError("a shield raised in the air did not start a ride");
		session.context().runOnClient(client -> client.player.setDeltaMovement(SET_OFF, client.player.getDeltaMovement().y, 0));
	}

	private static double[] speedAndGround(Smoke.Session session) {
		return session.context().computeOnClient(client ->
			new double[] {client.player.getDeltaMovement().horizontalDistance(), client.player.onGround() ? 1 : 0});
	}

	private static void unhurt(Smoke.Session session) {
		session.onServer(server -> {
			if (session.player().getHealth() < session.player().getMaxHealth()) throw new AssertionError("the fall hurt: the scene is wrong");
		});
	}
}
