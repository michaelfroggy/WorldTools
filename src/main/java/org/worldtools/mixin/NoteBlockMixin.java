package org.worldtools.mixin;

import net.minecraft.core.*;
import net.minecraft.util.RandomSource;
import net.minecraft.world.level.*;
import net.minecraft.world.level.block.*;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.redstone.Orientation;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.*;
import org.spongepowered.asm.mixin.injection.callback.*;
import org.worldtools.NoteModels;

@Mixin(NoteBlock.class)
abstract class NoteBlockMixin {
    @Inject(method = "updateShape", at = @At("HEAD"), cancellable = true)
    private void worldtools$instrument(BlockState state, LevelReader level, ScheduledTickAccess ticks,
            BlockPos pos, Direction dir, BlockPos neighbor, BlockState other, RandomSource random,
            CallbackInfoReturnable<BlockState> result) {
        if (NoteModels.protectedAt(level, pos)) result.setReturnValue(state);
    }

    @Inject(method = "neighborChanged", at = @At("HEAD"), cancellable = true)
    private void worldtools$power(BlockState state, Level level, BlockPos pos, Block changed,
            Orientation orientation, boolean moved, CallbackInfo result) {
        if (NoteModels.protectedAt(level, pos)) result.cancel();
    }
}
