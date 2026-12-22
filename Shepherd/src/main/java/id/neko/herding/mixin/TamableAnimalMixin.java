package id.neko.herding.mixin;

import id.neko.herding.HerdingMod;
import net.minecraft.world.entity.TamableAnimal;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

/** Anjing yang sedang bertugas tidak mengikuti / teleport ke pemilik. */
@Mixin(TamableAnimal.class)
public class TamableAnimalMixin {
	@Inject(method = "unableToMoveToOwner", at = @At("HEAD"), cancellable = true)
	private void herding$stayOnDuty(CallbackInfoReturnable<Boolean> cir) {
		if (HerdingMod.onDuty((TamableAnimal) (Object) this)) cir.setReturnValue(true);
	}
}
