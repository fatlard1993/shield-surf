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
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.entity.Display;
import net.minecraft.world.entity.EntitySpawnReason;
import net.minecraft.world.entity.EntityTypes;
import net.minecraft.world.entity.EquipmentSlot;
import net.minecraft.world.entity.animal.equine.Horse;
import net.minecraft.world.entity.decoration.Mannequin;
import net.minecraft.world.entity.vehicle.boat.AbstractBoat;
import net.minecraft.world.item.ItemDisplayContext;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.levelgen.Heightmap;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;

/**
 * The pictures for the readme and the mod page: a rider crouched on a shield partway down a hillside,
 * seen from the side as everyone watching a ride sees one, and the same rider towed behind a horse and
 * behind a boat.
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
	private static final float EAST = -90F;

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

			server.runOnServer(s -> sled(s, rider, slope[3]));
			context.waitTicks(10);

			// From the side and above, square to the way down, somewhere the hill does not block.
			Vec3 at = rider.add(0, 0.8, 0);
			Vec3 from = server.computeOnServer(s -> Pictures.vantage(s.overworld(), at, 7, 2, slope[3] + 90));
			if (from == null) throw new AssertionError("nowhere to see the rider from");
			Pictures.look(server, from, at);
			Pictures.shoot(context, connection, "riding");

			towed(context, server, connection);
			afloat(context, server, connection);
		}
	}

	/** The same rider on the flat, on a lead behind a horse somebody else is riding, across open snow. */
	private static void towed(ClientGameTestContext context, TestServerContext server, TestServerConnection connection) {
		BlockPos plain = server.computeOnServer(s -> {
			ServerLevel level = s.overworld();
			BlockPos snow = Pictures.near(level, connection.getServerPlayer().blockPosition(), "minecraft:snowy_plains");
			return snow == null ? null : Pictures.flattest(level, snow, "minecraft:snowy_plains", 96, 16);
		});
		if (plain == null) throw new AssertionError("no snowy plain to be towed across");
		server.runCommand("tp @a %d %d %d".formatted(plain.getX(), plain.getY() + 20, plain.getZ()));
		Pictures.settle(context, connection);

		Vec3[] at = server.computeOnServer(s -> {
			ServerLevel level = s.overworld();
			Pictures.clearAround(level, plain, 14, 12);
			// Which takes the snow up with the grass, so it is laid again, and the way they go made level.
			int floor = Pictures.ground(level, plain.getX(), plain.getZ()).getY();
			for (BlockPos column : BlockPos.betweenClosed(plain.offset(-14, 0, -14), plain.offset(14, 0, 14))) {
				boolean track = Math.abs(column.getX() - plain.getX()) <= 9 && Math.abs(column.getZ() - plain.getZ()) <= 4;
				if (track) {
					for (int y = floor; y < floor + 6; y++) level.setBlockAndUpdate(column.atY(y), Blocks.AIR.defaultBlockState());
					for (int y = floor - 3; y < floor; y++) level.setBlockAndUpdate(column.atY(y), Blocks.GRASS_BLOCK.defaultBlockState());
				}
				BlockPos top = Pictures.ground(level, column.getX(), column.getZ());
				if (level.getBlockState(top).isAir() && Blocks.SNOW.defaultBlockState().canSurvive(level, top)) level.setBlockAndUpdate(top, Blocks.SNOW.defaultBlockState());
			}
			Vec3 sled = Vec3.atBottomCenterOf(Pictures.ground(level, plain.getX() - 3, plain.getZ()));
			Vec3 ahead = Vec3.atBottomCenterOf(Pictures.ground(level, plain.getX() + 2, plain.getZ()));
			Mannequin rider = sled(s, sled, EAST);

			Horse horse = EntityTypes.HORSE.create(level, EntitySpawnReason.COMMAND);
			if (horse == null) throw new AssertionError("no horse");
			horse.snapTo(ahead.x, ahead.y, ahead.z, EAST, 0F);
			horse.setYHeadRot(EAST);
			horse.setYBodyRot(EAST);
			horse.setNoAi(true);
			horse.setTamed(true);
			horse.setItemSlot(EquipmentSlot.SADDLE, new ItemStack(Items.SADDLE));
			level.addFreshEntity(horse);
			mannequin(s, ahead, EAST, "standing").startRiding(horse, true, false);
			horse.setLeashedTo(rider, true);
			return new Vec3[] {sled, ahead};
		});
		context.waitTicks(40);

		Vec3 middle = at[0].add(at[1]).scale(0.5).add(0, 1, 0);
		Vec3 from = server.computeOnServer(s -> Pictures.vantage(s.overworld(), middle, 6, 1.5, 0));
		if (from == null) throw new AssertionError("nowhere to see the tow from");
		Pictures.look(server, from, middle);
		Pictures.settle(context, connection);
		Pictures.shoot(context, connection, "towed");
	}

	/** The same rider again, on open water behind a boat with somebody in it. */
	private static void afloat(ClientGameTestContext context, TestServerContext server, TestServerConnection connection) {
		BlockPos sea = server.computeOnServer(s -> {
			ServerLevel level = s.overworld();
			for (String biome : new String[] {"minecraft:lukewarm_ocean", "minecraft:warm_ocean", "minecraft:ocean", "minecraft:cold_ocean", "minecraft:deep_ocean"}) {
				BlockPos found = Pictures.near(level, connection.getServerPlayer().blockPosition(), biome);
				if (found != null) return found.atY(level.getSeaLevel());
			}
			return null;
		});
		if (sea == null) throw new AssertionError("no sea to be towed across");
		server.runCommand("tp @a %d %d %d".formatted(sea.getX(), sea.getY() + 15, sea.getZ()));
		Pictures.settle(context, connection);

		Vec3 rider = Vec3.atBottomCenterOf(sea);
		Vec3 ahead = rider.add(5, 0, 0);
		server.runOnServer(s -> {
			ServerLevel level = s.overworld();
			for (Vec3 at : new Vec3[] {rider, ahead}) {
				BlockPos under = BlockPos.containing(at).below();
				if (!level.getBlockState(under).is(Blocks.WATER)) throw new AssertionError("no open water at " + under + ": " + level.getBlockState(under));
			}
			Mannequin surfer = sled(s, rider, EAST);
			AbstractBoat boat = EntityTypes.OAK_BOAT.create(level, EntitySpawnReason.COMMAND);
			if (boat == null) throw new AssertionError("no boat");
			boat.snapTo(ahead.x, ahead.y - 0.45, ahead.z, EAST, 0F);
			level.addFreshEntity(boat);
			mannequin(s, ahead, EAST, "standing").startRiding(boat, true, false);
			boat.setLeashedTo(surfer, true);
		});
		context.waitTicks(40);

		Vec3 middle = rider.add(ahead).scale(0.5).add(0, 0.7, 0);
		Pictures.look(server, middle.add(-1.5, 2, 6), middle);
		Pictures.settle(context, connection);
		Pictures.shoot(context, connection, "afloat");
	}

	/** Somebody crouched on a shield at a spot, as everyone watching a ride sees them. */
	private static Mannequin sled(MinecraftServer server, Vec3 at, float yaw) {
		ServerLevel level = server.overworld();
		Mannequin rider = mannequin(server, at, yaw, "crouching");
		Display.ItemDisplay board = new Display.ItemDisplay(EntityTypes.ITEM_DISPLAY, level);
		board.setPos(at.x, at.y + CROUCHING, at.z);
		board.setYRot(yaw);
		board.getSlot(0).set(new ItemStack(Items.SHIELD));
		board.setItemTransform(ItemDisplayContext.NONE);
		board.setBillboardConstraints(Display.BillboardConstraints.FIXED);
		board.setTransformation(pose());
		board.startRiding(rider, true, false);
		level.addFreshEntity(board);
		return rider;
	}

	private static Mannequin mannequin(MinecraftServer server, Vec3 at, float yaw, String pose) {
		ServerLevel level = server.overworld();
		Mannequin mannequin = EntityTypes.MANNEQUIN.create(level, EntitySpawnReason.COMMAND);
		if (mannequin == null) throw new AssertionError("no mannequin");
		mannequin.snapTo(at.x, at.y, at.z, yaw, 0F);
		mannequin.setYHeadRot(yaw);
		mannequin.setYBodyRot(yaw);
		mannequin.setNoGravity(true);
		level.addFreshEntity(mannequin);
		server.getCommands().performPrefixedCommand(server.createCommandSourceStack(),
			"data merge entity %s {pose:\"%s\",hide_description:1b,immovable:1b}".formatted(mannequin.getStringUUID(), pose));
		return mannequin;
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
