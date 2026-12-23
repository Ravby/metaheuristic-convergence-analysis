package si.um.feri.lpm;

import org.um.feri.ears.algorithms.DummyAlgorithm;
import org.um.feri.ears.algorithms.NumberAlgorithm;
import org.um.feri.ears.benchmark.Benchmark;
import org.um.feri.ears.statistic.rating_system.Player;
import org.um.feri.ears.statistic.rating_system.glicko2.Glicko2Rating;
import org.um.feri.ears.statistic.rating_system.glicko2.Glicko2RatingCalculator;
import org.um.feri.ears.statistic.rating_system.glicko2.TournamentResults;
import org.um.feri.ears.util.Util;

import java.io.File;
import java.io.IOException;
import java.nio.file.Files;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import java.util.Locale;

/**
 * One of the CEC 2024 comparisons, used in the sensitivity experiments: {@link RunMinRDSensitivity},
 * {@link RunDrawLimitSensitivity}, {@link RunOrderSensitivity}, {@link RunFalsePositiveSimulation} and {@link RunReliability}, and in the
 * comparison with the Friedman test: {@link RunFriedmanComparison}.
 * The ratings can be calculated in two ways:
 * <ul>
 *     <li>{@link #runTournament} uses the EARS benchmark, the same as the other run classes.</li>
 *     <li>{@link #scores} and {@link #ratings} only count the points of each algorithm, which makes thousands of
 *     repetitions possible. {@link #checkAgainstEars} checks that both ways give the same ratings.</li>
 * </ul>
 */
public class Comparison {

    static final int CUTPOINTS = 100;
    static final double DRAW_LIMIT = 1e-8;
    static final double MIN_RD = Glicko2RatingCalculator.DEFAULT_MIN_RATING_DEVIATION;
    static final int FINAL = CUTPOINTS - 1; // index of the final cutpoint
    static final int OVERALL = CUTPOINTS; // index of the overall rating, which comes after the cutpoints

    private static final String projectDir = System.getProperty("user.dir");
    private static final String outputDir = projectDir + File.separator + "experimental_results";

    final String title;
    final ArrayList<NumberAlgorithm> players;
    final int algorithms;
    final int problems;
    final int runs; // number of runs used in the paper
    final int availableRuns; // number of runs in the results files
    private final BenchmarkInfo info;
    private final int cutpointStep;
    private final double[][][][] results; // [algorithm][problem][run][cutpoint]

    private Comparison(String title, BenchmarkId benchmarkId, ArrayList<NumberAlgorithm> players, int runs) {
        this.title = title;
        this.runs = runs;
        this.players = players;
        info = BenchmarkManager.get(benchmarkId);
        algorithms = players.size();
        problems = info.numberOfProblems;
        availableRuns = info.runs;
        cutpointStep = info.k / CUTPOINTS;
        results = new double[algorithms][problems][][];
        for (int a = 0; a < algorithms; a++)
            for (int p = 0; p < problems; p++)
                results[a][p] = readResults(name(a), p);
    }

    /**
     * The same comparison with a different number of runs.
     */
    Comparison withRuns(int runs) {
        return new Comparison(this, runs);
    }

    private Comparison(Comparison other, int runs) {
        title = other.title;
        players = other.players;
        algorithms = other.algorithms;
        problems = other.problems;
        this.runs = runs;
        availableRuns = other.availableRuns;
        info = other.info;
        cutpointStep = other.cutpointStep;
        results = other.results;
    }

    /**
     * Loads the two bound constrained CEC 2024 comparisons.
     */
    static List<Comparison> boundConstrained() {
        Benchmark.printInfo = false;
        Locale.setDefault(Locale.US); //always use a decimal point in the saved files

        ArrayList<NumberAlgorithm> allAlgorithms = RunCec2024.officialAlgorithms();
        allAlgorithms.addAll(RunCec2024.additionalAlgorithms());

        return List.of(
                new Comparison("CEC 2024 bound constrained", BenchmarkId.CEC2024, RunCec2024.officialAlgorithms(), 10),
                new Comparison("CEC 2024 bound constrained with additional algorithms", BenchmarkId.CEC2024, allAlgorithms, 10));
    }

    /**
     * Loads all three CEC 2024 comparisons.
     */
    static List<Comparison> all() {
        List<Comparison> comparisons = new ArrayList<>(boundConstrained());

        ArrayList<NumberAlgorithm> cmopAlgorithms = new ArrayList<>();
        BenchmarkInfo cmop = BenchmarkManager.get(BenchmarkId.CEC2024CMOP);
        for (String name : cmop.algorithms)
            cmopAlgorithms.add(new DummyAlgorithm(name, resultsDir(cmop), DummyAlgorithm.FileFormat.CEC_RESULTS_FORMAT));

        comparisons.add(new Comparison("CEC 2024 constrained multi-objective", BenchmarkId.CEC2024CMOP, cmopAlgorithms, cmop.runs));
        return comparisons;
    }

    /**
     * Name of the algorithm without the asterisk.
     */
    String name(int algorithm) {
        return ((DummyAlgorithm) players.get(algorithm)).getAlgorithmName().replace("*", "");
    }

    /**
     * Number of pairs of algorithms.
     */
    int pairs() {
        return algorithms * (algorithms - 1) / 2;
    }

    /**
     * Number of games in the tournament at one cutpoint, or in the tournament with all cutpoints.
     */
    int games(int cutpoint) {
        return pairs() * problems * runs * (cutpoint == OVERALL ? CUTPOINTS : 1);
    }

    private static String resultsDir(BenchmarkInfo info) {
        return projectDir + File.separator + "results_files" + File.separator + info.name;
    }

    /**
     * Reads the results of all runs at every 10th of the 1000 recorded cutpoints, including the last one.
     */
    private double[][] readResults(String algorithm, int problem) {
        String problemName = info.id == BenchmarkId.CEC2024CMOP ? "SDC" + (problem + 1) : (problem + 1) + "_" + info.dimensions[0];
        File file = new File(resultsDir(info), algorithm + "_" + info.name + "_" + problemName + ".txt");
        double[][] values = new double[availableRuns][CUTPOINTS];
        try {
            List<String> lines = Files.readAllLines(file.toPath());
            for (int c = 0; c < CUTPOINTS; c++) {
                String[] line = lines.get((c + 1) * cutpointStep - 1).trim().split("[,\\s]+");
                for (int r = 0; r < availableRuns; r++)
                    values[r][c] = Double.parseDouble(line[r]);
            }
        } catch (IOException e) {
            throw new RuntimeException("Can't read " + file, e);
        }
        return values;
    }

    /**
     * Results from the files in the original order: [algorithm][problem][run][cutpoint].
     */
    double[][][][] originalResults() {
        return results;
    }

    /**
     * Runs the tournament in EARS.
     *
     * @param cutpoint index of the cutpoint (0 to 99), or {@link #OVERALL} for the games from all cutpoints
     */
    TournamentResults runTournament(int cutpoint, double drawLimit, double minRatingDeviation) {
        for (NumberAlgorithm player : players)
            ((DummyAlgorithm) player).resetRunNumbers();

        boolean overall = cutpoint == OVERALL;
        int k = overall ? info.k - 1 : (cutpoint + 1) * cutpointStep - 1;
        if (info.id == BenchmarkId.CEC2024CMOP) {
            Cec2024CmopStoredBenchmark benchmark = new Cec2024CmopStoredBenchmark(k);
            benchmark.wholeConvergenceGraph = overall;
            benchmark.cutpointStep = cutpointStep;
            benchmark.addAlgorithms(players);
            return run(benchmark, drawLimit, minRatingDeviation);
        }
        Cec2024StoredBenchmark benchmark = new Cec2024StoredBenchmark(k);
        benchmark.wholeConvergenceGraph = overall;
        benchmark.cutpointStep = cutpointStep;
        benchmark.addAlgorithms(players);
        return run(benchmark, drawLimit, minRatingDeviation);
    }

    private TournamentResults run(Benchmark<?, ?, ?, ?> benchmark, double drawLimit, double minRatingDeviation) {
        benchmark.drawLimit = drawLimit;
        benchmark.minRatingDeviation = minRatingDeviation;
        benchmark.setCalculateTrueSkill(false);
        benchmark.setDisplayRatingCharts(false);
        benchmark.setDisplayAdvancedStats(false);
        benchmark.run(runs);
        return benchmark.getTournamentResults();
    }

    /**
     * Ratings from an EARS tournament, in the order of the algorithms.
     */
    Glicko2Rating[] ratings(TournamentResults tournamentResults) {
        Glicko2Rating[] ratings = new Glicko2Rating[algorithms];
        for (int a = 0; a < algorithms; a++)
            ratings[a] = tournamentResults.getPlayer(players.get(a).getId()).getGlicko2Rating();
        return ratings;
    }

    /**
     * Counts the points of each algorithm (win = 1, draw = 0.5) at every cutpoint. The first run of one algorithm is
     * compared with the first run of the others, the second with the second, and so on.
     *
     * @param values [algorithm][problem][run][cutpoint], only the first {@link #runs} runs are used
     * @return points [cutpoint][algorithm], with the sum over all cutpoints at {@link #OVERALL}
     */
    double[][] scores(double[][][][] values) {
        double[][] scores = new double[CUTPOINTS + 1][algorithms];
        double[] points = new double[CUTPOINTS];
        for (int a = 0; a < algorithms; a++) {
            for (int b = a + 1; b < algorithms; b++) {
                Arrays.fill(points, 0);
                for (int p = 0; p < problems; p++) {
                    for (int r = 0; r < runs; r++) {
                        double[] first = values[a][p][r];
                        double[] second = values[b][p][r];
                        for (int c = 0; c < CUTPOINTS; c++) {
                            double difference = first[c] - second[c];
                            points[c] += Math.abs(difference) < DRAW_LIMIT ? 0.5 : difference < 0 ? 1 : 0;
                        }
                    }
                }
                for (int c = 0; c < CUTPOINTS; c++) {
                    scores[c][a] += points[c];
                    scores[c][b] += problems * runs - points[c];
                }
            }
        }
        for (int c = 0; c < CUTPOINTS; c++)
            for (int a = 0; a < algorithms; a++)
                scores[OVERALL][a] += scores[c][a];
        return scores;
    }

    /**
     * Glicko-2 ratings for the given points. All algorithms start with the same rating and all games are played in one
     * rating period, so the rating depends only on the number of points and games.
     */
    Glicko2Rating[] ratings(double[] points, int cutpoint, double minRatingDeviation) {
        int gamesPerAlgorithm = 2 * games(cutpoint) / algorithms;
        Glicko2Rating[] ratings = new Glicko2Rating[algorithms];
        for (int a = 0; a < algorithms; a++)
            ratings[a] = rating(points[a], gamesPerAlgorithm, minRatingDeviation);
        return ratings;
    }

    private static Glicko2Rating rating(double points, int games, double minRatingDeviation) {
        double phi = 350 / Glicko2Rating.GLICKO2_CONSTANT;
        double sigma = 0.06;
        double tau = 0.5;
        double g = 1 / Math.sqrt(1 + 3 * phi * phi / (Math.PI * Math.PI));
        double v = 1 / (games * g * g * 0.25); // the expected outcome of every game is 0.5
        double sum = g * (points - 0.5 * games);
        double delta = v * sum;

        //new volatility, calculated in the same way as in EARS
        double a = Math.log(sigma * sigma);
        double x = a;
        double previousX;
        do {
            double ex = Math.exp(x);
            double d = phi * phi + v + ex;
            double h1 = -(x - a) / (tau * tau) - 0.5 * ex / d + 0.5 * ex * (delta / d) * (delta / d);
            double h2 = -1 / (tau * tau) - 0.5 * ex * (phi * phi + v) / (d * d) + 0.5 * delta * delta * ex * (phi * phi + v - ex) / (d * d * d);
            previousX = x;
            x -= h1 / h2;
        } while (Math.abs(x - previousX) > 1e-7);
        sigma = Math.exp(x / 2);

        double newPhi = 1 / Math.sqrt(1 / (phi * phi + sigma * sigma) + 1 / v);
        double rating = Glicko2Rating.getGlicko2Rating(newPhi * newPhi * sum);
        double ratingDeviation = Math.max(minRatingDeviation, Glicko2Rating.getGlicko2RatingDeviation(newPhi));
        return new Glicko2Rating(rating, ratingDeviation, sigma);
    }

    /**
     * Stops the program if {@link #scores} and {@link #ratings} don't give the same ratings as EARS.
     */
    void checkAgainstEars() {
        double[][] scores = scores(results);
        double maxDifference = 0;
        for (int c : new int[]{0, CUTPOINTS / 2, FINAL, OVERALL}) {
            Glicko2Rating[] expected = ratings(runTournament(c, DRAW_LIMIT, 0));
            Glicko2Rating[] actual = ratings(scores[c], c, 0);
            for (int a = 0; a < algorithms; a++) {
                maxDifference = Math.max(maxDifference, Math.abs(expected[a].getRating() - actual[a].getRating()));
                maxDifference = Math.max(maxDifference, Math.abs(expected[a].getRatingDeviation() - actual[a].getRatingDeviation()));
            }
        }
        if (maxDifference > 1e-6)
            throw new IllegalStateException(title + ": the ratings differ from EARS by " + maxDifference);
        System.out.println(title + ": the ratings match EARS");
    }

    /**
     * Two algorithms differ significantly if their rating intervals don't overlap.
     *
     * @return 1 if a is significantly better, -1 if b is significantly better, and 0 otherwise
     */
    static int verdict(Glicko2Rating a, Glicko2Rating b) {
        double difference = a.getRating() - b.getRating();
        double limit = 2 * (a.getRatingDeviation() + b.getRatingDeviation());
        return difference > limit ? 1 : difference < -limit ? -1 : 0;
    }

    /**
     * Verdicts for all pairs of algorithms.
     */
    static int[] verdicts(Glicko2Rating[] ratings) {
        int[] verdicts = new int[ratings.length * (ratings.length - 1) / 2];
        int i = 0;
        for (int a = 0; a < ratings.length; a++)
            for (int b = a + 1; b < ratings.length; b++)
                verdicts[i++] = verdict(ratings[a], ratings[b]);
        return verdicts;
    }

    /**
     * Number of significant differences.
     */
    static int significant(int[] verdicts) {
        int count = 0;
        for (int verdict : verdicts)
            if (verdict != 0) count++;
        return count;
    }

    /**
     * Number of pairs with a different verdict.
     */
    static int different(int[] first, int[] second) {
        int count = 0;
        for (int i = 0; i < first.length; i++)
            if (first[i] != second[i]) count++;
        return count;
    }

    /**
     * Names of the pairs with a different verdict.
     */
    String differentPairs(int[] first, int[] second) {
        List<String> names = new ArrayList<>();
        int i = 0;
        for (int a = 0; a < algorithms; a++)
            for (int b = a + 1; b < algorithms; b++, i++)
                if (first[i] != second[i]) names.add(name(a) + " - " + name(b));
        return names.isEmpty() ? "/" : String.join(", ", names);
    }

    /**
     * Indexes of the algorithms sorted by rating, best first.
     */
    Integer[] ranking(Glicko2Rating[] ratings) {
        Integer[] order = new Integer[algorithms];
        for (int a = 0; a < algorithms; a++) order[a] = a;
        Arrays.sort(order, (a, b) -> Double.compare(ratings[b].getRating(), ratings[a].getRating()));
        return order;
    }

    /**
     * Number of draws in an EARS tournament.
     */
    static int draws(TournamentResults tournamentResults) {
        int draws = 0;
        for (Player player : tournamentResults.getPlayers())
            draws += player.getSumWinLossDraw().getDraw();
        return draws / 2; // each draw is counted for both players
    }

    /**
     * Prints the text and saves it in experimental_results/Sensitivity.
     */
    static void save(String fileName, StringBuilder text) {
        save("Sensitivity", fileName, text);
    }

    /**
     * Prints the text and saves it in the given folder in experimental_results.
     */
    static void save(String folder, String fileName, StringBuilder text) {
        write(folder, fileName, text);
        System.out.println(text);
    }

    /**
     * Saves the text in the given folder in experimental_results.
     */
    static void write(String folder, String fileName, StringBuilder text) {
        File directory = new File(outputDir, folder);
        directory.mkdirs();
        Util.writeToFile(directory + File.separator + fileName, text.toString());
    }
}
