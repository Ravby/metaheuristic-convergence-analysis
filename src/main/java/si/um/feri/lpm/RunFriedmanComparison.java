package si.um.feri.lpm;

import org.um.feri.ears.statistic.rating_system.glicko2.Glicko2Rating;

import java.util.Arrays;
import java.util.List;
import java.util.SplittableRandom;
import java.util.stream.IntStream;

/**
 * Compares the ratings with the Friedman test and the Nemenyi post-hoc test (see {@link Friedman}) on the CEC 2024 bound
 * constrained comparisons, at the final cutpoint, over the entire run, and at each of the 100 cutpoints. The false
 * positives of both methods are estimated with the same simulated comparisons as in {@link RunFalsePositiveSimulation}.
 * The results are saved in experimental_results/Friedman. The average ranks are saved for every algorithm, and are
 * plotted with PlotCec2024Friedman.
 */
public class RunFriedmanComparison {

    private static final int REPETITIONS = 10000;
    private static final long SEED = 1;
    private static final List<String> FOLDERS = List.of("Official algorithms", "With additional algorithms");

    public static void main(String[] args) {

        StringBuilder sb = new StringBuilder("Comparison of the ratings with the Friedman and Nemenyi tests (significance level " + Friedman.ALPHA + ")\n");
        List<Comparison> comparisons = Comparison.boundConstrained();
        for (int i = 0; i < comparisons.size(); i++) {
            Comparison comparison = comparisons.get(i);
            comparison.checkAgainstEars();

            Glicko2Rating[][] ratings = ratings(comparison, comparison.originalResults());
            Friedman[] tests = Friedman.tests(comparison, comparison.originalResults());
            saveRanks(comparison, tests, FOLDERS.get(i));

            sb.append("\n").append(comparison.title).append(", ").append(comparison.algorithms).append(" algorithms, ")
                    .append(comparison.pairs()).append(" pairs, ").append(comparison.runs).append(" runs\n");
            append(sb, comparison, "Final cutpoint", ratings[Comparison.FINAL], tests[Comparison.FINAL]);
            append(sb, comparison, "Overall", ratings[Comparison.OVERALL], tests[Comparison.OVERALL]);
            appendCutpoints(sb, comparison, ratings, tests);
            appendFalsePositives(sb, comparison);
        }
        Comparison.save("Friedman", "friedman_comparison.txt", sb);
    }

    private static Glicko2Rating[][] ratings(Comparison comparison, double[][][][] results) {
        double[][] scores = comparison.scores(results);
        Glicko2Rating[][] ratings = new Glicko2Rating[scores.length][];
        for (int c = 0; c < scores.length; c++)
            ratings[c] = comparison.ratings(scores[c], c, Comparison.MIN_RD);
        return ratings;
    }

    private static void append(StringBuilder sb, Comparison comparison, String title, Glicko2Rating[] ratings, Friedman test) {
        sb.append(String.format("%s: Friedman statistic %.2f, p = %.2e, CD = %.3f\n", title, test.statistic, test.pValue, test.criticalDifference));
        List<Integer> friedmanOrder = Arrays.asList(test.ranking());
        int position = 1;
        for (int a : comparison.ranking(ratings))
            sb.append(String.format("  %2d. %-11s rating %7.1f | average rank %6.3f (%d.)\n", position++, comparison.name(a),
                    ratings[a].getRating(), test.averageRanks[a], friedmanOrder.indexOf(a) + 1));

        int[] ratingVerdicts = Comparison.verdicts(ratings);
        int[] friedmanVerdicts = test.verdicts();
        sb.append(String.format("  Kendall's tau %.3f\n", kendall(ratings, test)));
        sb.append(String.format("  significant pairs: rating %d, Friedman %d, both %d, opposite %d\n", Comparison.significant(ratingVerdicts),
                Comparison.significant(friedmanVerdicts), both(ratingVerdicts, friedmanVerdicts, 1), both(ratingVerdicts, friedmanVerdicts, -1)));
        sb.append("  only rating: ").append(onlyFirst(comparison, ratingVerdicts, friedmanVerdicts)).append("\n");
        sb.append("  only Friedman: ").append(onlyFirst(comparison, friedmanVerdicts, ratingVerdicts)).append("\n");
    }

    private static void appendCutpoints(StringBuilder sb, Comparison comparison, Glicko2Rating[][] ratings, Friedman[] tests) {
        int rating = 0, friedman = 0, both = 0, opposite = 0, same = 0, sameRanking = 0, sameBest = 0;
        double[] tau = new double[Comparison.CUTPOINTS];
        for (int c = 0; c < Comparison.CUTPOINTS; c++) {
            int[] ratingVerdicts = Comparison.verdicts(ratings[c]);
            int[] friedmanVerdicts = tests[c].verdicts();
            rating += Comparison.significant(ratingVerdicts);
            friedman += Comparison.significant(friedmanVerdicts);
            both += both(ratingVerdicts, friedmanVerdicts, 1);
            opposite += both(ratingVerdicts, friedmanVerdicts, -1);
            same += comparison.pairs() - Comparison.different(ratingVerdicts, friedmanVerdicts);
            tau[c] = kendall(ratings[c], tests[c]);
            if (Arrays.equals(comparison.ranking(ratings[c]), tests[c].ranking())) sameRanking++;
            if (comparison.ranking(ratings[c])[0].equals(tests[c].ranking()[0])) sameBest++;
        }
        double all = comparison.pairs() * Comparison.CUTPOINTS / 100.0;
        sb.append("All 100 cutpoints\n");
        sb.append(String.format("  Kendall's tau %.3f on average, at least %.3f\n", Arrays.stream(tau).average().orElse(0), Arrays.stream(tau).min().orElse(0)));
        sb.append(String.format("  same ranking at %d cutpoints, same best algorithm at %d cutpoints\n", sameRanking, sameBest));
        sb.append(String.format("  same verdict for %.2f%% of the pairs\n", same / all));
        sb.append(String.format("  significant pairs: rating %.2f%%, Friedman %.2f%%, both %.2f%%, opposite %.2f%%\n", rating / all, friedman / all, both / all, opposite / all));
    }

    private static void appendFalsePositives(StringBuilder sb, Comparison comparison) {
        // [final, overall, any cutpoint][repetition]
        boolean[][] rating = new boolean[3][REPETITIONS];
        boolean[][] friedman = new boolean[3][REPETITIONS];
        IntStream.range(0, REPETITIONS).parallel().forEach(i -> {
            double[][][][] dealt = RunFalsePositiveSimulation.dealRuns(comparison, new SplittableRandom(SEED + i));
            Glicko2Rating[][] ratings = ratings(comparison, dealt);
            Friedman[] tests = Friedman.tests(comparison, dealt);
            for (int c = 0; c <= Comparison.OVERALL; c++) {
                boolean ratingFound = Comparison.significant(Comparison.verdicts(ratings[c])) > 0;
                boolean friedmanFound = Comparison.significant(tests[c].verdicts()) > 0;
                if (c == Comparison.FINAL) {
                    rating[0][i] = ratingFound;
                    friedman[0][i] = friedmanFound;
                }
                int column = c == Comparison.OVERALL ? 1 : 2;
                rating[column][i] |= ratingFound;
                friedman[column][i] |= friedmanFound;
            }
        });
        sb.append(String.format("At least one false positive among equally good algorithms, %d simulated comparisons\n", REPETITIONS));
        sb.append(String.format("  %-9s %9s %9s %13s\n", "", "final", "overall", "any cutpoint"));
        sb.append(String.format("  %-9s %8.2f%% %8.2f%% %12.2f%%\n", "rating", share(rating[0]), share(rating[1]), share(rating[2])));
        sb.append(String.format("  %-9s %8.2f%% %8.2f%% %12.2f%%\n", "Friedman", share(friedman[0]), share(friedman[1]), share(friedman[2])));
    }

    private static double share(boolean[] found) {
        return 100.0 * IntStream.range(0, found.length).filter(i -> found[i]).count() / found.length;
    }

    /**
     * Number of pairs that are significant with both methods, in the same (1) or in the opposite (-1) direction.
     */
    private static int both(int[] first, int[] second, int direction) {
        return (int) IntStream.range(0, first.length).filter(i -> first[i] * second[i] == direction).count();
    }

    private static String onlyFirst(Comparison comparison, int[] first, int[] second) {
        int[] unconfirmed = new int[first.length];
        for (int i = 0; i < first.length; i++)
            unconfirmed[i] = second[i] == 0 ? first[i] : 0;
        return comparison.differentPairs(unconfirmed, new int[first.length]);
    }

    /**
     * Kendall's tau-b between the ratings and the average ranks: 1 for the same ranking, -1 for the reversed one.
     */
    private static double kendall(Glicko2Rating[] ratings, Friedman test) {
        int sum = 0, untiedRatings = 0, untiedRanks = 0;
        for (int a = 0; a < ratings.length; a++) {
            for (int b = a + 1; b < ratings.length; b++) {
                double rating = Math.signum(ratings[a].getRating() - ratings[b].getRating());
                double difference = test.averageRanks[b] - test.averageRanks[a];
                double rank = Math.abs(difference) < 1e-9 ? 0 : Math.signum(difference);
                sum += (int) (rating * rank);
                if (rating != 0) untiedRatings++;
                if (rank != 0) untiedRanks++;
            }
        }
        return sum / Math.sqrt((double) untiedRatings * untiedRanks);
    }

    /**
     * Saves the average rank and half of the critical difference at every cutpoint. Two algorithms differ significantly
     * if their bands (average rank +- CD/2) don't overlap.
     */
    private static void saveRanks(Comparison comparison, Friedman[] tests, String folder) {
        for (int a = 0; a < comparison.algorithms; a++) {
            StringBuilder sb = new StringBuilder(comparison.name(a) + "\n");
            for (int c = 0; c < Comparison.CUTPOINTS; c++)
                sb.append(tests[c].averageRanks[a]).append(" ").append(tests[c].criticalDifference / 2).append("\n");
            Comparison.write("Friedman/" + folder, comparison.name(a) + "_rank_band.txt", sb);
        }
    }
}
