package net.felix.mixin;

import net.felix.utilities.Overall.starforged.StarforgedAnimationUtility;
import net.minecraft.client.gui.Font;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.gui.components.ChatComponent;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/**
 * Hides the chat while the Sternengeschmiedet animation or the Lester call runs; for the Lester bait already
 * before it, otherwise the real smithing state message would give it away. Messages are kept and show again
 * when the animation ends or is skipped with Escape.
 */
@Mixin(ChatComponent.class)
public class AnimationChatHideMixin {

    @Inject(method = "extractRenderState", at = @At("HEAD"), cancellable = true)
    private void cclive$hideChatDuringAnimation(GuiGraphicsExtractor graphics, Font font, int ticks, int mouseX, int mouseY,
            ChatComponent.DisplayMode displayMode, boolean changeCursorOnInsertions, CallbackInfo ci) {
        if (StarforgedAnimationUtility.isChatHidden()) {
            ci.cancel();
        }
    }
}
