package dev.intrapersonal.seedmath.mixin;

import dev.intrapersonal.seedmath.SeedMath;
import java.util.Map;
import net.minecraft.client.gui.components.debug.DebugScreenEntryList;
import net.minecraft.client.gui.components.debug.DebugScreenEntryStatus;
import net.minecraft.resources.Identifier;
import org.spongepowered.asm.mixin.Final;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

@Mixin(DebugScreenEntryList.class)
public class DebugScreenEntryListMixin {

    @Shadow
    @Final
    private Map<Identifier, DebugScreenEntryStatus> allStatuses;

    @Inject(method = "rebuildCurrentList", at = @At("HEAD"))
    private void seedmath$showByDefault(CallbackInfo ci) {
        allStatuses.putIfAbsent(SeedMath.DEBUG_ENTRY, DebugScreenEntryStatus.IN_OVERLAY);
    }
}
