package si.um.feri.lpm;

import org.um.feri.ears.statistic.rating_system.glicko2.Glicko2Rating;

import java.util.Arrays;
import java.util.SplittableRandom;
import java.util.stream.IntStream;

/**
 * Estimates how often the method finds a significant difference between equally good algorithms. On every problem, the
 * runs of all algorithms are mixed and dealt out at random, with the same number of runs per algorithm as in the paper.
 * All algorithms are then equally good, so every significant difference is a false positive. A run is always moved as a whole, so the dependence between the cutpoints
 * stays the same as in the original results.
 * The results are saved in experimental_results/Sensitivity/false_positives.txt.
 */
public class RunFalsePositiveSimulation {

    private static final int REPETITIONS = 10000;
    private static final long SEED = 1;
    private static final double[] MIN_RDS = {0, 10, 20, 30, 40, 50}; // 0 = no lower bound

    public static void main(String[] args) {

        StringBuilder sb = new StringBuilder("False positives among equally good algorithms, " + REPETITIONS + " simulated comparisons\n");
        for (Comparison comparison : Comparison.all()) {
            comparison.checkAgainstEars();

            // number of false positives [RDmin][repetition]
            int[][] finalCutpoint = new int[MIN_RDS.length][REPETITIONS];
            int[][] overall = new int[MIN_RDS.length][REPETITIONS];
            int[][] allCutpoints = new int[MIN_RDS.length][REPETITIONS];
            // difference between the highest and the lowest rating
            double[] finalRange = new double[REPETITIONS];
            double[] overallRange = new double[REPETITIONS];

            IntStream.range(0, REPETITIONS).parallel().forEach(i -> {
                double[][] scores = comparison.scores(dealRuns(comparison, new SplittableRandom(SEED + i)));
                for (int m = 0; m < MIN_RDS.length; m++) {
                    for (int c = 0; c < Comparison.CUTPOINTS; c++)
                        allCutpoints[m][i] += significant(comparison, scores, c, MIN_RDS[m]);
                    finalCutpoint[m][i] = significant(comparison, scores, Comparison.FINAL, MIN_RDS[m]);
                    overall[m][i] = significant(comparison, scores, Comparison.OVERALL, MIN_RDS[m]);
                }
                finalRange[i] = range(comparison.ratings(scores[Comparison.FINAL], Comparison.FINAL, 0));
                overallRange[i] = range(comparison.ratings(scores[Comparison.OVERALL], Comparison.OVERALL, 0));
            });

            int pairs = comparison.pairs();
            sb.append("\n").append(comparison.title).append(", ").append(comparison.algorithms).append(" algorithms, ").append(pairs).append(" pairs, ").append(comparison.runs).append(" runs\n");
            sb.append(String.format("%-6s | %-29s | %-32s\n", "", "at least one false positive", "share of pairs (false positives)"));
            sb.append(String.format("%-6s | %9s %9s %9s | %9s %9s %12s\n", "RDmin", "final", "overall", "any cutp.", "final", "overall", "all cutp."));
            for (int m = 0; m < MIN_RDS.length; m++) {
                sb.append(String.format("%-6.0f | %8.2f%% %8.2f%% %8.2f%% | %8.3f%% %8.3f%% %11.3f%%\n", MIN_RDS[m],
                        atLeastOne(finalCutpoint[m]), atLeastOne(overall[m]), atLeastOne(allCutpoints[m]),
                        share(finalCutpoint[m], pairs), share(overall[m], pairs), share(allCutpoints[m], pairs * Comparison.CUTPOINTS)));
            }
            sb.append("Difference between the highest and the lowest rating\n");
            appendQuantiles(sb, "final", finalRange);
            appendQuantiles(sb, "overall", overallRange);
        }
        sb.append("\nany cutp. = at least one false positive at any of the 100 cutpoints, all cutp. = pairs at all 100 cutpoints\n");
        Comparison.save("false_positives.txt", sb);
    }

    /**
     * Mixes the runs of all algorithms on each problem separately, and deals them out at random without repetition.
     */
    static double[][][][] dealRuns(Comparison comparison, SplittableRandom random) {
        int available = comparison.availableRuns;
        int allRuns = comparison.algorithms * available;
        double[][][][] dealt = new double[comparison.algorithms][comparison.problems][comparison.runs][];
        double[][] runs = new double[allRuns][];
        for (int p = 0; p < comparison.problems; p++) {
            for (int i = 0; i < allRuns; i++)
                runs[i] = comparison.originalResults()[i / available][p][i % available];
            for (int i = 0; i < comparison.algorithms * comparison.runs; i++) {
                int j = i + random.nextInt(allRuns - i);
                double[] run = runs[j];
                runs[j] = runs[i];
                runs[i] = run;
                dealt[i / comparison.runs][p][i % comparison.runs] = run;
            }
        }
        return dealt;
    }

    private static int significant(Comparison comparison, double[][] scores, int cutpoint, double minRD) {
        return Comparison.significant(Comparison.verdicts(comparison.ratings(scores[cutpoint], cutpoint, minRD)));
    }

    private static double range(Glicko2Rating[] ratings) {
        double min = Arrays.stream(ratings).mapToDouble(Glicko2Rating::getRating).min().orElse(0);
        double max = Arrays.stream(ratings).mapToDouble(Glicko2Rating::getRating).max().orElse(0);
        return max - min;
    }

    private static double atLeastOne(int[] falsePositives) {
        return 100.0 * Arrays.stream(falsePositives).filter(f -> f > 0).count() / falsePositives.length;
    }

    private static double share(int[] falsePositives, int verdicts) {
        return 100 * Arrays.stream(falsePositives).average().orElse(0) / verdicts;
    }

    private static void appendQuantiles(StringBuilder sb, String name, double[] values) {
        Arrays.sort(values);
        sb.append(String.format("  %-8s median %.1f, 95%% of the comparisons below %.1f, 99%% below %.1f, maximum %.1f\n", name,
                quantile(values, 0.5), quantile(values, 0.95), quantile(values, 0.99), quantile(values, 1)));
    }

    private static double quantile(double[] sorted, double q) {
        return sorted[(int) Math.ceil(q * sorted.length) - 1];
    }
}
