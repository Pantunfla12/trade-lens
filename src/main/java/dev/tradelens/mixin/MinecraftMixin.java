package dev.tradelens.mixin;

import dev.tradelens.client.Tracking;
import net.minecraft.client.Minecraft;
import net.minecraft.world.entity.Entity;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

/** Makes the tracked villager glow (outline through walls) for this player only. */
@Mixin(Minecraft.class)
public abstract class MinecraftMixin {
    @Inject(method = "shouldEntityAppearGlowing", at = @At("HEAD"), cancellable = true)
    private void tradelens$glowTrackedVillager(Entity entity, CallbackInfoReturnable<Boolean> cir) {
        if (Tracking.isTracked(entity)) {
            cir.setReturnValue(true);
        }
    }
}
