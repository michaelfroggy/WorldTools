package org.worldtools.mixin;

import net.minecraft.network.chat.Component;
import net.minecraft.world.entity.Display;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.gen.Invoker;

@Mixin(Display.TextDisplay.class)
public interface TextAccess {
    @Invoker("getText") Component worldtools$text();
    @Invoker("setText") void worldtools$text(Component value);
}
