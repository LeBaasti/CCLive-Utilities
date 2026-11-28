package net.felix.mixin;

import net.felix.utilities.Overall.starforged.LesterCallUtility;
import net.minecraft.client.gui.Font;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.gui.components.ChatComponent;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/**
 * Hides the chat during the Lester bait: otherwise the real smithing state message would show that the craft
 * was not "Sternengeschmiedet" before the fake animation plays. Messages are kept and show again afterwards.
 */
@Mixin(ChatComponent.class)
public class LesterChatHideMixin {

    @Inject(method = "extractRenderState", at = @At("HEAD"), cancellable = true)
    private void cclive$hideChatForBait(GuiGraphicsExtractor graphics, Font font, int ticks, int mouseX, int mouseY,
            ChatComponent.DisplayMode displayMode, boolean changeCursorOnInsertions, CallbackInfo ci) {
        if (LesterCallUtility.isChatHidden()) {
            ci.cancel();
        }
    }
}
