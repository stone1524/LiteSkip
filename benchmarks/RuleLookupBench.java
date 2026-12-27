import com.litejump.app.rules.*;
import java.util.*;
import java.lang.management.ManagementFactory;

public class RuleLookupBench {
    static volatile long sink;
    // 基线与体验版构造参数个数不同。仅在预热前适配，计时区间直接调用 rulesFor。
    static <T> T build(Class<T> type, Object... args) {
        for (var ctor : type.getConstructors()) {
            if (ctor.isSynthetic() || ctor.getParameterCount() > args.length) continue;
            try {
                return type.cast(ctor.newInstance(Arrays.copyOf(args, ctor.getParameterCount())));
            } catch (ReflectiveOperationException e) {
                throw new IllegalStateException(e);
            }
        }
        throw new IllegalArgumentException(type.getName());
    }
    static Rule rule(String id, RuleType type, String pkg) {
        return build(Rule.class, id, type, List.of("test"), MatchMode.CONTAINS, pkg, null, null, null, false);
    }
    public static void main(String[] args) {
        List<Rule> custom = new ArrayList<>();
        String[] names = new String[1000];
        for (int i=0; i<1000; i++) {
            names[i] = "com.example.app"+i;
            if (i<500) custom.add(rule("rule"+i, RuleType.POPUP, names[i]));
        }
        RuleFile file = new RuleFile(1, List.of(rule("splash",RuleType.SPLASH,null),
            rule("confirm",RuleType.CONFIRM,null)),List.of());
        EffectiveRules snapshot = build(EffectiveRules.class, true, file, Set.of(), Set.of(), custom, true, Set.of(), Set.of());
        var mx = (com.sun.management.ThreadMXBean)ManagementFactory.getThreadMXBean();
        long id = Thread.currentThread().getId();
        long[] time = new long[11], memory = new long[11];
        for (int round=-6; round<11; round++) {
            long bytes = mx.getThreadAllocatedBytes(id);
            long start = System.nanoTime();
            int count = 0;
            for (int i=0; i<10000; i++) {
                List<Rule> rules = snapshot.rulesFor(names[i%names.length]);
                count += rules.size();
            }
            long elapsed=System.nanoTime()-start;
            long alloc = mx.getThreadAllocatedBytes(id)-bytes;
            if (count != 25000) throw new AssertionError(count);
            sink=count;
            if (round >= 0) {
                time[round]=elapsed;
                memory[round]=alloc;
            }
        }
        Arrays.sort(time);
        Arrays.sort(memory);
        System.out.printf(Locale.ROOT,"10000 lookups (500 configured apps, 500 others), 25000 hits, median %.3f ms, %.2f bytes/lookup%n", time[5]/1e6, memory[5]/1e4);
    }
}
