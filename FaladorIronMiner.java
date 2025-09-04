import org.dreambot.api.methods.container.impl.Inventory;
import org.dreambot.api.methods.container.impl.bank.Bank;
import org.dreambot.api.methods.container.impl.bank.BankLocation;
import org.dreambot.api.methods.container.impl.equipment.Equipment;
import org.dreambot.api.methods.dialogues.Dialogues;
import org.dreambot.api.methods.interactive.GameObjects;
import org.dreambot.api.methods.interactive.Players;
import org.dreambot.api.methods.map.Area;
import org.dreambot.api.methods.map.Tile;
import org.dreambot.api.methods.skills.Skill;
import org.dreambot.api.methods.skills.Skills;
import org.dreambot.api.methods.walking.impl.Walking;
import org.dreambot.api.methods.world.World;
import org.dreambot.api.methods.world.Worlds;
import org.dreambot.api.methods.worldhopper.WorldHopper;
import org.dreambot.api.script.AbstractScript;
import org.dreambot.api.script.Category;
import org.dreambot.api.script.ScriptManifest;
import org.dreambot.api.utilities.Sleep;
import org.dreambot.api.wrappers.interactive.GameObject;
import org.dreambot.api.input.Mouse;
import org.dreambot.api.input.mouse.algorithm.MouseAlgorithm;
import org.dreambot.api.input.mouse.destination.AbstractMouseDestination;
import org.dreambot.api.input.event.impl.mouse.MouseButton;
import org.dreambot.api.methods.Calculations;
import java.awt.Point;
import java.util.Arrays;
import java.util.HashMap;
import java.util.Map;
import java.util.Random;

@ScriptManifest(author = "Clark1816", name = "FaladorIronMiner", version = 1.0, description = "Mines iron south of Falador (F2P) - No Timeouts, switches world if both spots occupied", category = Category.MINING)
public class FaladorIronMiner extends AbstractScript {

    private enum State {
        CHECK_PICKAXE,
        GO_TO_MINE,
        MINE,
        GO_TO_BANK,
        BANK,
        RETURN_TO_MINE
    }

    private State currentState = State.CHECK_PICKAXE;

    private static final String PICKAXE_NAME = "pickaxe"; // Matches any pickaxe (e.g., "Iron pickaxe")
    private static final Area BANK_AREA = BankLocation.FALADOR_EAST.getArea(5);
    private static final Area MINE_AREA = new Area(2972, 3246, 2982, 3256, 0); // Area around 2977, 3251 (±5 tiles)
    private static final Tile MINE_CENTER = new Tile(2977, 3251, 0); // Target tile south of Falador
    private static final Tile ROCK_1 = new Tile(2982, 3233, 0); // First iron rock tile
    private static final Tile ROCK_2 = new Tile(2969, 3241, 0); // Second iron rock tile
    private static final int[] IRON_ROCK_IDS = {11364, 11365}; // Iron rock IDs (full/depleted)
    private Tile targetRock = ROCK_1; // Default to spot 1

    private static final Map<String, Integer> PICKAXE_REQUIREMENTS = new HashMap<>();
    static {
        PICKAXE_REQUIREMENTS.put("Bronze pickaxe", 1);
        PICKAXE_REQUIREMENTS.put("Iron pickaxe", 1);
        PICKAXE_REQUIREMENTS.put("Steel pickaxe", 6);
        PICKAXE_REQUIREMENTS.put("Mithril pickaxe", 21);
        PICKAXE_REQUIREMENTS.put("Adamant pickaxe", 31);
        PICKAXE_REQUIREMENTS.put("Rune pickaxe", 41);
    }

    private static final String[] PICKAXE_ORDER = {"Rune pickaxe", "Adamant pickaxe", "Mithril pickaxe", "Steel pickaxe", "Iron pickaxe", "Bronze pickaxe"};

    @Override
    public void onStart() {
        log("Falador Iron Miner starting...");
        Mouse.setMouseAlgorithm(new FittsLawMouseAlgorithmWithBezierCurves());
    }

    @Override
    public int onLoop() {
        // Handle level up dialogue
        if (Dialogues.inDialogue()) {
            Dialogues.continueDialogue();
            Sleep.sleep(1000, 2000); // Brief delay after continuing dialogue
        }
        if (currentState == State.CHECK_PICKAXE) {
            if (!hasBestPickaxe()) {
                log("Better pickaxe available or no pickaxe found! Heading to bank to withdraw one.");
                currentState = State.GO_TO_BANK;
            } else {
                log("Best pickaxe equipped - Ready to proceed!");
                currentState = State.GO_TO_MINE;
            }
        }
        if (currentState == State.GO_TO_MINE) {
            if (!MINE_AREA.contains(Players.getLocal())) {
                log("Walking to mining area south of Falador...");
                Walking.walk(MINE_CENTER);
                Sleep.sleep(1000); // Brief delay to allow movement
            } else {
                log("Already at mining area!");
                currentState = State.MINE;
            }
        }
        if (currentState == State.MINE) {
            if (Inventory.isFull()) {
                currentState = State.GO_TO_BANK;
            } else if (targetRock != null && !Players.getLocal().isAnimating()) {
                GameObject ironRock = GameObjects.closest(o -> o != null && Arrays.stream(IRON_ROCK_IDS).anyMatch(id -> id == o.getID()) && o.getTile().distance(targetRock) <= 4);
                if (ironRock != null) {
                    log("Mining iron at " + targetRock.toString() + "...");
                    if (ironRock.interact("Mine")) {
                        Sleep.sleepUntil(() -> Players.getLocal().isAnimating() || !ironRock.exists(), 3000); // Wait for animation to start or rock to disappear
                        int checkCount = 0;
                        while (Players.getLocal().isAnimating() && ironRock.exists() && checkCount < 10) { // Safety counter
                            Sleep.sleep(Calculations.random(200, 2000)); // Check every 2-5 seconds
                            checkCount++;
                            if (isSpotOccupied(targetRock)) {
                                log("Player detected at spot during mining, switching...");
                                Tile otherSpot = (targetRock == ROCK_1) ? ROCK_2 : ROCK_1;
                                if (!isSpotOccupied(otherSpot)) {
                                    targetRock = otherSpot;
                                    Walking.walk(targetRock);
                                    break; // Exit loop to reposition and restart mining
                                } else {
                                    log("Both spots occupied, switching worlds...");
                                    World world = Worlds.getRandomWorld(w -> w.isF2P() && !w.isPVP() && w.getMinimumLevel() == 0);
                                    WorldHopper.hopWorld(world);
                                    Sleep.sleep(3000, 5000);
                                    currentState = State.GO_TO_MINE;
                                    break;
                                }
                            }
                        }
                        Sleep.sleep(Calculations.random(500, 1500)); // Post-mining delay
                    }
                } else {
                    log("No iron rock found near " + targetRock.toString() + ", repositioning...");
                    Walking.walk(targetRock);
                    Sleep.sleep(1000, 2000);
                }
            }
        }
        if (currentState == State.GO_TO_BANK) {
            if (!BANK_AREA.contains(Players.getLocal())) {
                log("Walking to bank...");
                Walking.walk(BANK_AREA.getRandomTile());
                Sleep.sleep(1000); // Brief delay to allow movement
            } else {
                currentState = State.BANK;
            }
        }
        if (currentState == State.BANK) {
            int attempts = 0;
            while (!Bank.isOpen() && attempts < 3) {
                if (Bank.open()) {
                    Sleep.sleepUntil(Bank::isOpen, 5000);
                } else {
                    attempts++;
                    Sleep.sleep(1000);
                }
            }
            if (Bank.isOpen()) {
                if (Inventory.isFull()) {
                    Bank.depositAllExcept(item -> item.getName().toLowerCase().contains(PICKAXE_NAME));
                    Sleep.sleep(1000, 2000);
                    log("Iron deposited.");
                }
                if (!hasBestPickaxe()) {
                    String bestPickaxe = getBestUsablePickaxe();
                    if (bestPickaxe != null) {
                        Bank.withdraw(bestPickaxe);
                    } else {
                        log("No suitable pickaxe available for your level! Stopping script.");
                        stop();
                    }
                }
                Bank.close();
                currentState = State.RETURN_TO_MINE;
            } else {
                log("Failed to open bank after 3 attempts, stopping...");
                stop();
            }
        }
        if (currentState == State.RETURN_TO_MINE) {
            if (!MINE_AREA.contains(Players.getLocal())) {
                log("Returning to mining area...");
                Walking.walk(MINE_CENTER);
                Sleep.sleep(1000); // Brief delay to allow movement
            } else {
                currentState = State.MINE;
            }
        }
        return 600;
    }

    private boolean hasBestPickaxe() {
        String bestPickaxe = getBestUsablePickaxe();
        if (bestPickaxe == null) return false;
        return Inventory.contains(bestPickaxe) || Equipment.contains(bestPickaxe);
    }

    private String getBestUsablePickaxe() {
        int miningLevel = Skills.getRealLevel(Skill.MINING);
        for (String pickaxe : PICKAXE_ORDER) {
            int req = PICKAXE_REQUIREMENTS.get(pickaxe);
            if (miningLevel >= req) {
                return pickaxe;
            }
        }
        return null;
    }

    private boolean isSpotOccupied(Tile tile) {
        return Players.all().stream().anyMatch(player ->
                !player.equals(Players.getLocal()) && // Exclude self
                        player.getTile().distance(tile) <= 3);
    }

    @Override
    public void onExit() {
        log("Falador Iron Miner stopped!");
    }

    public class FittsLawMouseAlgorithmWithBezierCurves implements MouseAlgorithm {
        private Random random = new Random();
        @Override
        public boolean handleMovement(AbstractMouseDestination abstractMouseDestination) {
            Point suitPos = abstractMouseDestination.getSuitablePoint();
            mouseMovement(suitPos);
            return distance(Mouse.getPosition(), suitPos) < 2;
        }
        @Override
        public boolean handleClick(MouseButton mouseButton) {
            return Mouse.getDefaultMouseAlgorithm().handleClick(mouseButton);
        }
        public void mouseMovement(Point target) {
            Point start = Mouse.getPosition();
            double distance = distance(start, target);
            double targetWidth = 10;
            double time = fittsLawTime(distance, targetWidth) * 1000;
            Point[] controlPoints = generateControlPoints(start, target, distance);
            int steps = Calculations.random(50, 80); // Increase steps for smoother curves
            long startTime = System.currentTimeMillis();
            Point current = start;
            for (int i = 0; i <= steps && System.currentTimeMillis() - startTime < time; i++) {
                double t = (double) i / (double) steps;
                int x = (int) (Math.pow(1 - t, 3) * controlPoints[0].x +
                        3 * Math.pow(1 - t, 2) * t * controlPoints[1].x +
                        3 * (1 - t) * Math.pow(t, 2) * controlPoints[2].x +
                        Math.pow(t, 3) * controlPoints[3].x);
                int y = (int) (Math.pow(1 - t, 3) * controlPoints[0].y +
                        3 * Math.pow(1 - t, 2) * t * controlPoints[1].y +
                        3 * (1 - t) * Math.pow(t, 2) * controlPoints[2].y +
                        Math.pow(t, 3) * controlPoints[3].y);
                Mouse.hop(new Point(x, y));
                Sleep.sleep(5, 15);
                current = new Point(x, y);
            }
            Mouse.hop(target);
        }
        private double fittsLawTime(double distance, double width) {
            double a = 0.1;
            double b = 0.1;
            return a + b * Math.log(1 + (distance / width)) / Math.log(2);
        }
        private Point[] generateControlPoints(Point start, Point end, double distance) {
            Point[] controlPoints = new Point[4];
            controlPoints[0] = start;
            controlPoints[3] = end;
            int midX = (start.x + end.x) / 2;
            int midY = (start.y + end.y) / 2;
            int deviation = Math.max(2, (int) (distance * 1.5)); //adjust constant to increase or decrease curve of Bezier
            controlPoints[1] = new Point(midX + random.nextInt(deviation) - deviation / 2, midY + random.nextInt(deviation) - deviation / 2);
            controlPoints[2] = new Point(midX + random.nextInt(deviation) - deviation / 2, midY + random.nextInt(deviation) - deviation / 2);
            return controlPoints;
        }
        public double distance(Point p1, Point p2) {
            return Math.sqrt((p2.y - p1.y) * (p2.y - p1.y) + (p2.x - p1.x) * (p2.x - p1.x));
        }
    }
}