import java.util.ArrayList;
import java.util.Arrays;
import java.util.Random;

public class SensorApp {
    static final int SIZE = 500_000;
    static final int N = 1000;
    static final int WARMUP_BATCHES = 10;
    static final int MEASURED_BATCHES = 100;
    private static final int SMALL_SIZE = 10_000;

    record Reading(int id, int value) {}

    static class Stats {
        final long[] sums = new long[N];
        final int[] counts = new int[N];
        final int[] alarms = new int[N];

        void add(int id, int value) {
            sums[id] += value;
            counts[id]++;
            if (value > 8500) alarms[id]++;
        }

        String result() {
            return Arrays.hashCode(sums) + ":" +
                    Arrays.hashCode(counts) + ":" +
                    Arrays.hashCode(alarms);
        }
    }

    static void base(Random r, Stats s) {
        var list = new ArrayList<Reading>(SIZE);
        for (int i = 0; i < SIZE; i++) {
            list.add(new Reading(r.nextInt(N), r.nextInt(10_000)));
        }
        for (Reading x : list) s.add(x.id(), x.value());
    }

    private static void small(Random r, Stats s, int batches) {
        for (int b = 0; b < batches * (SIZE / SMALL_SIZE); b++) {
            var list = new ArrayList<Reading>(SMALL_SIZE);
            for (int i = 0; i < SMALL_SIZE; i++) {
                list.add(new Reading(r.nextInt(N), r.nextInt(10_000)));
            }
            for (Reading x : list) s.add(x.id(), x.value());
        }
    }

    private static void reuse(Random r, Stats s, int batches) {
        var list = new ArrayList<Reading>(SIZE);
        for (int b = 0; b < batches; b++) {
            for (int i = 0; i < SIZE; i++) {
                list.add(new Reading(r.nextInt(N), r.nextInt(10_000)));
            }
            for (Reading x : list) s.add(x.id(), x.value());
            list.clear();
        }
    }

    private static void arrays(Random r, Stats s, int batches) {
        int[] ids = new int[SIZE];
        int[] values = new int[SIZE];
        for (int b = 0; b < batches; b++) {
            for (int i = 0; i < SIZE; i++) {
                ids[i] = r.nextInt(N);
                values[i] = r.nextInt(10_000);
            }
            for (int i = 0; i < SIZE; i++) {
                s.add(ids[i], values[i]);
            }
        }
    }

    private static void stream(Random r, Stats s, int batches) {
        for (int b = 0; b < batches; b++) {
            for (int i = 0; i < SIZE; i++) {
                s.add(r.nextInt(N), r.nextInt(10_000));
            }
        }
    }

    static Stats run(String mode, int batches) {
        Random r = new Random(42);
        Stats s = new Stats();
        switch (mode) {
            case "base" -> {
                for (int b = 0; b < batches; b++) base(r, s);
            }
            case "small" -> small(r, s, batches);
            case "reuse" -> reuse(r, s, batches);
            case "arrays" -> arrays(r, s, batches);
            case "stream" -> stream(r, s, batches);
            default -> throw new IllegalArgumentException("Неизвестный режим: " + mode);
        }
        return s;
    }

    public static void main(String[] args) {
        if (args.length != 1) {
            throw new IllegalArgumentException("Укажите режим: base, small, reuse, arrays или stream");
        }
        String mode = args[0];
        System.out.println("WARM " + run(mode, WARMUP_BATCHES).result());
        System.out.println("BEGIN");
        long start = System.nanoTime();
        Stats s = run(mode, MEASURED_BATCHES);
        long ns = System.nanoTime() - start;
        System.out.println("END " + ns + " " + s.result());
        for (int i = 0; i < N; i++) {
            double mean = s.counts[i] == 0 ? Double.NaN
                    : s.sums[i] / (100.0 * s.counts[i]);
            System.out.println(i + " " + s.sums[i] + " " +
                    s.counts[i] + " " + s.alarms[i] + " " + mean);
        }
    }
}
