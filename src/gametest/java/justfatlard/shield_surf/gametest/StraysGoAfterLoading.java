package justfatlard.shield_surf.gametest;

import java.util.ArrayList;
import java.util.List;
import justfatlard.pandorical.gametest.Smoke;
import net.fabricmc.fabric.api.client.gametest.v1.FabricClientGameTest;
import net.fabricmc.fabric.api.client.gametest.v1.context.ClientGameTestContext;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.entity.Display;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EntityTypes;

/** A rider's board left in the world by a stop is taken away soon after it is read back, and never while the world is still taking it in. */
public final class StraysGoAfterLoading implements FabricClientGameTest {
	private static final String[] TAGS = {justfatlard.shield_surf.ShieldSurf.MOD_ID + ":board"};

	@Override
	public void runTest(ClientGameTestContext context) {
		Smoke.run(context, justfatlard.shield_surf.ShieldSurf.MOD_ID, session -> {
			List<Entity> strays = new ArrayList<>();
			session.onServer(server -> {
				ServerLevel level = server.overworld();
				for (String tag : TAGS) {
					Display.ItemDisplay stray = new Display.ItemDisplay(EntityTypes.ITEM_DISPLAY, level);
					stray.setPos(session.player().position().add(0, 3, 0));
					stray.addTag(tag);
					strays.add(stray);
					if (!level.addFreshEntity(stray)) throw new AssertionError("the world would not take " + tag + ": the scene is wrong");
					if (stray.isRemoved()) throw new AssertionError(tag + " was taken away while the world was still taking it in");
				}
			});
			session.waitTicks(5);
			session.onServer(server -> {
				for (Entity stray : strays) if (!stray.isRemoved()) throw new AssertionError(stray.entityTags() + " was left in the world");
			});
			System.out.println("[StraysGoAfterLoading] " + strays.size() + " strays gone, each after it was in the world");
		});
	}
}
