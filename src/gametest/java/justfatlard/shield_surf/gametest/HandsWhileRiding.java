package justfatlard.shield_surf.gametest;

import com.mojang.datafixers.util.Pair;
import java.util.List;
import justfatlard.pandorical.gametest.Smoke;
import justfatlard.shield_surf.Hands;
import justfatlard.shield_surf.Rides;
import net.fabricmc.fabric.api.client.gametest.v1.FabricClientGameTest;
import net.fabricmc.fabric.api.client.gametest.v1.context.ClientGameTestContext;
import net.minecraft.client.CameraType;
import net.minecraft.core.component.DataComponents;
import net.minecraft.network.protocol.game.ClientboundBundlePacket;
import net.minecraft.network.protocol.game.ClientboundSetEquipmentPacket;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.entity.EquipmentSlot;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;

/**
 * The shield under a rider's feet is not in their hand as well, in either hand: not as their own game
 * shows it, not once it has worn mid-ride, and not as anyone watching is told. The shield itself is
 * never marked, and is in the hand again when the ride is over.
 */
public final class HandsWhileRiding implements FabricClientGameTest {
	private static final String UNSEEN = "minecraft:air", SHIELD = "minecraft:shield";

	@Override
	public void runTest(ClientGameTestContext context) {
		Smoke.run(context, "shield-surf", session -> {
			for (InteractionHand hand : InteractionHand.values()) ride(session, hand);
		});
	}

	private static void ride(Smoke.Session session, InteractionHand hand) {
		ClientGameTestContext context = session.context();
		EquipmentSlot slot = hand == InteractionHand.MAIN_HAND ? EquipmentSlot.MAINHAND : EquipmentSlot.OFFHAND;
		session.onServer(server -> {
			ServerPlayer player = session.player();
			player.setItemInHand(InteractionHand.MAIN_HAND, ItemStack.EMPTY);
			player.setItemInHand(hand, new ItemStack(Items.SHIELD));
			player.teleportTo(player.getX(), player.getY() + 12, player.getZ());
		});
		session.waitTicks(3);
		context.runOnClient(client -> client.player.setXRot(20));
		looks(session, hand, SHIELD, "before the ride");
		context.getInput().holdKey(options -> options.keyUse);
		session.waitTicks(9);
		looks(session, hand, UNSEEN, "riding");
		if (hand == InteractionHand.MAIN_HAND) {
			context.takeScreenshot("riding-own-view");
			context.runOnClient(client -> client.options.setCameraType(CameraType.THIRD_PERSON_BACK));
			session.waitTicks(1);
			context.takeScreenshot("riding-from-behind");
			context.runOnClient(client -> client.options.setCameraType(CameraType.FIRST_PERSON));
		}
		session.onServer(server -> {
			ServerPlayer player = session.player();
			ItemStack shield = player.getItemInHand(hand);
			if (!SHIELD.equals(model(shield))) throw new AssertionError("the real shield was marked: " + model(shield));
			shield.setDamageValue(shield.getDamageValue() + 1);

			var worn = new ClientboundSetEquipmentPacket(player.getId(), List.of(Pair.of(slot, shield.copy())));
			told(Hands.told(player, worn), UNSEEN);
			told(((ClientboundBundlePacket) Hands.told(player, new ClientboundBundlePacket(List.of(worn)))).subPackets().iterator().next(), UNSEEN);
			told(Hands.told(player, new ClientboundSetEquipmentPacket(player.getId() + 1, worn.getSlots())), SHIELD);

			ItemStack handedBack = ((ClientboundSetEquipmentPacket) Hands.told(player, worn)).getSlots().getFirst().getSecond();
			Hands.seenAgain(handedBack);
			if (!ItemStack.matches(handedBack, shield)) throw new AssertionError("a shield a creative player's game hands back is not the shield it was");
		});
		session.waitTicks(3);
		boolean[] riding = new boolean[1];
		session.onServer(server -> riding[0] = Rides.riding(session.player().getUUID()));
		if (!riding[0]) throw new AssertionError("the ride ended before the worn shield could be looked at");
		int damage = context.computeOnClient(client -> client.player.getItemInHand(hand).getDamageValue());
		if (damage != 1) throw new AssertionError("the rider's game never heard the shield had worn: " + damage);
		looks(session, hand, UNSEEN, "worn mid-ride");

		context.getInput().releaseKey(options -> options.keyUse);
		session.waitTicks(5);
		looks(session, hand, SHIELD, "after the ride");
		session.onServer(server -> {
			ServerPlayer player = session.player();
			told(Hands.told(player, new ClientboundSetEquipmentPacket(player.getId(), List.of(Pair.of(slot, player.getItemInHand(hand).copy())))), SHIELD);
			player.setItemInHand(hand, ItemStack.EMPTY);
		});
		session.waitTicks(30);
	}

	private static void told(Object packet, String model) {
		String got = model(((ClientboundSetEquipmentPacket) packet).getSlots().getFirst().getSecond());
		if (!model.equals(got)) throw new AssertionError("someone watching is told the hand looks like " + got + ", not " + model);
	}

	private static void looks(Smoke.Session session, InteractionHand hand, String model, String when) {
		String got = session.context().computeOnClient(client -> model(client.player.getItemInHand(hand)));
		if (!model.equals(got)) throw new AssertionError(when + ", the " + hand + " looks like " + got + " and not " + model);
	}

	private static String model(ItemStack stack) {
		return String.valueOf(stack.get(DataComponents.ITEM_MODEL));
	}
}
