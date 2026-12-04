package ua.kpi.comsys.vthreads;

/**
 * Параметри бенчмарку. За замовчуванням: 1 000 запитів розігріву, 10 000 запитів вимірювання,
 * пул із 200 платформних потоків для класичного та CompletableFuture підходів.
 *
 * <p>Аргументи командного рядка: {@code --warmup=N --requests=N --pool-size=N}.
 */
public record BenchmarkConfig(int warmupRequests, int requests, int poolSize) {

    public static final int DEFAULT_WARMUP = 1_000;
    public static final int DEFAULT_REQUESTS = 10_000;
    public static final int DEFAULT_POOL_SIZE = 200;

    public BenchmarkConfig {
        if (warmupRequests < 0) {
            throw new IllegalArgumentException("warmup must not be negative");
        }
        if (requests <= 0) {
            throw new IllegalArgumentException("requests must be greater than 0");
        }
        if (poolSize <= 0) {
            throw new IllegalArgumentException("pool-size must be greater than 0");
        }
    }

    public static BenchmarkConfig defaults() {
        return new BenchmarkConfig(DEFAULT_WARMUP, DEFAULT_REQUESTS, DEFAULT_POOL_SIZE);
    }

    public static BenchmarkConfig parse(String[] args) {
        int warmup = DEFAULT_WARMUP;
        int requests = DEFAULT_REQUESTS;
        int poolSize = DEFAULT_POOL_SIZE;
        for (String arg : args) {
            if (arg.startsWith("--warmup=")) {
                warmup = parseInt(arg, "--warmup=");
            } else if (arg.startsWith("--requests=")) {
                requests = parseInt(arg, "--requests=");
            } else if (arg.startsWith("--pool-size=")) {
                poolSize = parseInt(arg, "--pool-size=");
            } else {
                throw new IllegalArgumentException(
                        "Unknown argument: " + arg + " (supported: --warmup=N --requests=N --pool-size=N)");
            }
        }
        return new BenchmarkConfig(warmup, requests, poolSize);
    }

    private static int parseInt(String arg, String prefix) {
        try {
            return Integer.parseInt(arg.substring(prefix.length()));
        } catch (NumberFormatException e) {
            throw new IllegalArgumentException("Invalid number in argument: " + arg, e);
        }
    }
}
