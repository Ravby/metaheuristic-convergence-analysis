package si.um.feri.lpm;

import org.apache.commons.math3.special.Gamma;

import java.util.Arrays;

/**
 * Friedman test with the Nemenyi post-hoc test at the significance level 0.05.
 * The algorithms are ranked on every problem (rank 1 is the best, equal values share the average rank). Two algorithms
 * differ significantly if the Friedman test finds a difference and their average ranks differ by more than the
 * critical difference (CD).
 */
public class Friedman {

    static final double ALPHA = 0.05;
    // critical values of the Nemenyi test for 2 to 20 algorithms: studentized range statistic divided by sqrt(2)
    private static final double[] Q = {1.9600, 2.3437, 2.5690, 2.7278, 2.8497, 2.9483, 3.0309, 3.1017, 3.1637, 3.2187,
            3.2680, 3.3127, 3.3536, 3.3912, 3.4260, 3.4584, 3.4887, 3.5171, 3.5438};

    final double[] averageRanks;
    final double statistic;
    final double pValue;
    final double criticalDifference;

    /**
     * @param values [problem][algorithm], lower is better
     */
    Friedman(double[][] values) {
        int n = values.length;
        int k = values[0].length;
        averageRanks = new double[k];
        double ties = 0;
        for (double[] problem : values) {
            for (int a = 0; a < k; a++) {
                int better = 0;
                int equal = 0; // includes the algorithm itself
                for (int b = 0; b < k; b++) {
                    if (problem[b] < problem[a]) better++;
                    else if (problem[b] == problem[a]) equal++;
                }
                averageRanks[a] += (better + (equal + 1) / 2.0) / n;
                ties += equal * equal - 1; // the sum over a group of t equal values is t^3 - t
            }
        }
        double sum = 0;
        for (double rank : averageRanks)
            sum += Math.pow(rank - (k + 1) / 2.0, 2);
        double correction = 1 - ties / (n * (Math.pow(k, 3) - k));
        statistic = correction > 0 ? 12.0 * n / (k * (k + 1)) * sum / correction : 0;
        pValue = Gamma.regularizedGammaQ((k - 1) / 2.0, statistic / 2); // chi-squared distribution with k - 1 degrees of freedom
        criticalDifference = criticalDifference(k, n);
    }

    static double criticalDifference(int algorithms, int problems) {
        return Q[algorithms - 2] * Math.sqrt(algorithms * (algorithms + 1) / (6.0 * problems));
    }

    /**
     * Verdicts for all pairs of algorithms, in the same order as {@link Comparison#verdicts}: 1 if the first one is
     * significantly better, -1 if the second one is significantly better, and 0 otherwise.
     */
    int[] verdicts() {
        int k = averageRanks.length;
        int[] verdicts = new int[k * (k - 1) / 2];
        if (pValue >= ALPHA) return verdicts;
        int i = 0;
        for (int a = 0; a < k; a++) {
            for (int b = a + 1; b < k; b++, i++) {
                double difference = averageRanks[b] - averageRanks[a];
                verdicts[i] = Math.abs(difference) > criticalDifference ? (int) Math.signum(difference) : 0;
            }
        }
        return verdicts;
    }

    /**
     * Friedman tests for a comparison. At each cutpoint, the value of an algorithm on a problem is its mean error over
     * the runs. The test has no overall version, because the cutpoints are not independent. For {@link Comparison#OVERALL},
     * the ranks of an algorithm on a problem are therefore averaged over all cutpoints, and the test uses these averages
     * as the values, so there is still only one value per problem.
     *
     * @param results [algorithm][problem][run][cutpoint], only the runs used in the paper are included
     * @return one test per cutpoint, followed by the overall test
     */
    static Friedman[] tests(Comparison comparison, double[][][][] results) {
        int k = comparison.algorithms;
        double[][][] means = new double[Comparison.CUTPOINTS][comparison.problems][k];
        for (int a = 0; a < k; a++) {
            for (int p = 0; p < comparison.problems; p++) {
                for (int r = 0; r < comparison.runs; r++) {
                    double[] run = results[a][p][r];
                    for (int c = 0; c < Comparison.CUTPOINTS; c++)
                        means[c][p][a] += run[c] < Comparison.DRAW_LIMIT ? 0 : run[c]; // errors below the draw limit are equal
                }
                for (int c = 0; c < Comparison.CUTPOINTS; c++) // rounded, so that rounding errors don't break ties
                    means[c][p][a] = Math.rint(means[c][p][a] / comparison.runs / Comparison.DRAW_LIMIT);
            }
        }

        Friedman[] tests = new Friedman[Comparison.CUTPOINTS + 1];
        double[][] rankSums = new double[comparison.problems][k];
        for (int c = 0; c < Comparison.CUTPOINTS; c++) {
            tests[c] = new Friedman(means[c]);
            for (int p = 0; p < comparison.problems; p++) {
                double[] ranks = new Friedman(new double[][]{means[c][p]}).averageRanks;
                for (int a = 0; a < k; a++)
                    rankSums[p][a] += ranks[a];
            }
        }
        tests[Comparison.OVERALL] = new Friedman(rankSums);
        return tests;
    }

    /**
     * Indexes of the algorithms sorted by average rank, best first.
     */
    Integer[] ranking() {
        Integer[] order = new Integer[averageRanks.length];
        Arrays.setAll(order, a -> a);
        Arrays.sort(order, (a, b) -> Double.compare(averageRanks[a], averageRanks[b]));
        return order;
    }
}
