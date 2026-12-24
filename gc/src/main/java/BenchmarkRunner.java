import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardOpenOption;
import java.time.LocalDateTime;
import java.time.format.DateTimeFormatter;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.concurrent.TimeUnit;
import java.util.regex.Pattern;

public class BenchmarkRunner {
    private static final String CHECK = "-1471441217:1916787297:515236723";
    private static final List<String> MODES = List.of("base", "small", "reuse", "arrays", "stream");
    private static final int[] HEAP = {256, 384, 512, 768, 1024, 1536, 2048};
    private static final int[] LOW = {128, 64, 32, 16, 8};
    private static final int REPEATS = 3;
    private static final long TIMEOUT_SECONDS = 180;
    private static final Pattern PAUSE = Pattern.compile(
            "\\[gc\\s*\\]\\s+GC\\(\\d+\\) (Pause .*) ([0-9]+(?:[.,][0-9]+)?)ms$");
    private static final Pattern SENSOR_ROW = Pattern.compile(
            "^(\\d+) (-?\\d+) (\\d+) (\\d+) (\\S+)$");

    private record Result(String status, double ms, int young, int full, int pauses,
                          double sum, double max, String phase, List<String> sensorRows) {
        static Result failure(String status, String phase) {
            return new Result(status, 0, 0, 0, 0, 0, 0, phase, List.of());
        }

        String csv() {
            if (!status.equals("OK")) return status + ";;;;;;;" + phase;
            return String.format(Locale.ROOT, "%s;%.3f;%d;%d;%d;%.3f;%.3f;",
                    status, ms, young, full, pauses, sum, max);
        }
    }

    private static Result parse(Path log, int exit) throws IOException {
        boolean active = false;
        int young = 0, full = 0, pauses = 0;
        double total = 0, max = 0;
        long elapsed = -1;
        String error = "ERROR";
        String phase = "warmup";
        boolean checkMatches = false;
        long readings = 0;
        var rows = new ArrayList<String>(SensorApp.N);

        try (var reader = Files.newBufferedReader(log)) {
            String line;
            while ((line = reader.readLine()) != null) {
                if (line.contains("OutOfMemoryError")) error = "OOM";
                if (line.toLowerCase(Locale.ROOT).contains("initialization of vm")) {
                    error = "VM_INIT";
                    phase = "startup";
                }
                if (line.equals("BEGIN")) {
                    active = true;
                    phase = "measurement";
                    continue;
                }
                if (active && line.startsWith("END ")) {
                    String[] parts = line.split("\\s+");
                    if (parts.length == 3) {
                        elapsed = Long.parseLong(parts[1]);
                        checkMatches = CHECK.equals(parts[2]);
                    }
                    active = false;
                    phase = "output";
                    continue;
                }
                if (active) {
                    var pause = PAUSE.matcher(line);
                    if (pause.find()) {
                        double ms = Double.parseDouble(pause.group(2).replace(',', '.'));
                        pauses++;
                        if (pause.group(1).startsWith("Pause Young")) young++;
                        if (pause.group(1).startsWith("Pause Full")) full++;
                        total += ms;
                        max = Math.max(max, ms);
                    }
                } else if (elapsed >= 0) {
                    var row = SENSOR_ROW.matcher(line);
                    if (row.matches()) {
                        if (Integer.parseInt(row.group(1)) != rows.size()) checkMatches = false;
                        readings += Long.parseLong(row.group(3));
                        rows.add(line);
                    }
                }
            }
        }
        if (exit != 0 || elapsed < 0) return Result.failure(error, phase);
        if (!checkMatches || rows.size() != SensorApp.N
                || readings != (long) SensorApp.SIZE * SensorApp.MEASURED_BATCHES) {
            return Result.failure("WRONG", "validation");
        }
        return new Result("OK", elapsed / 1e6, young, full, pauses, total, max, "", rows);
    }

    private static boolean test(Path dir, String mode, String gc, int mb, int rep,
                                String suffix, boolean detailed, List<String> reference)
            throws IOException, InterruptedException {
        String key = mode + ";" + gc + ";" + mb + ";" + rep;
        Path file = dir.resolve(key.replace(';', '-') + suffix + ".log");
        String java = Path.of(System.getProperty("java.home"), "bin", "java").toString();
        var process = new ProcessBuilder(java, "-Xms" + mb + "m", "-Xmx" + mb + "m",
                "-XX:+Use" + gc + "GC", detailed ? "-Xlog:gc*:stdout" : "-Xlog:gc:stdout",
                "-cp", System.getProperty("java.class.path"), "SensorApp", mode)
                .redirectErrorStream(true).redirectOutput(file.toFile()).start();

        Result result;
        try {
            if (process.waitFor(TIMEOUT_SECONDS, TimeUnit.SECONDS)) {
                result = parse(file, process.exitValue());
            } else {
                process.destroyForcibly().waitFor();
                Files.writeString(file, "Превышено время ожидания JVM (" + TIMEOUT_SECONDS + " с)\n",
                        StandardOpenOption.APPEND);
                result = parse(file, -1);
            }
        } catch (InterruptedException e) {
            process.destroyForcibly();
            Thread.currentThread().interrupt();
            throw e;
        }

        if (result.status().equals("OK") && reference != null) {
            if (mode.equals("base")) {
                reference.addAll(result.sensorRows());
            } else if (!reference.equals(result.sensorRows())) {
                result = Result.failure("WRONG", "validation");
            }
        }

        if (result.status().equals("OK")) {
            System.out.printf(Locale.ROOT,
                    "%-6s | %-8s | %4d МБ | повтор %d | %8.3f мс | пауз %3d, сумма %8.3f мс, макс. %7.3f мс%n",
                    mode, gc, mb, rep, result.ms(), result.pauses(), result.sum(), result.max());
        } else {
            System.out.printf("%-6s | %-8s | %4d МБ | повтор %d | %s (%s)%n",
                    mode, gc, mb, rep, result.status(), result.phase());
        }
        Files.writeString(dir.resolve("results.csv"), key + ";" + result.csv() + "\n",
                StandardOpenOption.APPEND);
        return result.status().equals("OK");
    }

    private static void runSeries(String series) throws IOException, InterruptedException {
        String stamp = LocalDateTime.now().format(DateTimeFormatter.ofPattern("uuuuMMdd-HHmmss-SSS"));
        Path dir = Files.createDirectory(Path.of("runs-" + stamp + "-" + series));
        System.out.println(dir);
        Files.writeString(dir.resolve("results.csv"),
                "mode;gc;mb;rep;status;ms;young;full;pauses;sum_ms;max_ms;phase\n");

        switch (series) {
            case "manual" -> {
                test(dir, "base", "G1", 256, 1, "", false, null);
                test(dir, "base", "G1", 2048, 1, "", false, null);
                test(dir, "base", "G1", 256, 2, "-detail", true, null);
            }
            case "check" -> {
                var reference = new ArrayList<String>(SensorApp.N);
                for (String mode : MODES) {
                    if (!test(dir, mode, "G1", 256, 1, "", false, reference)) {
                        throw new IllegalStateException("Проверка не пройдена: " + mode);
                    }
                }
                System.out.println("Во всех пяти режимах совпали хэши и 1000 строк, обработано по 50 000 000 показаний.");
            }
            case "initial" -> {
                for (int rep = 1; rep <= REPEATS; rep++) {
                    for (int heap : HEAP) test(dir, "base", "G1", heap, rep, "", false, null);
                    for (String gc : List.of("Serial", "Parallel")) {
                        for (int heap : new int[]{256, 1024}) {
                            test(dir, "base", gc, heap, rep, "", false, null);
                        }
                    }
                }
            }
            case "optimized", "low" -> {
                boolean low = series.equals("low");
                for (int rep = 1; rep <= REPEATS; rep++) {
                    for (String mode : MODES) {
                        if (!low && mode.equals("base")) continue;
                        for (int heap : low ? LOW : HEAP) {
                            test(dir, mode, "G1", heap, rep, "", false, null);
                        }
                    }
                }
            }
            default -> throw new IllegalArgumentException("Неизвестная серия: " + series);
        }
    }

    public static void main(String[] args) throws IOException, InterruptedException {
        String series = args.length == 0 ? "all" : args[0];
        if (args.length > 1 || !List.of("all", "manual", "initial", "check", "optimized", "low")
                .contains(series)) {
            throw new IllegalArgumentException("Серия: all, manual, initial, check, optimized или low");
        }
        if (series.equals("all")) {
            for (String name : List.of("manual", "initial", "check", "optimized", "low")) runSeries(name);
        } else {
            runSeries(series);
        }
    }
}
