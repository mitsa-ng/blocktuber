package io.github.mitsang.blocktuberhud.mixin.client;

import io.github.mitsang.blocktuberhud.client.PoseOverride;
import net.minecraft.client.model.HumanoidModel;
import net.minecraft.client.renderer.entity.state.HumanoidRenderState;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

@Mixin(HumanoidModel.class)
abstract class HumanoidModelMixin {
	@Inject(method = "setupAnim(Lnet/minecraft/client/renderer/entity/state/HumanoidRenderState;)V", at = @At("RETURN"))
	private void blocktuberhud$pose(HumanoidRenderState state, CallbackInfo ci) {
		PoseOverride.apply(state, (HumanoidModel<?>) (Object) this);
	}
}
