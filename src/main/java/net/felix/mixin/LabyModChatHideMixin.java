package net.felix.mixin;

import net.felix.utilities.Overall.starforged.StarforgedAnimationUtility;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Pseudo;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

/**
 * LabyMod replaces the vanilla chat with its own "advanced chat" overlay, so {@link AnimationChatHideMixin} does not
 * reach it. LabyMod renders that overlay (in game and behind screens) only while {@code isVisible()} is true, so it is
 * reported as invisible during the animations. Skipped without LabyMod ({@code @Pseudo}, not required).
 */
@Pseudo
@Mixin(targets = "net.labymod.core.client.gui.screen.activity.activities.ingame.chat.ChatOverlay", remap = false)
public class LabyModChatHideMixin {

    @Inject(method = "isVisible", at = @At("HEAD"), cancellable = true, require = 0)
    private void cclive$hideChatDuringAnimation(CallbackInfoReturnable<Boolean> cir) {
        if (StarforgedAnimationUtility.isChatHidden()) {
            cir.setReturnValue(false);
        }
    }
}
