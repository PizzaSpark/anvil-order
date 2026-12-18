package baritone.api.process;

public interface ICustomGoalProcess extends IBaritoneProcess {
    void setGoalAndPath(baritone.api.pathing.goals.Goal goal);
}
