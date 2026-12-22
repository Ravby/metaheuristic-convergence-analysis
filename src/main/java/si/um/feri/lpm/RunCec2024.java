package si.um.feri.lpm;

import org.um.feri.ears.algorithms.DummyAlgorithm;
import org.um.feri.ears.algorithms.NumberAlgorithm;
import org.um.feri.ears.benchmark.Benchmark;
import org.um.feri.ears.statistic.rating_system.Player;
import org.um.feri.ears.statistic.rating_system.glicko2.TournamentResults;
import org.um.feri.ears.util.Util;

import java.io.File;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.Locale;

/**
 * Runs all CEC 2024 bound constrained experiments. Each experiment is saved in its own folder in
 * experimental_results/CEC2024, and existing files in that folder are overwritten.
 */
public class RunCec2024 {

    private static final BenchmarkInfo cec2024 = BenchmarkManager.get(BenchmarkId.CEC2024);
    private static final String projectDir = System.getProperty("user.dir");
    private static final String algorithmResultsDir = projectDir + File.separator + "results_files" + File.separator + cec2024.name;
    private static final String experimentalResultsDir = projectDir + File.separator + "experimental_results" + File.separator + cec2024.name;

    public static void main(String[] args) {

        Benchmark.printInfo = false;
        Locale.setDefault(Locale.US); //always use a decimal point in the saved files

        //official algorithms, different numbers of runs
        runExperiment(officialAlgorithms(), 1, "r1", "", false);
        runExperiment(officialAlgorithms(), 10, "r10", "", true);
        runExperiment(officialAlgorithms(), 15, "r15", "", false);
        runExperiment(officialAlgorithms(), 25, "r25", "", false);

        //official and additional algorithms
        ArrayList<NumberAlgorithm> allAlgorithms = officialAlgorithms();
        allAlgorithms.addAll(additionalAlgorithms());
        runExperiment(allAlgorithms, 10, "With additional algorithms", "_additional_algorithms", true);
    }

    static ArrayList<NumberAlgorithm> officialAlgorithms() {
        ArrayList<NumberAlgorithm> players = new ArrayList<>();
        players.add(algorithm("jSOa", "jSOa"));
        players.add(algorithm("L-SRTDE", "L-SRTDE"));
        players.add(algorithm("BlockEA", "BlockEA"));
        players.add(algorithm("iEACOP", "iEACOP"));
        players.add(algorithm("mLSHADE-RL", "mLSHADE-RL"));
        players.add(algorithm("RDE", "RDE"));
        return players;
    }

    /**
     * Algorithms which didn't compete in the official competition, marked with an asterisk.
     */
    static ArrayList<NumberAlgorithm> additionalAlgorithms() {
        ArrayList<NumberAlgorithm> players = new ArrayList<>();
        //reference algorithms
        players.add(algorithm("LSHADE*", "LSHADE"));
        players.add(algorithm("GWO*", "GWO"));
        players.add(algorithm("RS*", "RS"));
        players.add(algorithm("PSO*", "PSO"));
        //new highly cited with source code
        players.add(algorithm("SFOA*", "SFOA"));
        players.add(algorithm("APO*", "APO"));
        players.add(algorithm("HOA*", "HOA"));
        players.add(algorithm("PO*", "PO"));
        return players;
    }

    private static DummyAlgorithm algorithm(String name, String nameInFile) {
        return new DummyAlgorithm(name, nameInFile, algorithmResultsDir, DummyAlgorithm.FileFormat.CEC_RESULTS_FORMAT);
    }

    /**
     * @param players       algorithms to compare
     * @param runs          number of runs used, starting with the first one
     * @param folder        folder in experimental_results/CEC2024 where the results are saved
     * @param fileSuffix    added to the names of the final and overall results files
     * @param overallRating also calculate the overall rating across all cutpoints (slow)
     */
    private static void runExperiment(ArrayList<NumberAlgorithm> players, int runs, String folder, String fileSuffix, boolean overallRating) {

        System.out.println("Running " + folder + ": " + players.size() + " algorithms, " + runs + " runs");
        String outputDir = experimentalResultsDir + File.separator + folder;
        new File(outputDir).mkdirs();

        //separate tournament at each cutpoint
        resetRunNumbers(players);
        HashMap<String, StringBuilder> playerRatings = new HashMap<>();
        for (int k = 0; k < cec2024.k; k++) {
            TournamentResults tournamentResults = runTournament(new Cec2024StoredBenchmark(k), players, runs);
            for (Player player : tournamentResults.getPlayers()) {
                playerRatings.computeIfAbsent(player.getId(), id -> new StringBuilder())
                        .append(player.getGlicko2Rating().getRating()).append(" ")
                        .append(player.getGlicko2Rating().getRatingDeviation()).append("\n");
            }
            //save final results
            if (k + 1 == cec2024.k) {
                tournamentResults.saveToFile(outputDir + File.separator + cec2024.name + "_final_results" + fileSuffix);
            }
        }

        //save rating interval bands, without the asterisk, which is added when the bands are plotted
        for (String playerId : playerRatings.keySet()) {
            String name = playerId.replace("*", "");
            Util.writeToFile(outputDir + File.separator + name + "_rating_interval_band.txt", name + "\n" + playerRatings.get(playerId));
        }

        if (!overallRating)
            return;

        //single tournament with the games from all cutpoints
        resetRunNumbers(players);
        int cutpointStep = 10;  // every 10th of the 1000 cutpoints
        int cutpointsUsed = (cec2024.k + cutpointStep - 1) / cutpointStep;

        Cec2024StoredBenchmark benchmark = new Cec2024StoredBenchmark();
        benchmark.wholeConvergenceGraph = true;
        benchmark.cutpointStep = cutpointStep;
        runTournament(benchmark, players, runs)
                .saveToFile(outputDir + File.separator + cec2024.name + "_" + cutpointsUsed + "CP_whole_convergence_graph" + fileSuffix);
    }

    private static TournamentResults runTournament(Cec2024StoredBenchmark benchmark, ArrayList<NumberAlgorithm> players, int runs) {
        benchmark.setDisplayRatingCharts(false);
        benchmark.setDisplayAdvancedStats(false);
        benchmark.addAlgorithms(players);
        benchmark.run(runs);
        return benchmark.getTournamentResults();
    }

    /**
     * Starts again from the first run, so every tournament uses the same runs.
     */
    private static void resetRunNumbers(ArrayList<NumberAlgorithm> players) {
        for (NumberAlgorithm player : players) {
            ((DummyAlgorithm) player).resetRunNumbers();
        }
    }
}
