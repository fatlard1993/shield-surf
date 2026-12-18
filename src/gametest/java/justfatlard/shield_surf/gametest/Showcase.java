package justfatlard.shield_surf.gametest;

import java.lang.reflect.Method;

import com.mojang.math.Transformation;
import justfatlard.pandorical.gametest.Pictures;
import justfatlard.shield_surf.Boards;
import net.fabricmc.fabric.api.client.gametest.v1.FabricClientGameTest;
import net.fabricmc.fabric.api.client.gametest.v1.context.ClientGameTestContext;
import net.fabricmc.fabric.api.client.gametest.v1.context.TestServerConnection;
import net.fabricmc.fabric.api.client.gametest.v1.context.TestServerContext;
import net.fabricmc.fabric.api.client.gametest.v1.context.TestSingleplayerContext;
import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.entity.Display;
import net.minecraft.world.entity.EntityTypes;
import net.minecraft.world.entity.decoration.Mannequin;
import net.minecraft.world.item.ItemDisplayContext;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.levelgen.Heightmap;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;

/**
 * The picture for the readme and the mod page: a rider crouched on a shield partway down a hillside,
 * seen from the side as everyone watching a ride sees one.
 *
 * <p>The test's one player is the camera, and a camera cannot watch itself from the side. So the
 * rider is a mannequin crouched as a rider crouches, and the board under it is the one this mod lays
 * for onlookers: a shield face up, posed by the mod's own {@code Boards.pose} for a crouching rider.
 */
public final class Showcase implements FabricClientGameTest {
	private static final long SEED = 20261005L;
	/** How far down the slope is measured, and how far round spawn a top is looked for. */
	private static final int RUN = 24;
	private static final int SEARCH = 160;
	/** Less fall than this over the run reads as flat ground in a picture. */
	private static final int MIN_DROP = 10;
	/** How high a crouching rider is drawn, which is how far down the board hangs: Boards' own figure. */
	private static final float CROUCHING = 1.5F;

	@Override
	public void runTest(ClientGameTestContext context) {
		// Only a picture comes of this, so without -Ppictures its world is not built at all.
		if (!Pictures.wanted()) return;
		try (TestSingleplayerContext world = Pictures.world(context, SEED)) {
			TestServerContext server = world.getServer();
			TestServerConnection connection = world.getConnection();
			Pictures.stage(context, server, Pictures.MORNING);

			// A long slope that only ever goes down, a block at a time, under open sky.
			int[] slope = server.computeOnServer(s -> {
				ServerLevel level = s.overworld();
				BlockPos spawn = connection.getServerPlayer().blockPosition();
				int[] best = null;
				int bestDrop = 0;
				for (int x = -SEARCH; x <= SEARCH; x += 8) for (int z = -SEARCH; z <= SEARCH; z += 8) {
					BlockPos top = Pictures.ground(level, spawn.getX() + x, spawn.getZ() + z);
					for (int d = 0; d < 8; d++) {
						double angle = Math.PI * 2 * d / 8;
						double dx = -Math.sin(angle), dz = Math.cos(angle);
						int last = top.getY(), drop = 0;
						boolean steady = true;
						for (int step = 1; step <= RUN && steady; step++) {
							BlockPos here = Pictures.ground(level, (int) Math.round(top.getX() + dx * step), (int) Math.round(top.getZ() + dz * step));
							BlockState under = level.getBlockState(here.below());
							if (here.getY() > last || last - here.getY() > 1 || !under.getFluidState().isEmpty() || !level.canSeeSky(here)
								|| level.getHeight(Heightmap.Types.MOTION_BLOCKING, here.getX(), here.getZ()) != here.getY()) steady = false;
							drop += last - here.getY();
							last = here.getY();
						}
						if (steady && drop > bestDrop) {
							bestDrop = drop;
							best = new int[] {top.getX(), top.getY(), top.getZ(), d * 45, drop};
						}
					}
				}
				return best;
			});
			if (slope == null || slope[4] < MIN_DROP) throw new AssertionError("no slope near spawn falling " + MIN_DROP + " blocks to ride down");
			System.out.println("[shield-surf showcase] slope at " + slope[0] + " " + slope[1] + " " + slope[2] + " facing " + slope[3] + ", dropping " + slope[4]);

			double yaw = Math.toRadians(slope[3]);
			double dx = -Math.sin(yaw), dz = Math.cos(yaw);
			// A third of the way down, so there is slope behind the rider and more of it ahead.
			Vec3 rider = server.computeOnServer(s -> {
				BlockPos at = Pictures.ground(s.overworld(), (int) Math.round(slope[0] + dx * RUN / 3), (int) Math.round(slope[2] + dz * RUN / 3));
				return Vec3.atBottomCenterOf(at);
			});
			server.runCommand("tp @a %d %d %d".formatted((int) rider.x, (int) rider.y + 30, (int) rider.z));
			Pictures.settle(context, connection);

			server.runOnServer(s -> {
				ServerLevel level = s.overworld();
				Mannequin mannequin = EntityTypes.MANNEQUIN.create(level, net.minecraft.world.entity.EntitySpawnReason.COMMAND);
				if (mannequin == null) throw new AssertionError("no mannequin");
				mannequin.snapTo(rider.x, rider.y, rider.z, slope[3], 0F);
				mannequin.setYHeadRot(slope[3]);
				mannequin.setYBodyRot(slope[3]);
				mannequin.setNoGravity(true);
				level.addFreshEntity(mannequin);
				s.getCommands().performPrefixedCommand(s.createCommandSourceStack(),
					"data merge entity %s {pose:\"crouching\",hide_description:1b,immovable:1b}".formatted(mannequin.getStringUUID()));

				Display.ItemDisplay board = new Display.ItemDisplay(EntityTypes.ITEM_DISPLAY, level);
				board.setPos(rider.x, rider.y + CROUCHING, rider.z);
				board.setYRot(slope[3]);
				board.getSlot(0).set(new ItemStack(Items.SHIELD));
				board.setItemTransform(ItemDisplayContext.NONE);
				board.setBillboardConstraints(Display.BillboardConstraints.FIXED);
				board.setTransformation(pose());
				board.startRiding(mannequin, true, false);
				level.addFreshEntity(board);
			});
			context.waitTicks(10);

			// From the side and above, square to the way down, somewhere the hill does not block.
			Vec3 at = rider.add(0, 0.8, 0);
			Vec3 from = server.computeOnServer(s -> Pictures.vantage(s.overworld(), at, 7, 2, slope[3] + 90));
			if (from == null) throw new AssertionError("nowhere to see the rider from");
			Pictures.look(server, from, at);
			Pictures.shoot(context, connection, "riding");
		}
	}

	/** The board's pose under a crouching rider, as the mod poses it for onlookers. */
	private static Transformation pose() {
		try {
			Method pose = Boards.class.getDeclaredMethod("pose", float.class);
			pose.setAccessible(true);
			return (Transformation) pose.invoke(null, CROUCHING);
		} catch (ReflectiveOperationException e) {
			throw new AssertionError("could not read the board's pose", e);
		}
	}
}
