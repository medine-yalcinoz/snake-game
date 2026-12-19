import java.util.*;
import java.io.*;

/**
 * Class: SnakeGame
 * Main game class. Contains the game loop, BFS path finding, collision handling,
 * scoring, drawing, and logging.
 */
public class SnakeGame {

    // ==================== CONSTANTS ====================
    static final int WIDTH = 75;              // Grid width (x axis)
    static final int HEIGHT = 10;             // Grid height (y axis)
    static final int SNAKE_COUNT = 2;         // Number of snakes in the game
    static final long TIMEOUT_MS = 10_000;    // Timeout in milliseconds (10 seconds)
    static final int MAX_SPEED = 5;           // Maximum speed value (1 = fastest)
    static final long TICK_MS = 100;          // Duration of one tick in ms
    static int[][] scoreMap = new int[WIDTH][HEIGHT]; // Score value for each cell
    // ==================== LOG ====================
    static PrintWriter logWriter;             // Writer for log.txt

    static void log(String message) {
        if (logWriter != null) {
            logWriter.println(message);
            logWriter.flush();
        }
    }

    // ==================== GLOBAL STATE ====================
    static int[] food = new int[2];           // Food coordinates {x, y}
    static int[][] occupancy = new int[WIDTH][HEIGHT]; // -1 = empty, >=0 = snake id
    static List<Snake> snakes = new ArrayList<>(); // All snakes (ArrayList stays)
    static Random rnd = new Random();         // Random generator
    static long startTime;                    // Time when the current round started
    static boolean gameOver = false;          // True when the game has ended

    // ==================== MAIN ====================
    public static void main(String[] args) {
        // Open the log file (delete first to start fresh)
        try {
            File logFile = new File("log.txt");
            if (logFile.exists()) {
                logFile.delete();
            }
            logWriter = new PrintWriter(new FileWriter("log.txt"));
        } catch (IOException e) {
            System.out.println("Could not open log.txt: " + e.getMessage());
        }

        log("=== GAME STARTED === " + new Date());

        initialize();

        // Daemon thread: quit when the user presses 'q' + Enter
        Thread quitThread = new Thread(() -> {
            try {
                while (!gameOver) {
                    if (System.in.available() > 0) {
                        int c = System.in.read();
                        if (c == 'q' || c == 'Q') {
                            gameOver = true;
                            log("User quit.");
                            logWriter.close();
                            System.exit(0);
                        }
                    }
                    Thread.sleep(100);
                }
            } catch (Exception ignored) {}
        });
        quitThread.setDaemon(true);
        quitThread.start();

        log("[STARTING] Game loop is starting...");

        // ========== MAIN GAME LOOP ==========
        while (!gameOver) {
            long elapsed = System.currentTimeMillis() - startTime;
            // checks that the elapsed time does not exceed 10 seconds
            if (elapsed >= TIMEOUT_MS) {
                gameOver = true;
                log("TIMEOUT! Game over.");
                break;
            }

            // Ask each alive snake whether it moves this tick and compute its next move
            for (Snake s : snakes) {
                //-2
                if (!s.alive) {
                    s.willMoveThisTick = false;
                    continue;
                }
                s.waitCounter++;
                if (s.waitCounter >= s.speed) {
                    s.willMoveThisTick = true;
                    s.waitCounter = 0;

                    int[] nextStep = bfsNextStep(s);
                    if (nextStep != null) {
                        s.direction = nextStep;
                    } else {
                        // BFS could not find a path -> snake dies
                        s.alive = false;
                        s.willMoveThisTick = false;
                        removeFromGrid(s);
                    }
                } else {
                    s.willMoveThisTick = false;
                }
            }//-2

            //-3
            moveAll();
            draw(elapsed);

            // Check if all snakes are dead
            boolean allDead = true;
            for (Snake s : snakes) {
                if (s.alive) {
                    allDead = false;
                    break;
                }
            }

            if (allDead) {
                gameOver = true;
                log("ALL SNAKES ARE DEAD! Game over.");
                break;
            }

            try { Thread.sleep(TICK_MS); } catch (InterruptedException ignored) {}
        }

        printResults();
        log("=== GAME ENDED === " + new Date());
        logWriter.close();
    }

    // ==================== INITIALIZATION ====================
    static void initialize() {
        // 1. Fill grid with -1 (empty)
        for (int x = 0; x < WIDTH; x++) {
            for (int y = 0; y < HEIGHT; y++) {
                occupancy[x][y] = -1;
            }
        }

        // 2. Available characters
        char[] characters = {'#', '*', '-'};

        // 3. Create snakes at random empty cells
        for (int i = 0; i < SNAKE_COUNT; i++) {
            int x;
            int y;
            do {
                x = rnd.nextInt(WIDTH);
                y = rnd.nextInt(HEIGHT);
            } while (occupancy[x][y] != -1);

            int speed = rnd.nextInt(MAX_SPEED) + 1;
            Snake s = new Snake(i, x, y, speed);
            s.character = characters[rnd.nextInt(characters.length)];

            snakes.add(s);
            occupancy[x][y] = i;
        }

        // 4. Create first food and calculate scoreMap
        generateFood();
        updateScores();

        // 5. Start timer
        startTime = System.currentTimeMillis();

        // Log the initial state
        log("=== INITIAL STATE ===");
        log("Grid: " + WIDTH + "x" + HEIGHT);
        log("Food: (" + food[0] + "," + food[1] + ")");
        for (Snake s : snakes) {
            log("Snake " + s.id + " | head: (" + s.head()[0] + "," + s.head()[1]
                + ") | speed: " + s.speed + " | character: " + s.character);
        }
        log("=====================");
    }

    // ==================== FOOD GENERATION ====================
    static void generateFood() {
        int x = 0;
        int y = 0;
        boolean found = false;

        // Try 30 random positions
        for (int i = 0; i < 30; i++) {
            x = rnd.nextInt(WIDTH);
            y = rnd.nextInt(HEIGHT);
            if (occupancy[x][y] == -1) {
                found = true;
                break;
            }
        }

        // If not found in 30 tries, scan the whole grid
        if (!found) {
            for (int i = 0; i < WIDTH && !found; i++) {
                for (int j = 0; j < HEIGHT; j++) {
                    if (occupancy[i][j] == -1) {
                        x = i;
                        y = j;
                        found = true;
                        break;
                    }
                }
            }
        }

        if (found) {
            food[0] = x;
            food[1] = y;
        }
    }

    // ==================== SCORE MAP ====================
    static void updateScores() {
        int maxDist = (WIDTH - 1) + (HEIGHT - 1);

        for (int x = 0; x < WIDTH; x++) {
            for (int y = 0; y < HEIGHT; y++) {
                if (occupancy[x][y] != -1) {
                    scoreMap[x][y] = 0;
                } else if (x == food[0] && y == food[1]) {
                    scoreMap[x][y] = 0;
                } else {
                    int dist = Math.abs(x - food[0]) + Math.abs(y - food[1]);
                    scoreMap[x][y] = (int) Math.round(100.0 * (maxDist - dist) / maxDist);
                }
            }
        }
    }

    // ==================== BFS ====================
    static int[] bfsNextStep(Snake snake) {
        int bx = snake.head()[0];
        int by = snake.head()[1];

        if (bx == food[0] && by == food[1]) {
            return null;
        }

        MyQueue queue = new MyQueue();
        boolean[][] visited = new boolean[WIDTH][HEIGHT];
        int[][] parentX = new int[WIDTH][HEIGHT];
        int[][] parentY = new int[WIDTH][HEIGHT];

        queue.enqueue(new int[]{bx, by});
        visited[bx][by] = true;
        boolean found = false;

        int[] dx = {0, 0, -1, 1};
        int[] dy = {-1, 1, 0, 0};

        while (!queue.isEmpty()) {
            int[] current = queue.dequeue();

            if (current[0] == food[0] && current[1] == food[1]) {
                found = true;
                break;
            }

            for (int i = 0; i < 4; i++) {
                int nx = current[0] + dx[i];
                int ny = current[1] + dy[i];

                // Snakes do NOT treat other snakes as obstacles during BFS
                if (nx >= 0 && nx < WIDTH && ny >= 0 && ny < HEIGHT && !visited[nx][ny]) {
                    visited[nx][ny] = true;
                    parentX[nx][ny] = current[0];
                    parentY[nx][ny] = current[1];
                    queue.enqueue(new int[]{nx, ny});
                }
            }
        }

        if (!found) {
            return null;
        }

        int currX = food[0];
        int currY = food[1];
        while (!(parentX[currX][currY] == bx && parentY[currX][currY] == by)) {
            int tempX = parentX[currX][currY];
            currY = parentY[currX][currY];
            currX = tempX;
        }

        int[] previous = new int[]{currX, currY};

        // Direction from head to "previous" = the first step of the path
        int dirX = previous[0] - bx;
        int dirY = previous[1] - by;
        return new int[]{dirX, dirY};
    }

    // ==================== MOVEMENT ====================
    //1
    static void moveAll() {
        // Step 1: compute new head positions
        int[][] newHeads = new int[snakes.size()][];
        for (int i = 0; i < snakes.size(); i++) {
            Snake s = snakes.get(i);
            if (s.alive && s.willMoveThisTick) {
                int newx = s.head()[0] + s.direction[0];
                int newy = s.head()[1] + s.direction[1];
                newHeads[i] = new int[]{newx, newy};
            }
        }

        //-1
        boolean[] willDie = new boolean[snakes.size()];

        // Step 2a: other-snake collision check
        for (int i = 0; i < snakes.size(); i++) {
            if (newHeads[i] == null) continue;

            Snake s = snakes.get(i);
            int nx = newHeads[i][0];
            int ny = newHeads[i][1];

            // Harita sınırları dışına çıktıysa ölür
            if (nx < 0 || nx >= WIDTH || ny < 0 || ny >= HEIGHT) {
                willDie[i] = true;
                continue;
            }

            int occupantId = occupancy[nx][ny];
            // Kare boş değilse (-1) ve kendi gövdesi değilse (s.id) başka yılana çarpmıştır -> İkisi de ölür!
            if (occupantId != -1 && occupantId != s.id) {
                willDie[i] = true;
                for (int j = 0; j < snakes.size(); j++) {
                    if (snakes.get(j).id == occupantId) {
                        willDie[j] = true;
                    }
                }
            }
        }

        // Step 2b: two snakes targeting the same cell -> both die
        for (int i = 0; i < snakes.size(); i++) {
            if (newHeads[i] == null) continue;
            for (int j = i + 1; j < snakes.size(); j++) {
                if (newHeads[j] == null) continue;

                if (newHeads[i][0] == newHeads[j][0] && newHeads[i][1] == newHeads[j][1]) {
                    willDie[i] = true;
                    willDie[j] = true;
                }
            }
        }

        // Step 3: remove dead snakes from the grid
        for (int i = 0; i < snakes.size(); i++) {
            Snake s = snakes.get(i);
            if (s.alive && willDie[i]) {
                s.alive = false;
                removeFromGrid(s);
            }
        }

        // Step 4: move alive snakes
        boolean foodEaten = false;
        Snake eaterSnake = null;

        for (int i = 0; i < snakes.size(); i++) {
            Snake s = snakes.get(i);
            if (!s.alive || newHeads[i] == null) {
                continue;
            }

            int nx = newHeads[i][0];
            int ny = newHeads[i][1];

            // Add score of the cell entered
            s.score = s.score + scoreMap[nx][ny];

            // Add new head to body and mark on grid
            s.body.addFirst(new int[]{nx, ny});
            occupancy[nx][ny] = s.id;

            // If food is eaten: keep tail (+2000 bonus)
            if (nx == food[0] && ny == food[1]) {
                foodEaten = true;
                eaterSnake = s;
                s.score = s.score + 2000;
            } else {
                // Remove tail
                int[] tail = s.body.removeLast();
                if (tail != null && occupancy[tail[0]][tail[1]] == s.id) {
                    occupancy[tail[0]][tail[1]] = -1;
                }
            }
        }

        // Step 5: if food was eaten, spawn new food and reset the timer
        if (foodEaten) {
            log("[FOOD EATEN] Snake " + (eaterSnake != null ? eaterSnake.id : -1)
                + " ate the food. Score: " + (eaterSnake != null ? eaterSnake.score : -1));
            generateFood();
            updateScores();
            startTime = System.currentTimeMillis();
        }
    }

    // ==================== REMOVE FROM GRID ====================
    static void removeFromGrid(Snake s) {
        for (int i = 0; i < s.body.size(); i++) {
            int[] cell = s.body.get(i);
            if (occupancy[cell[0]][cell[1]] == s.id) {
                occupancy[cell[0]][cell[1]] = -1;
            }
        }
    }

    // ==================== DRAW ====================
    static void draw(long elapsedMs) {
        // Step 1: clear the console
        try {
            if (System.getProperty("os.name").contains("Windows")) {
                new ProcessBuilder("cmd", "/c", "cls").inheritIO().start().waitFor();
            } else {
                new ProcessBuilder("clear").inheritIO().start().waitFor();
            }
        } catch (Exception e) {
            // silently ignore
        }

        StringBuilder sb = new StringBuilder();

        // Step 2: header
        long remaining = Math.max(0, TIMEOUT_MS - elapsedMs);
        sb.append("=== SNAKE GAME ===\n");
        sb.append("Time left: ").append(remaining / 1000.0).append(" s\n");
        sb.append("Food: (").append(food[0]).append(",").append(food[1]).append(")\n");
        for (int i = 0; i < snakes.size(); i++) {
            Snake s = snakes.get(i);
            sb.append("Snake ").append(s.id)
              .append(" [speed=").append(s.speed).append("] ")
              .append("score=").append(s.score)
              .append(" (").append(s.alive ? "alive" : "DEAD").append(")\n");
        }
        sb.append("(press q + Enter to quit)\n\n");

        // Step 3: top border
        sb.append("+");
        for (int i = 0; i < WIDTH; i++) sb.append("-");
        sb.append("+\n");

        // Step 3b: grid rows
        for (int y = 0; y < HEIGHT; y++) {
            sb.append("|");
            for (int x = 0; x < WIDTH; x++) {
                if (x == food[0] && y == food[1]) {
                    sb.append("O");
                } else if (occupancy[x][y] != -1) {
                    int snakeId = occupancy[x][y];
                    sb.append(snakes.get(snakeId).character);
                } else {
                    sb.append(" ");
                }
            }
            sb.append("|\n");
        }

        // Step 3c: bottom border
        sb.append("+");
        for (int i = 0; i < WIDTH; i++) sb.append("-");
        sb.append("+\n");

        // Step 4: print to console
        System.out.print(sb);

        // Step 5: log per-tick debug info
        log("[TICK] Time: " + (elapsedMs / 1000.0) + " s");
        log("Food: (" + food[0] + "," + food[1] + ")");
        for (int i = 0; i < snakes.size(); i++) {
            Snake s = snakes.get(i);
            log("Snake " + s.id
                + " | speed=" + s.speed
                + " | score=" + s.score
                + " | alive=" + s.alive);
        }
    }

    // ==================== FINAL RESULTS ====================
    static void printResults() {
        log("=== GAME OVER ===");
        for (Snake s : snakes) {
            log("Snake " + s.id +
                " | speed=" + s.speed +
                " | score=" + s.score +
                " | " + (s.alive ? "alive" : "DEAD"));
        }
    }
}
