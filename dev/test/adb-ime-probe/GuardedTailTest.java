package dev.tvremote.adbime;
final class GuardedTailTest {
    private static void check(boolean ok, String label) {
        if (!ok) throw new AssertionError(label);
    }
    private static GuardedTail.Snapshot at(String text, int cursor) {
        return new GuardedTail.Snapshot(text, 0, cursor, cursor);
    }
    public static void main(String[] args) {
        GuardedTail t = GuardedTail.begin(at("前缀后缀", 2));
        check(t != null && t.matches(at("前缀后缀", 2)), "initial prefix and suffix");
        GuardedTail.Step add = t.next("中文🙂");
        check(add.operation == GuardedTail.Operation.APPEND && add.append.equals("中文🙂"), "mixed append");
        check(!add.after.matches(at("前缀后缀", 2)), "unconfirmed until the TV actually changes");
        check(add.after.matches(at("前缀中文🙂后缀", 6)), "confirmed target");
        check(!add.after.matches(at("前缀中文🙂后缀", 4)), "changed caret");
        check(!add.after.matches(at("异前中文🙂后缀", 6)), "changed prefix");
        check(!add.after.matches(at("前缀中文🙂不同", 6)), "changed suffix");
        check(!add.after.matches(at("前缀中X🙂后缀", 6)), "changed owned text");
        check(!add.after.matches(new GuardedTail.Snapshot("前缀中文🙂后缀", 7, 6, 6)), "changed absolute position");
        check(!add.after.matches(new GuardedTail.Snapshot("前缀中文🙂后缀", 0, 5, 6)), "active selection");
        GuardedTail.Step delete = add.after.next("中文");
        check(delete.operation == GuardedTail.Operation.DELETE && delete.removeUtf16 == 2 && delete.after.matches(at("前缀中文后缀", 4)), "whole emoji delete");
        check(add.after.next("中文\ud83d").operation == GuardedTail.Operation.UNSUPPORTED, "no partial emoji delete");
        check(add.after.next("改写").operation == GuardedTail.Operation.UNSUPPORTED, "no unsafe middle replacement");
        check(delete.after.next("").after.matches(at("前缀后缀", 2)), "clear only what phone wrote");
        check(delete.after.next("").after.next("重输").after.matches(at("前缀重输后缀", 4)), "retype after clearing");
        check(GuardedTail.begin(at(null, 0)) == null, "unreadable selection is not empty");
        check(GuardedTail.begin(at("🙂", 1)) == null, "malformed selection");
        System.out.println("Guarded tail policy passed.");
    }
}
