package net.felix.mixin;

import net.felix.utilities.Overall.starforged.StarforgedAnimationUtility;
import net.minecraft.client.gui.Font;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.gui.components.ChatComponent;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Pseudo;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

/**
 * Hides the chat while the Sternengeschmiedet animation or the Lester call runs; for the Lester bait already
 * before it, otherwise the real smithing state message would give it away. Messages are kept and show again
 * when the animation ends or is skipped with Escape.
 * <p>
 * Two targets: the vanilla {@link ChatComponent}, and LabyMod's "advanced chat" overlay, which replaces the vanilla
 * chat and is drawn (in game and behind screens) only while its {@code isVisible()} is true. Each injector only
 * matches one target, hence {@code require = 0}; {@code @Pseudo} lets the mixin load without LabyMod.
 */
@Pseudo
@Mixin(value = ChatComponent.class,
        targets = "net.labymod.core.client.gui.screen.activity.activities.ingame.chat.ChatOverlay",
        remap = false)
public class AnimationChatHideMixin {

    @Inject(method = "extractRenderState", at = @At("HEAD"), cancellable = true, require = 0)
    private void cclive$hideVanillaChat(GuiGraphicsExtractor graphics, Font font, int ticks, int mouseX, int mouseY,
            ChatComponent.DisplayMode displayMode, boolean changeCursorOnInsertions, CallbackInfo ci) {
        if (StarforgedAnimationUtility.isChatHidden()) {
            ci.cancel();
        }
    }

    @Inject(method = "isVisible", at = @At("HEAD"), cancellable = true, require = 0)
    private void cclive$hideLabyModChat(CallbackInfoReturnable<Boolean> cir) {
        if (StarforgedAnimationUtility.isChatHidden()) {
            cir.setReturnValue(false);
        }
    }
}
