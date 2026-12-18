package baritone.api.pathing.goals;

import net.minecraft.core.BlockPos;

public class GoalGetToBlock implements Goal {
    public final BlockPos pos;

    public GoalGetToBlock(BlockPos pos) {
        this.pos = pos;
    }
}
