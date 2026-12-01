package com.sudoku.service;

import com.sudoku.model.Arc;
import com.sudoku.model.SolveResponse;
import com.sudoku.model.SolveStep;
import org.springframework.stereotype.Service;

import java.util.*;

/** Solves by repeatedly propagating AC-3 and, when needed, branching with backtracking. */
@Service
public class ArcConsistencyService {
    private final BacktrackingService backtrackingService;

    public ArcConsistencyService(BacktrackingService backtrackingService) {
        this.backtrackingService = backtrackingService;
    }

    public SolveResponse solve(int[][] initialBoard) {
        long started = System.nanoTime();
        if (!isValidInput(initialBoard)) {
            return response(false, false, safeCopy(initialBoard), new ArrayList<>(), started,
                    "Invalid board: enter a 9x9 grid with values from 0 to 9 and no duplicate clues.");
        }

        int[][] board = copyBoard(initialBoard);
        Set<Integer>[][] domains = newDomains();
        List<SolveStep> path = new ArrayList<>();
        List<SolveStep> arcLog = new ArrayList<>();
        // Seed each domain from the clues and record any singleton produced immediately.
        for (int r = 0; r < 9; r++) for (int c = 0; c < 9; c++) {
            if (board[r][c] != 0) domains[r][c].add(board[r][c]);
            else {
                for (int n = 1; n <= 9; n++) domains[r][c].add(n);
                for (int[] peer : getNeighbors(r, c)) domains[r][c].remove(board[peer[0]][peer[1]]);
                if (domains[r][c].isEmpty()) {
                    return response(false, false, board, new ArrayList<>(), started, "Inconsistency found during initial domain reduction.");
                }
                if (domains[r][c].size() == 1) {
                    int value = domains[r][c].iterator().next();
                    board[r][c] = value;
                    path.add(new SolveStep(r, c, r, c, 0, value, sorted(domains[r][c]), "ASSIGN"));
                }
            }
        }

        // The root starts with every directed peer arc. Later search nodes start from arcs
        // pointing into the newly guessed variable because the parent state is arc-consistent.
        boolean solved = search(board, domains, path, null, arcLog);
        SolveResponse result = response(solved, solved, board, path, started,
                solved ? "Solved using AC-3 propagation with backtracking when needed."
                        : "Puzzle is consistent with its clues but has no solution.");
        result.setArcLog(arcLog);
        return result;
    }

    /** One search node: enforce arc consistency, then branch on the smallest remaining domain. */
    private boolean search(int[][] board, Set<Integer>[][] domains, List<SolveStep> path,
                           Collection<Arc> startingArcs, List<SolveStep> arcLog) {
        // Every recursive search node starts by propagating the current decisions to a fixed point.
        if (!runAc3(domains, board, path, startingArcs, arcLog)) return false;
        if (isBoardComplete(board)) return true;

        int bestRow = -1, bestCol = -1;
        for (int r = 0; r < 9; r++) for (int c = 0; c < 9; c++) {
            if (board[r][c] == 0 && (bestRow < 0 || domains[r][c].size() < domains[bestRow][bestCol].size())) {
                bestRow = r; bestCol = c;
            }
        }
        if (bestRow < 0 || domains[bestRow][bestCol].isEmpty()) return false;

        // MRV reduces branching; each candidate gets isolated state so failure can be undone safely.
        List<Integer> values = new ArrayList<>(domains[bestRow][bestCol]);
        Collections.sort(values);
        for (int value : values) {
            int[][] branchBoard = copyBoard(board);
            Set<Integer>[][] branchDomains = copyDomains(domains);
            List<SolveStep> branchPath = new ArrayList<>();
            branchBoard[bestRow][bestCol] = value;
            branchDomains[bestRow][bestCol].clear();
            branchDomains[bestRow][bestCol].add(value);
            branchPath.add(new SolveStep(bestRow, bestCol, bestRow, bestCol, 0, value,
                    new ArrayList<>(branchDomains[bestRow][bestCol]), "GUESS"));
            List<Arc> affectedArcs = new ArrayList<>();
            for (int[] peer : getNeighbors(bestRow, bestCol)) {
                affectedArcs.add(new Arc(peer[0], peer[1], bestRow, bestCol));
            }
            if (search(branchBoard, branchDomains, branchPath, affectedArcs, arcLog)) {
                path.addAll(branchPath);
                copyInto(branchBoard, board);
                copyIntoDomains(branchDomains, domains);
                return true;
            }
            // The failed branch's internal reductions are discarded; show the choice being undone.
            path.add(new SolveStep(bestRow, bestCol, bestRow, bestCol, value, 0,
                    new ArrayList<>(domains[bestRow][bestCol]), "BACKTRACK"));
        }
        return false;
    }

    private boolean runAc3(Set<Integer>[][] domains, int[][] board, List<SolveStep> steps,
                           Collection<Arc> startingArcs, List<SolveStep> arcLog) {
        // Log each arc visit, including visits that leave the source domain unchanged.
        Queue<Arc> queue = new ArrayDeque<>();
        if (startingArcs == null) {
            for (int r = 0; r < 9; r++) for (int c = 0; c < 9; c++)
                for (int[] peer : getNeighbors(r, c)) queue.add(new Arc(r, c, peer[0], peer[1]));
        } else {
            queue.addAll(startingArcs);
        }

        while (!queue.isEmpty()) {
            Arc arc = queue.remove();
            int r1 = arc.getR1(), c1 = arc.getC1(), r2 = arc.getR2(), c2 = arc.getC2();
            boolean revised = false;
            List<Integer> removedValues = new ArrayList<>();
            Iterator<Integer> values = domains[r1][c1].iterator();
            while (values.hasNext()) {
                int x = values.next();
                // Under Sudoku's binary inequality rule, support exists if the peer has a different digit.
                boolean supported = false;
                for (int y : domains[r2][c2]) if (x != y) { supported = true; break; }
                if (!supported) {
                    values.remove();
                    revised = true;
                    removedValues.add(x);
                    steps.add(new SolveStep(r1, c1, r2, c2, x, 0,
                            sorted(domains[r1][c1]), "REVISE"));
                }
            }
            if (domains[r1][c1].isEmpty()) {
                SolveStep check = SolveStep.arcCheck(r1, c1, r2, c2, revised, removedValues,
                        sorted(domains[r1][c1]), new ArrayList<>());
                steps.add(check);
                arcLog.add(check);
                return false;
            }

            List<Arc> addedArcs = new ArrayList<>();
            if (revised) {
                for (int[] peer : getNeighbors(r1, c1))
                    if (peer[0] != r2 || peer[1] != c2) {
                        Arc added = new Arc(peer[0], peer[1], r1, c1);
                        queue.add(added);
                        addedArcs.add(added);
                    }
            }
            SolveStep check = SolveStep.arcCheck(r1, c1, r2, c2, revised, removedValues,
                    sorted(domains[r1][c1]), addedArcs);
            steps.add(check);
            arcLog.add(check);

            if (revised && domains[r1][c1].size() == 1 && board[r1][c1] == 0) {
                int value = domains[r1][c1].iterator().next();
                board[r1][c1] = value;
                steps.add(new SolveStep(r1, c1, r2, c2, 0, value,
                        sorted(domains[r1][c1]), "ASSIGN"));
            }
        }
        return true;
    }

    private Set<Integer>[][] newDomains() {
        @SuppressWarnings("unchecked") Set<Integer>[][] result = new HashSet[9][9];
        for (int r = 0; r < 9; r++) for (int c = 0; c < 9; c++) result[r][c] = new HashSet<>();
        return result;
    }

    private Set<Integer>[][] copyDomains(Set<Integer>[][] source) {
        Set<Integer>[][] copy = newDomains();
        for (int r = 0; r < 9; r++) for (int c = 0; c < 9; c++) copy[r][c].addAll(source[r][c]);
        return copy;
    }

    private void copyIntoDomains(Set<Integer>[][] from, Set<Integer>[][] to) {
        for (int r = 0; r < 9; r++) for (int c = 0; c < 9; c++) { to[r][c].clear(); to[r][c].addAll(from[r][c]); }
    }

    private List<Integer> sorted(Set<Integer> domain) { List<Integer> result = new ArrayList<>(domain); Collections.sort(result); return result; }

    private List<int[]> getNeighbors(int row, int col) {
        List<int[]> peers = new ArrayList<>(20);
        boolean[][] seen = new boolean[9][9];
        seen[row][col] = true;
        for (int i = 0; i < 9; i++) {
            if (!seen[row][i]) { peers.add(new int[]{row, i}); seen[row][i] = true; }
            if (!seen[i][col]) { peers.add(new int[]{i, col}); seen[i][col] = true; }
        }
        int br = row / 3 * 3, bc = col / 3 * 3;
        for (int r = br; r < br + 3; r++) for (int c = bc; c < bc + 3; c++)
            if (!seen[r][c]) { peers.add(new int[]{r, c}); seen[r][c] = true; }
        return peers;
    }

    private boolean isValidInput(int[][] board) {
        if (board == null || board.length != 9) return false;
        for (int[] row : board) if (row == null || row.length != 9) return false;
        for (int r = 0; r < 9; r++) for (int c = 0; c < 9; c++) {
            int value = board[r][c];
            if (value < 0 || value > 9) return false;
            if (value != 0 && !backtrackingService.isValidPlacement(board, r, c, value)) return false;
        }
        return true;
    }

    private boolean isBoardComplete(int[][] board) {
        for (int[] row : board) for (int value : row) if (value == 0) return false;
        return true;
    }

    private int[][] copyBoard(int[][] source) { int[][] copy = new int[9][9]; for (int r = 0; r < 9; r++) System.arraycopy(source[r], 0, copy[r], 0, 9); return copy; }
    private int[][] safeCopy(int[][] source) {
        if (source == null || source.length != 9) return new int[9][9];
        for (int[] row : source) if (row == null || row.length != 9) return new int[9][9];
        return copyBoard(source);
    }
    private void copyInto(int[][] from, int[][] to) { for (int r = 0; r < 9; r++) System.arraycopy(from[r], 0, to[r], 0, 9); }
    private SolveResponse response(boolean solved, boolean consistent, int[][] board, List<SolveStep> steps, long started, String message) {
        return new SolveResponse(solved, consistent, board, steps, (System.nanoTime() - started) / 1_000_000, message);
    }
}
