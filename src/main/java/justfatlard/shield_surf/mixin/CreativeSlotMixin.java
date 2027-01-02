package justfatlard.shield_surf.mixin;

import justfatlard.shield_surf.Hands;
import net.minecraft.network.protocol.game.ServerboundSetCreativeModeSlotPacket;
import net.minecraft.server.network.ServerGamePacketListenerImpl;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

@Mixin(ServerGamePacketListenerImpl.class)
public abstract class CreativeSlotMixin {

	@Inject(method = "handleSetCreativeModeSlot", at = @At("HEAD"))
	private void shieldSurf$seenAgain(ServerboundSetCreativeModeSlotPacket packet, CallbackInfo ci) {
		Hands.seenAgain(packet.itemStack());
	}
}
