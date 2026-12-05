package pl.catalog.seed;

import java.util.Arrays;
import java.util.random.RandomGenerator;

/**
 * Samples indexes 0..n-1 with probability proportional to 1 / (rank+1)^exponent.
 *
 * <p>Real catalogs are heavily skewed: a few publishers or brands cover a large share of products and there is
 * a long tail of values used once or twice. Uniform random data would hide performance problems, e.g. a filter
 * on the most popular publisher returning tens of thousands of rows.
 */
final class ZipfSampler {

    private final double[] cumulative;

    ZipfSampler(int n, double exponent) {
        if (n <= 0) {
            throw new IllegalArgumentException("n must be positive");
        }
        cumulative = new double[n];
        double sum = 0;
        for (int i = 0; i < n; i++) {
            sum += 1.0 / Math.pow(i + 1, exponent);
            cumulative[i] = sum;
        }
    }

    int sample(RandomGenerator random) {
        double target = random.nextDouble() * cumulative[cumulative.length - 1];
        int index = Arrays.binarySearch(cumulative, target);
        return index >= 0 ? index : Math.min(-index - 1, cumulative.length - 1);
    }

    int size() {
        return cumulative.length;
    }
}
