package org.worldtools.mixin;

import com.mojang.math.Transformation;
import net.minecraft.world.entity.Display;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.gen.Invoker;

@Mixin(Display.class)
public interface DisplayAccess {
    @Invoker("setTransformation")
    void worldtools$transform(Transformation value);
    @Invoker("setTransformationInterpolationDuration")
    void worldtools$duration(int ticks);
}
