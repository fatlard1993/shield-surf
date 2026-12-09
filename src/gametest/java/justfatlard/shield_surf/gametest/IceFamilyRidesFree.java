package justfatlard.shield_surf.gametest;

import justfatlard.pandorical.gametest.Smoke;
import justfatlard.shield_surf.Rides;
import net.fabricmc.fabric.api.client.gametest.v1.FabricClientGameTest;
import net.fabricmc.fabric.api.client.gametest.v1.context.ClientGameTestContext;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;

/**
 * Every ice block a shield can be ridden across is free of wear, the slabs, stairs and walls cut from
 * packed ice bricks as much as the bricks themselves, while hard ground still scrapes. Asked of the
 * same rule the ride's wear tick asks, with the world's tags loaded.
 */
public final class IceFamilyRidesFree implements FabricClientGameTest {

	@Override
	public void runTest(ClientGameTestContext context) {
		Smoke.run(context, "shield-surf", session -> session.onServer(server -> {
			for (Block free : new Block[] {
				Blocks.ICE, Blocks.PACKED_ICE, Blocks.BLUE_ICE, Blocks.PACKED_ICE_BRICKS, Blocks.CHISELED_PACKED_ICE,
				Blocks.PACKED_ICE_BRICK_SLAB, Blocks.PACKED_ICE_BRICK_STAIRS, Blocks.PACKED_ICE_BRICK_WALL,
				Blocks.SAND, Blocks.SNOW_BLOCK,
			}) {
				if (Rides.scrapes(free.defaultBlockState())) throw new AssertionError(free + " wears a shield ridden over it");
			}
			for (Block hard : new Block[] {Blocks.STONE, Blocks.STONE_SLAB, Blocks.COBBLESTONE_STAIRS}) {
				if (!Rides.scrapes(hard.defaultBlockState())) throw new AssertionError(hard + " no longer wears a shield");
			}
		}));
	}
}
