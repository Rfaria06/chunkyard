package chunkyard.core.backup;

/** How far people can go back in time. More of it takes more room. */
public enum Keeping {

    WEEK(new KeepRule(12, 7, 0)),
    MONTH(new KeepRule(12, 7, 4)),
    QUARTER(new KeepRule(12, 14, 13)),
    YEAR(new KeepRule(12, 30, 52));

    private final KeepRule rule;

    Keeping(KeepRule rule) {
        this.rule = rule;
    }

    KeepRule rule() {
        return rule;
    }
}
