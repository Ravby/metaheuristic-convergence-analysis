package si.um.feri.lpm;

import org.um.feri.ears.statistic.rating_system.glicko2.Glicko2Rating;
import org.um.feri.ears.statistic.rating_system.glicko2.TournamentResults;

import java.util.Arrays;

/**
 * Repeats the comparisons with different draw limits and compares the ratings, rankings and significant differences with
 * those obtained with the draw limit used in the paper (1e-8).
 * The results are saved in experimental_results/Sensitivity/draw_limit.txt.
 */
public class RunDrawLimitSensitivity {

    // with the smallest positive number only identical results are a draw
    private static final double[] DRAW_LIMITS = {Double.MIN_VALUE, 1e-10, 1e-8, 1e-6, 1e-4, 1e-2, 1};

    public static void main(String[] args) {

        StringBuilder sb = new StringBuilder("Comparison of different draw limits with the limit 1e-8 (0 = only identical results are a draw)\n");
        for (Comparison comparison : Comparison.all()) {
            sb.append("\n").append(comparison.title).append(", ").append(comparison.pairs()).append(" pairs, ").append(comparison.runs).append(" runs\n");

            for (int cutpoint : new int[]{Comparison.FINAL, Comparison.OVERALL}) {
                Glicko2Rating[] reference = comparison.ratings(comparison.runTournament(cutpoint, Comparison.DRAW_LIMIT, Comparison.MIN_RD));
                int[] referenceVerdicts = Comparison.verdicts(reference);

                sb.append(cutpoint == Comparison.FINAL ? "Final cutpoint\n" : "Overall rating\n");
                sb.append(String.format("  %-6s %8s %12s %14s %12s   %s\n", "limit", "draws", "max change", "same ranking", "significant", "pairs with a different verdict"));
                for (double drawLimit : DRAW_LIMITS) {
                    TournamentResults tournamentResults = comparison.runTournament(cutpoint, drawLimit, Comparison.MIN_RD);
                    Glicko2Rating[] ratings = comparison.ratings(tournamentResults);
                    int[] verdicts = Comparison.verdicts(ratings);
                    double maxChange = 0;
                    for (int a = 0; a < ratings.length; a++)
                        maxChange = Math.max(maxChange, Math.abs(ratings[a].getRating() - reference[a].getRating()));

                    sb.append(String.format("  %-6s %7.2f%% %12.1f %14s %12d   %s\n", label(drawLimit),
                            100.0 * Comparison.draws(tournamentResults) / comparison.games(cutpoint), maxChange,
                            Arrays.equals(comparison.ranking(reference), comparison.ranking(ratings)) ? "yes" : "no",
                            Comparison.significant(verdicts), comparison.differentPairs(referenceVerdicts, verdicts)));
                }
            }

            int[][] referenceVerdicts = verdictsAtAllCutpoints(comparison, Comparison.DRAW_LIMIT);
            sb.append("All cutpoints\n");
            for (double drawLimit : DRAW_LIMITS) {
                int[][] verdicts = verdictsAtAllCutpoints(comparison, drawLimit);
                int different = 0;
                for (int c = 0; c < Comparison.CUTPOINTS; c++)
                    different += Comparison.different(referenceVerdicts[c], verdicts[c]);
                sb.append(String.format("  %-6s same verdict: %.2f%%\n", label(drawLimit), 100 - 100.0 * different / (comparison.pairs() * Comparison.CUTPOINTS)));
            }
        }
        sb.append("\nmax change = largest change of a rating, significant = number of significant differences\n");
        Comparison.save("draw_limit.txt", sb);
    }

    private static int[][] verdictsAtAllCutpoints(Comparison comparison, double drawLimit) {
        int[][] verdicts = new int[Comparison.CUTPOINTS][];
        for (int c = 0; c < Comparison.CUTPOINTS; c++)
            verdicts[c] = Comparison.verdicts(comparison.ratings(comparison.runTournament(c, drawLimit, Comparison.MIN_RD)));
        return verdicts;
    }

    private static String label(double drawLimit) {
        if (drawLimit == Double.MIN_VALUE) return "0";
        return drawLimit == 1 ? "1" : String.format("%.0e", drawLimit);
    }
}
