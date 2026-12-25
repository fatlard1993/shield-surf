package justfatlard.shield_surf;

import it.unimi.dsi.fastutil.longs.LongIterator;
import it.unimi.dsi.fastutil.longs.LongOpenHashSet;
import it.unimi.dsi.fastutil.longs.LongSet;
import net.minecraft.core.BlockPos;
import net.minecraft.network.protocol.game.ClientboundBlockUpdatePacket;
import net.minecraft.network.protocol.game.ClientboundStopSoundPacket;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundSource;
import net.minecraft.tags.FluidTags;
import net.minecraft.util.Mth;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.properties.BlockStateProperties;
import net.minecraft.world.phys.Vec3;

/**
 * What holds one rider up on water: barriers full of water, laid over the water round them and ahead
 * of them on their own client and nowhere else.
 *
 * <p>The rider's client moves them, and nothing the server can say to it makes water bear weight. A
 * waterlogged barrier does, and is drawn as the water it stands in for. The world itself never
 * changes, so nobody else walks on it, and what is no longer under the rider is sent as it really is.
 */
final class Wake {
	/** Water laid this far to every side of the rider's path. */
	private static final int BERTH = 2;
	/** Ticks of travel laid ahead over and above the connection's round trip. */
	private static final int TICKS_AHEAD = 3;
	/** Never further ahead than this: past it a rider has outrun the lead. */
	private static final double MOST_AHEAD = 12.0;
	/** How far under a rider in the air water is looked for, and under one on the ground. */
	private static final int DEPTH_IN_AIR = 8;
	private static final int DEPTH_ON_GROUND = 2;

	private static final BlockState FOOTING = Blocks.BARRIER.defaultBlockState().setValue(BlockStateProperties.WATERLOGGED, true);

	private ServerLevel level;
	private LongSet laid = new LongOpenHashSet();

	/** Lay the water under the rider and where they are about to be, and take up what they have left. */
	void lay(ServerPlayer player, int ticksOfLag) {
		if (player.level() != level) {
			// Their client dropped the old world, and what was laid in it, on the way out.
			laid.clear();
			level = player.level();
		}
		Vec3 motion = player.getKnownMovement();
		Vec3 ahead = new Vec3(motion.x, 0, motion.z).scale(ticksOfLag + TICKS_AHEAD);
		double far = ahead.length();
		if (far > MOST_AHEAD) ahead = ahead.scale(MOST_AHEAD / far);
		int steps = Mth.ceil(Math.min(far, MOST_AHEAD));
		int depth = player.onGround() || bears(player) ? DEPTH_ON_GROUND : DEPTH_IN_AIR;

		LongSet columns = new LongOpenHashSet();
		for (int step = 0; step <= steps; step++) {
			Vec3 at = steps == 0 ? player.position() : player.position().add(ahead.scale((double) step / steps));
			int x = Mth.floor(at.x), z = Mth.floor(at.z);
			for (int dx = -BERTH; dx <= BERTH; dx++) for (int dz = -BERTH; dz <= BERTH; dz++) columns.add(BlockPos.asLong(x + dx, 0, z + dz));
		}
		LongSet wanted = new LongOpenHashSet();
		int feet = Mth.floor(player.getY() - 1.0E-3);
		for (LongIterator each = columns.iterator(); each.hasNext(); ) {
			long column = each.nextLong();
			BlockPos surface = surface(BlockPos.getX(column), feet, BlockPos.getZ(column), depth);
			if (surface != null) wanted.add(surface.asLong());
		}

		for (LongIterator each = wanted.iterator(); each.hasNext(); ) {
			long pos = each.nextLong();
			if (!laid.contains(pos)) player.connection.send(new ClientboundBlockUpdatePacket(BlockPos.of(pos), FOOTING));
		}
		for (LongIterator each = laid.iterator(); each.hasNext(); ) {
			long pos = each.nextLong();
			if (!wanted.contains(pos)) player.connection.send(new ClientboundBlockUpdatePacket(level, BlockPos.of(pos)));
		}
		laid = wanted;

		if (surface(player.getBlockX(), feet, player.getBlockZ(), depth) != null) {
			// Water still breaks a fall, though their client says they landed on something.
			player.resetFallDistance();
			// The server finds nothing under them, and would send the real water back to put them right.
			player.verticalCollisionBelow = true;
		}
		if (bears(player)) {
			// A barrier sounds like stone underfoot, and only this client hears it.
			FOOTING.getSounds(level).stepSound().ifPresent(step ->
				player.connection.send(new ClientboundStopSoundPacket(step.value().location(), SoundSource.PLAYERS)));
		}
	}

	/**
	 * Whether the rider is standing on what was laid. The server's own {@code onGround} cannot say: it
	 * plays their movement out for itself between packets, in a world where they sink.
	 */
	boolean bears(ServerPlayer player) {
		int under = Mth.floor(player.getY() - 1.0E-3);
		return player.getY() - (under + 1) < 1.0E-3 && laid.contains(BlockPos.asLong(player.getBlockX(), under, player.getBlockZ()));
	}

	/** Give the rider's client its water back. */
	void lift(ServerPlayer player) {
		if (player.level() == level) {
			for (LongIterator each = laid.iterator(); each.hasNext(); ) {
				player.connection.send(new ClientboundBlockUpdatePacket(level, BlockPos.of(each.nextLong())));
			}
		}
		laid.clear();
	}

	/** The top of open, level water in this column, no higher than their feet, with nothing solid over it. */
	private BlockPos surface(int x, int feet, int z, int depth) {
		BlockPos.MutableBlockPos at = new BlockPos.MutableBlockPos(x, feet + 1, z);
		if (!level.isLoaded(at) || level.getFluidState(at).is(FluidTags.WATER)) return null;
		for (int down = 0; down < depth; down++) {
			at.setY(feet - down);
			BlockState state = level.getBlockState(at);
			if (!state.getCollisionShape(level, at).isEmpty()) return null;
			if (state.getFluidState().is(FluidTags.WATER)) return state.getFluidState().getAmount() == 8 ? at.immutable() : null;
			if (!state.getFluidState().isEmpty()) return null;
		}
		return null;
	}
}
