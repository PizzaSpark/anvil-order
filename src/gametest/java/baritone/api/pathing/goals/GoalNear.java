package baritone.api.pathing.goals;

import net.minecraft.core.BlockPos;

public class GoalNear implements Goal {
    public final BlockPos pos;
    public final int range;

    public GoalNear(BlockPos pos, int range) {
        this.pos = pos;
        this.range = range;
    }
}
