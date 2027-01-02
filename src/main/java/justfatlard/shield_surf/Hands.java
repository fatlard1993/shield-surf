package justfatlard.shield_surf;

import com.mojang.datafixers.util.Pair;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;
import net.minecraft.core.component.DataComponents;
import net.minecraft.network.protocol.Packet;
import net.minecraft.network.protocol.game.ClientGamePacketListener;
import net.minecraft.network.protocol.game.ClientboundBundlePacket;
import net.minecraft.network.protocol.game.ClientboundContainerSetContentPacket;
import net.minecraft.network.protocol.game.ClientboundContainerSetSlotPacket;
import net.minecraft.network.protocol.game.ClientboundSetEquipmentPacket;
import net.minecraft.network.protocol.game.ClientboundSetPlayerInventoryPacket;
import net.minecraft.resources.Identifier;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.entity.EquipmentSlot;
import net.minecraft.world.entity.player.Inventory;
import net.minecraft.world.item.ItemStack;

/**
 * The shield a rider stands on is not also in their hand: while they ride, everyone's game is told
 * it looks like nothing there. The real shield is never touched, only what is said of it on the way
 * out, so a server that stops mid-ride leaves no shield that cannot be seen.
 */
public final class Hands {
	private Hands() {}

	/** The game's own model for nothing, which every client has. */
	private static final Identifier UNSEEN = Identifier.withDefaultNamespace("air");
	/** Where the inventory's own screen keeps its hotbar and its off hand. */
	private static final int HOTBAR = 36, OFF_HAND = 45;

	private record Empty(EquipmentSlot hand, int slot) {
		int menuSlot() {
			return slot == Inventory.SLOT_OFFHAND ? OFF_HAND : HOTBAR + slot;
		}
	}

	private static final Map<Integer, Empty> riding = new ConcurrentHashMap<>();

	static void empty(ServerPlayer player) {
		boolean off = player.getUsedItemHand() == InteractionHand.OFF_HAND;
		Empty empty = new Empty(off ? EquipmentSlot.OFFHAND : EquipmentSlot.MAINHAND,
			off ? Inventory.SLOT_OFFHAND : player.getInventory().getSelectedSlot());
		riding.put(player.getId(), empty);
		show(player, empty);
	}

	static void fill(ServerPlayer player) {
		Empty empty = riding.remove(player.getId());
		if (empty != null) show(player, empty);
	}

	static void clear() {
		riding.clear();
	}

	private static void show(ServerPlayer player, Empty empty) {
		player.connection.send(new ClientboundSetPlayerInventoryPacket(empty.slot, player.getInventory().getItem(empty.slot).copy()));
		player.level().getChunkSource().sendToTrackingPlayers(player,
			new ClientboundSetEquipmentPacket(player.getId(), List.of(Pair.of(empty.hand, player.getItemBySlot(empty.hand).copy()))));
	}

	/** What is sent to this player in place of {@code packet}: itself, unless it shows a ridden shield in a hand. */
	@SuppressWarnings("unchecked")
	public static Packet<?> told(ServerPlayer to, Packet<?> packet) {
		if (riding.isEmpty()) return packet;

		if (packet instanceof ClientboundBundlePacket bundle) {
			List<Packet<? super ClientGamePacketListener>> told = new ArrayList<>();
			boolean changed = false;
			for (Packet<? super ClientGamePacketListener> each : bundle.subPackets()) {
				Packet<?> now = told(to, each);
				changed |= now != each;
				told.add((Packet<? super ClientGamePacketListener>) now);
			}
			return changed ? new ClientboundBundlePacket(told) : packet;
		}
		if (packet instanceof ClientboundSetEquipmentPacket worn) {
			Empty empty = riding.get(worn.getEntity());
			if (empty == null) return packet;
			return new ClientboundSetEquipmentPacket(worn.getEntity(), worn.getSlots().stream()
				.map(slot -> slot.getFirst() == empty.hand ? Pair.of(slot.getFirst(), unseen(slot.getSecond())) : slot).toList());
		}

		Empty own = riding.get(to.getId());
		if (own == null) return packet;
		if (packet instanceof ClientboundSetPlayerInventoryPacket set && set.slot() == own.slot) {
			return new ClientboundSetPlayerInventoryPacket(set.slot(), unseen(set.contents()));
		}
		if (packet instanceof ClientboundContainerSetSlotPacket set && set.getContainerId() == 0 && set.getSlot() == own.menuSlot()) {
			return new ClientboundContainerSetSlotPacket(0, set.getStateId(), set.getSlot(), unseen(set.getItem()));
		}
		if (packet instanceof ClientboundContainerSetContentPacket set && set.containerId() == 0 && set.items().size() > own.menuSlot()) {
			List<ItemStack> items = new ArrayList<>(set.items());
			items.set(own.menuSlot(), unseen(items.get(own.menuSlot())));
			return new ClientboundContainerSetContentPacket(0, set.stateId(), items, set.carriedItem());
		}
		return packet;
	}

	private static ItemStack unseen(ItemStack stack) {
		if (!stack.has(DataComponents.BLOCKS_ATTACKS)) return stack;
		ItemStack unseen = stack.copy();
		unseen.set(DataComponents.ITEM_MODEL, UNSEEN);
		return unseen;
	}

	/** A creative player's game hands items back as it was told they are: a shield comes back to be seen. */
	public static void seenAgain(ItemStack stack) {
		if (!stack.has(DataComponents.BLOCKS_ATTACKS) || !UNSEEN.equals(stack.get(DataComponents.ITEM_MODEL))) return;
		stack.set(DataComponents.ITEM_MODEL, new ItemStack(stack.getItem()).get(DataComponents.ITEM_MODEL));
	}
}
