package si.um.feri.lpm;

import org.um.feri.ears.statistic.rating_system.glicko2.Glicko2Rating;

import java.util.Arrays;
import java.util.SplittableRandom;
import java.util.stream.IntStream;

/**
 * Checks if the order of the runs affects the ratings. The runs of each algorithm are shuffled separately on every
 * problem, so each run is compared with different runs of the other algorithms. A run is always moved as a whole, with
 * all its cutpoints. The same runs are used as in the paper.
 * The results are saved in experimental_results/Sensitivity/run_order.txt.
 */
public class RunOrderSensitivity {

    private static final int REPETITIONS = 10000;
    private static final long SEED = 1;

    public static void main(String[] args) {

        StringBuilder sb = new StringBuilder("Effect of the order of the runs, " + REPETITIONS + " random orders\n");
        for (Comparison comparison : Comparison.all()) {
            comparison.checkAgainstEars();

            double[][] originalScores = comparison.scores(comparison.originalResults());
            int[][] originalVerdicts = new int[Comparison.CUTPOINTS][];
            for (int c = 0; c < Comparison.CUTPOINTS; c++)
                originalVerdicts[c] = Comparison.verdicts(comparison.ratings(originalScores[c], c, Comparison.MIN_RD));

            Glicko2Rating[][] finalRatings = new Glicko2Rating[REPETITIONS][];
            Glicko2Rating[][] overallRatings = new Glicko2Rating[REPETITIONS][];
            int[] different = new int[REPETITIONS]; // number of different verdicts at all cutpoints
            IntStream.range(0, REPETITIONS).parallel().forEach(i -> {
                double[][] scores = comparison.scores(shuffleRuns(comparison, new SplittableRandom(SEED + i)));
                finalRatings[i] = comparison.ratings(scores[Comparison.FINAL], Comparison.FINAL, Comparison.MIN_RD);
                overallRatings[i] = comparison.ratings(scores[Comparison.OVERALL], Comparison.OVERALL, Comparison.MIN_RD);
                for (int c = 0; c < Comparison.CUTPOINTS; c++)
                    different[i] += Comparison.different(originalVerdicts[c], Comparison.verdicts(comparison.ratings(scores[c], c, Comparison.MIN_RD)));
            });

            sb.append("\n").append(comparison.title).append(", ").append(comparison.runs).append(" runs\n");
            sb.append("Final cutpoint\n");
            appendResults(sb, comparison, comparison.ratings(originalScores[Comparison.FINAL], Comparison.FINAL, Comparison.MIN_RD), finalRatings);
            sb.append("Overall rating\n");
            appendResults(sb, comparison, comparison.ratings(originalScores[Comparison.OVERALL], Comparison.OVERALL, Comparison.MIN_RD), overallRatings);
            double verdicts = comparison.pairs() * Comparison.CUTPOINTS;
            sb.append(String.format("All cutpoints\n  same verdict as in the original order: %.2f%% on average, at least %.2f%%\n",
                    100 - 100 * Arrays.stream(different).average().orElse(0) / verdicts,
                    100 - 100 * Arrays.stream(different).max().orElse(0) / verdicts));
        }
        Comparison.save("run_order.txt", sb);
    }

    private static double[][][][] shuffleRuns(Comparison comparison, SplittableRandom random) {
        double[][][][] shuffled = new double[comparison.algorithms][comparison.problems][][];
        for (int a = 0; a < comparison.algorithms; a++) {
            for (int p = 0; p < comparison.problems; p++) {
                double[][] runs = Arrays.copyOf(comparison.originalResults()[a][p], comparison.runs);
                for (int i = runs.length - 1; i > 0; i--) {
                    int j = random.nextInt(i + 1);
                    double[] run = runs[i];
                    runs[i] = runs[j];
                    runs[j] = run;
                }
                shuffled[a][p] = runs;
            }
        }
        return shuffled;
    }

    private static void appendResults(StringBuilder sb, Comparison comparison, Glicko2Rating[] original, Glicko2Rating[][] ratings) {
        Integer[] order = comparison.ranking(original);
        sb.append(String.format("  %-12s %9s %8s %6s %8s %8s %12s\n", "algorithm", "original", "mean", "SD", "min", "max", "max change"));
        for (int a : order) {
            double[] values = Arrays.stream(ratings).mapToDouble(r -> r[a].getRating()).toArray();
            double mean = Arrays.stream(values).average().orElse(0);
            double sd = Math.sqrt(Arrays.stream(values).map(v -> (v - mean) * (v - mean)).sum() / (values.length - 1));
            double min = Arrays.stream(values).min().orElse(0);
            double max = Arrays.stream(values).max().orElse(0);
            double value = original[a].getRating();
            sb.append(String.format("  %-12s %9.1f %8.1f %6.1f %8.1f %8.1f %12.1f\n", comparison.name(a), value, mean, sd, min, max, Math.max(max - value, value - min)));
        }
        long sameRanking = Arrays.stream(ratings).filter(r -> Arrays.equals(order, comparison.ranking(r))).count();
        sb.append(String.format("  same ranking as in the original order: %.2f%%\n", 100.0 * sameRanking / ratings.length));

        sb.append("  pairs where the verdict depends on the order of the runs:\n");
        for (int i = 0; i < order.length; i++) {
            for (int j = i + 1; j < order.length; j++) {
                int a = order[i];
                int b = order[j];
                long significant = Arrays.stream(ratings).filter(r -> Comparison.verdict(r[a], r[b]) != 0).count();
                if (significant > 0 && significant < ratings.length)
                    sb.append(String.format("    %-24s original difference %6.1f, significant in %.2f%% of the orders\n",
                            comparison.name(a) + " - " + comparison.name(b), original[a].getRating() - original[b].getRating(), 100.0 * significant / ratings.length));
            }
        }
    }
}
