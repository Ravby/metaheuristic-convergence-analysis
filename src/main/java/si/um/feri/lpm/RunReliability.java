package si.um.feri.lpm;

import org.um.feri.ears.statistic.rating_system.glicko2.Glicko2Rating;

import java.util.Arrays;
import java.util.List;
import java.util.SplittableRandom;
import java.util.stream.IntStream;

/**
 * Checks how repeatable the results of a comparison are. The available runs of every algorithm on every problem are
 * split at random into two groups without common runs, and the algorithms are compared separately in each group. A
 * reliable method gives similar results in both groups. The same groups are used for the ratings and for the Friedman
 * test with the Nemenyi post-hoc test (see {@link Friedman}). The Friedman test is only used on the bound constrained
 * problems, because the mean can't be calculated for runs without feasible solutions.
 * The results are saved in experimental_results/Sensitivity/reliability.txt.
 */
public class RunReliability {

    private static final int REPETITIONS = 2000;
    private static final long SEED = 1;
    private static final int[] RUNS = {5, 10, 15}; // runs in each group, if enough runs are available

    // measures for one pair of groups
    private static final int SAME_RANKING = 0;
    private static final int TAU = 1;
    private static final int SAME_VERDICT = 2; // number of pairs
    private static final int SIGNIFICANT = 3; // number of significant differences in both groups together
    private static final int CONFIRMED = 4; // the ones that are also significant in the other group, in the same direction
    private static final int OPPOSITE = 5; // number of pairs that are significant in both groups, in opposite directions
    private static final int MEASURES = 6;

    public static void main(String[] args) {

        StringBuilder sb = new StringBuilder("Agreement between two comparisons with different runs, " + REPETITIONS + " random splits of the available runs\n");
        List<Comparison> comparisons = Comparison.all();
        for (Comparison original : comparisons) {
            original.checkAgainstEars();
            boolean friedman = original.availableRuns == 25; // bound constrained

            sb.append("\n").append(original.title).append(", ").append(original.algorithms).append(" algorithms, ")
                    .append(original.pairs()).append(" pairs, ").append(original.availableRuns).append(" available runs\n");
            sb.append(String.format("%4s %-8s %-8s | %12s %13s %12s | %11s %9s %8s\n", "runs", "cutpoint", "method",
                    "same ranking", "Kendall's tau", "same verdict", "significant", "confirmed", "opposite"));
            for (int runs : RUNS) {
                if (2 * runs > original.availableRuns) continue;
                Comparison comparison = original.withRuns(runs);
                double[][][] rating = new double[REPETITIONS][][];
                double[][][] ranks = new double[REPETITIONS][][];
                IntStream.range(0, REPETITIONS).parallel().forEach(i -> {
                    double[][][][][] groups = split(comparison, new SplittableRandom(SEED + i));
                    rating[i] = compareRatings(comparison, groups);
                    if (friedman) ranks[i] = compareRanks(comparison, groups);
                });
                String[] names = {"final", "overall", "all"};
                for (int c = 0; c < names.length; c++) {
                    append(sb, comparison, runs, names[c], "rating", rating, c);
                    if (friedman) append(sb, comparison, runs, names[c], "Friedman", ranks, c);
                }
            }
        }
        sb.append("""

                all = average over all 100 cutpoints
                same verdict = pairs with the same verdict in both groups (significantly better, significantly worse, or no significant difference)
                significant = average share of pairs with a significant difference
                confirmed = significant differences from one group that are also significant in the other group, in the same direction
                opposite = pairs that differ significantly in both groups, but in opposite directions
                """);
        Comparison.save("reliability.txt", sb);
    }

    /**
     * Deals the available runs of every algorithm on every problem at random into two groups. Every run is kept intact.
     *
     * @return results [group][algorithm][problem][run][cutpoint]
     */
    private static double[][][][][] split(Comparison comparison, SplittableRandom random) {
        double[][][][][] groups = new double[2][comparison.algorithms][comparison.problems][comparison.runs][];
        for (int a = 0; a < comparison.algorithms; a++) {
            for (int p = 0; p < comparison.problems; p++) {
                double[][] runs = comparison.originalResults()[a][p].clone();
                for (int i = 0; i < 2 * comparison.runs; i++) {
                    int j = i + random.nextInt(runs.length - i);
                    double[] run = runs[j];
                    runs[j] = runs[i];
                    runs[i] = run;
                    groups[i / comparison.runs][a][p][i % comparison.runs] = run;
                }
            }
        }
        return groups;
    }

    /**
     * @return measures [final, overall, average over all cutpoints][measure]
     */
    private static double[][] compareRatings(Comparison comparison, double[][][][][] groups) {
        double[][] first = comparison.scores(groups[0]);
        double[][] second = comparison.scores(groups[1]);
        double[][] measures = new double[Comparison.CUTPOINTS + 1][];
        for (int c = 0; c <= Comparison.OVERALL; c++) {
            Glicko2Rating[] a = comparison.ratings(first[c], c, Comparison.MIN_RD);
            Glicko2Rating[] b = comparison.ratings(second[c], c, Comparison.MIN_RD);
            measures[c] = measures(first[c], second[c], Comparison.verdicts(a), Comparison.verdicts(b)); // the points give the same order as the ratings
        }
        return summarize(measures);
    }

    private static double[][] compareRanks(Comparison comparison, double[][][][][] groups) {
        Friedman[] first = Friedman.tests(comparison, groups[0]);
        Friedman[] second = Friedman.tests(comparison, groups[1]);
        double[][] measures = new double[Comparison.CUTPOINTS + 1][];
        for (int c = 0; c <= Comparison.OVERALL; c++)
            measures[c] = measures(first[c].averageRanks, second[c].averageRanks, first[c].verdicts(), second[c].verdicts());
        return summarize(measures);
    }

    private static double[] measures(double[] first, double[] second, int[] firstVerdicts, int[] secondVerdicts) {
        double[] measures = new double[MEASURES];
        measures[TAU] = kendall(first, second);
        measures[SAME_RANKING] = measures[TAU] > 1 - 1e-9 ? 1 : 0;
        for (int i = 0; i < firstVerdicts.length; i++) {
            if (firstVerdicts[i] == secondVerdicts[i]) measures[SAME_VERDICT]++;
            if (firstVerdicts[i] != 0) measures[SIGNIFICANT]++;
            if (secondVerdicts[i] != 0) measures[SIGNIFICANT]++;
            if (firstVerdicts[i] * secondVerdicts[i] == 1) measures[CONFIRMED] += 2; // confirmed in both directions
            if (firstVerdicts[i] * secondVerdicts[i] == -1) measures[OPPOSITE]++;
        }
        return measures;
    }

    private static double[][] summarize(double[][] measures) {
        double[] average = new double[MEASURES];
        for (int c = 0; c < Comparison.CUTPOINTS; c++)
            for (int m = 0; m < MEASURES; m++)
                average[m] += measures[c][m] / Comparison.CUTPOINTS;
        return new double[][]{measures[Comparison.FINAL], measures[Comparison.OVERALL], average};
    }

    /**
     * Kendall's tau-b: 1 for the same ranking, -1 for the reversed one.
     */
    private static double kendall(double[] first, double[] second) {
        int sum = 0, untiedFirst = 0, untiedSecond = 0;
        for (int a = 0; a < first.length; a++) {
            for (int b = a + 1; b < first.length; b++) {
                int x = sign(first[a] - first[b]);
                int y = sign(second[a] - second[b]);
                sum += x * y;
                untiedFirst += x * x;
                untiedSecond += y * y;
            }
        }
        return sum / Math.sqrt((double) untiedFirst * untiedSecond);
    }

    private static int sign(double difference) {
        return Math.abs(difference) < 1e-9 ? 0 : difference > 0 ? 1 : -1;
    }

    private static void append(StringBuilder sb, Comparison comparison, int runs, String cutpoint, String method, double[][][] results, int column) {
        double[] average = new double[MEASURES];
        for (int m = 0; m < MEASURES; m++) {
            int measure = m;
            average[m] = Arrays.stream(results).mapToDouble(r -> r[column][measure]).average().orElse(0);
        }
        double pairs = comparison.pairs() / 100.0;
        sb.append(String.format("%4d %-8s %-8s | %11.2f%% %13.3f %11.2f%% | %10.2f%% %8.2f%% %7.3f%%\n", runs, cutpoint, method,
                100 * average[SAME_RANKING], average[TAU], average[SAME_VERDICT] / pairs, average[SIGNIFICANT] / 2 / pairs,
                100 * average[CONFIRMED] / average[SIGNIFICANT], average[OPPOSITE] / pairs));
    }
}
