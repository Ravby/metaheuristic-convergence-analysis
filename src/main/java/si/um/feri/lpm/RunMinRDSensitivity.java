package si.um.feri.lpm;

import org.um.feri.ears.statistic.rating_system.glicko2.Glicko2Rating;

/**
 * Repeats the comparisons with different minimum values of the rating deviation (RDmin) and counts the significant
 * differences. RDmin changes only the width of the rating intervals, not the ratings.
 * The results are saved in experimental_results/Sensitivity/min_RD.txt.
 */
public class RunMinRDSensitivity {

    private static final double[] MIN_RDS = {0, 10, 20, 30, 40, 50}; // 0 = no lower bound

    public static void main(String[] args) {

        StringBuilder sb = new StringBuilder("Number of significant differences for different values of RDmin (0 = no lower bound)\n");
        for (Comparison comparison : Comparison.all()) {
            sb.append("\n").append(comparison.title).append(", ").append(comparison.pairs()).append(" pairs, ").append(comparison.runs).append(" runs\n");
            sb.append(String.format("%-6s | %8s %12s | %8s %12s | %15s\n", "RDmin", "final RD", "significant", "over. RD", "significant", "all cutpoints"));
            for (double minRD : MIN_RDS) {
                Glicko2Rating[] last = comparison.ratings(comparison.runTournament(Comparison.FINAL, Comparison.DRAW_LIMIT, minRD));
                Glicko2Rating[] overall = comparison.ratings(comparison.runTournament(Comparison.OVERALL, Comparison.DRAW_LIMIT, minRD));
                int significant = 0;
                for (int c = 0; c < Comparison.CUTPOINTS; c++)
                    significant += Comparison.significant(Comparison.verdicts(comparison.ratings(comparison.runTournament(c, Comparison.DRAW_LIMIT, minRD))));

                sb.append(String.format("%-6.0f | %8.1f %12d | %8.1f %12d | %14.1f%%\n", minRD,
                        last[0].getRatingDeviation(), Comparison.significant(Comparison.verdicts(last)),
                        overall[0].getRatingDeviation(), Comparison.significant(Comparison.verdicts(overall)),
                        100.0 * significant / (comparison.pairs() * Comparison.CUTPOINTS)));
            }
        }
        sb.append("\nfinal = final cutpoint, over. = overall rating, all cutpoints = share of significant differences at all 100 cutpoints\n");
        Comparison.save("min_RD.txt", sb);
    }
}
