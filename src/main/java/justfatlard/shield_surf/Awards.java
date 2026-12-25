package justfatlard.shield_surf;

import net.minecraft.advancements.AdvancementHolder;
import net.minecraft.advancements.AdvancementProgress;
import net.minecraft.resources.Identifier;
import net.minecraft.server.level.ServerPlayer;

/** The advancements this mod hands out. */
public final class Awards {
	private Awards() {}

	public static void longRide(ServerPlayer player) {
		award(player, "shield_surfer");
	}

	public static void longTow(ServerPlayer player) {
		award(player, "sleigh_ride");
	}

	public static void wornThrough(ServerPlayer player) {
		award(player, "worn_through");
	}

	private static void award(ServerPlayer player, String path) {
		if (player.level().getServer() == null) return;
		AdvancementHolder holder = player.level().getServer().getAdvancements()
			.get(Identifier.fromNamespaceAndPath(ShieldSurf.MOD_ID, path));
		if (holder == null) return;

		AdvancementProgress progress = player.getAdvancements().getOrStartProgress(holder);
		if (progress.isDone()) return;
		for (String criterion : progress.getRemainingCriteria()) {
			player.getAdvancements().award(holder, criterion);
		}
	}
}
