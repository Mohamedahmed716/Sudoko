package com.sudoku.service;

import org.springframework.stereotype.Service;

import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.concurrent.ThreadLocalRandom;

@Service
public class BacktrackingService {

    public boolean isValidPlacement(int[][] board, int row, int col, int num) {
        if (!isBoardShapeValid(board) || row < 0 || row >= 9 || col < 0 || col >= 9 || num < 1 || num > 9) {
            return false;
        }
        for (int i = 0; i < 9; i++) {
            if ((i != col && board[row][i] == num) || (i != row && board[i][col] == num)) return false;
        }
        int boxRow = row / 3 * 3, boxCol = col / 3 * 3;
        for (int r = boxRow; r < boxRow + 3; r++) {
            for (int c = boxCol; c < boxCol + 3; c++) {
                if ((r != row || c != col) && board[r][c] == num) return false;
            }
        }
        return true;
    }

    /** Solves in place, using the minimum-remaining-values heuristic. */
    public boolean solveWithBacktracking(int[][] board) {
        if (!hasValidShapeAndValues(board) || !hasNoConflicts(board)) return false;
        return solveRecursive(board);
    }

    private boolean solveRecursive(int[][] board) {
        // Select the empty cell with the fewest legal choices; a zero-size domain fails immediately.
        int bestRow = -1, bestCol = -1;
        List<Integer> bestCandidates = null;
        for (int r = 0; r < 9; r++) {
            for (int c = 0; c < 9; c++) {
                if (board[r][c] != 0) continue;
                List<Integer> candidates = candidates(board, r, c);
                if (candidates.isEmpty()) return false;
                if (bestCandidates == null || candidates.size() < bestCandidates.size()) {
                    bestRow = r;
                    bestCol = c;
                    bestCandidates = candidates;
                    if (candidates.size() == 1) break;
                }
            }
            if (bestCandidates != null && bestCandidates.size() == 1) break;
        }
        if (bestCandidates == null) return true;
        Collections.shuffle(bestCandidates);
        for (int value : bestCandidates) {
            board[bestRow][bestCol] = value;
            if (solveRecursive(board)) return true;
            board[bestRow][bestCol] = 0;
        }
        return false;
    }

    public boolean isSolvable(int[][] board) {
        if (!hasValidShapeAndValues(board) || !hasNoConflicts(board)) return false;
        return solveWithBacktracking(copyBoard(board));
    }

    /** Generates a randomized valid puzzle with a difficulty-appropriate clue count. */
    public int[][] generatePuzzle(String difficulty) {
        // First create a complete valid grid, then remove a randomized number of clues.
        int[][] solved = new int[9][9];
        fillRandomSolvedGrid(solved);
        String level = difficulty == null ? "easy" : difficulty.toLowerCase();
        int minClues, maxClues;
        switch (level) {
            case "hard" -> { minClues = 22; maxClues = 27; }
            case "intermediate", "medium" -> { minClues = 28; maxClues = 35; }
            default -> { minClues = 36; maxClues = 45; }
        }
        int clues = ThreadLocalRandom.current().nextInt(minClues, maxClues + 1);
        List<Integer> cells = new ArrayList<>();
        for (int i = 0; i < 81; i++) cells.add(i);
        Collections.shuffle(cells);
        for (int i = 0; i < 81 - clues; i++) solved[cells.get(i) / 9][cells.get(i) % 9] = 0;
        return solved;
    }

    private boolean fillRandomSolvedGrid(int[][] board) {
        // Randomized candidate order gives each generated full grid a different valid arrangement.
        int bestRow = -1, bestCol = -1;
        List<Integer> best = null;
        for (int r = 0; r < 9; r++) for (int c = 0; c < 9; c++) {
            if (board[r][c] != 0) continue;
            List<Integer> options = candidates(board, r, c);
            if (best == null || options.size() < best.size()) {
                bestRow = r; bestCol = c; best = options;
            }
        }
        if (best == null) return true;
        Collections.shuffle(best);
        for (int value : best) {
            board[bestRow][bestCol] = value;
            if (fillRandomSolvedGrid(board)) return true;
            board[bestRow][bestCol] = 0;
        }
        return false;
    }

    private List<Integer> candidates(int[][] board, int row, int col) {
        List<Integer> result = new ArrayList<>();
        for (int n = 1; n <= 9; n++) if (isValidPlacement(board, row, col, n)) result.add(n);
        return result;
    }

    private boolean hasValidShapeAndValues(int[][] board) {
        if (!isBoardShapeValid(board)) return false;
        for (int[] row : board) for (int value : row) if (value < 0 || value > 9) return false;
        return true;
    }

    private boolean isBoardShapeValid(int[][] board) {
        if (board == null || board.length != 9) return false;
        for (int[] row : board) if (row == null || row.length != 9) return false;
        return true;
    }

    private boolean hasNoConflicts(int[][] board) {
        for (int r = 0; r < 9; r++) for (int c = 0; c < 9; c++) {
            int value = board[r][c];
            if (value != 0 && !isValidPlacement(board, r, c, value)) return false;
        }
        return true;
    }

    private int[][] copyBoard(int[][] source) {
        int[][] copy = new int[9][9];
        for (int r = 0; r < 9; r++) System.arraycopy(source[r], 0, copy[r], 0, 9);
        return copy;
    }

    // check a user move against the current board, excluding the selected cell
    public String checkMoveConflict(int[][] board, int row, int col, int value) {
        if (value == 0) return null;
        if (!isBoardShapeValid(board) || row < 0 || row > 8 || col < 0 || col > 8 || value < 1 || value > 9) {
            return "Invalid board cell or value.";
        }
        for (int c = 0; c < 9; c++) if (c != col && board[row][c] == value) return "Row " + (row + 1) + " already has " + value + ".";
        for (int r = 0; r < 9; r++) if (r != row && board[r][col] == value) return "Column " + (col + 1) + " already has " + value + ".";
        int boxR = row / 3 * 3, boxC = col / 3 * 3;
        for (int r = boxR; r < boxR + 3; r++) for (int c = boxC; c < boxC + 3; c++)
            if ((r != row || c != col) && board[r][c] == value) return "3x3 box already contains " + value + ".";
        return null;
    }

    // check a user move against the stored final solution when available, falling back to board constraints
    public String checkMoveConflict(int[][] board, int[][] solvedBoard, int row, int col, int value) {
        if (value == 0) return null;
        if (!isBoardShapeValid(board) || row < 0 || row > 8 || col < 0 || col > 8 || value < 1 || value > 9) {
            return "Invalid board cell or value.";
        }
        if (solvedBoard != null) {
            if (!isBoardShapeValid(solvedBoard) || solvedBoard[row][col] < 1 || solvedBoard[row][col] > 9) {
                return "Invalid stored solution board.";
            }
            if (solvedBoard[row][col] == value) {
                return null;
            }
            String directConflict = checkMoveConflict(board, row, col, value);
            if (directConflict != null) {
                return directConflict + " Contradicts the final solution.";
            }
            return "Incorrect value " + value + " at (" + (row + 1) + ", " + (col + 1) + "): contradicts the final solution.";
        }
        return checkMoveConflict(board, row, col, value);
    }
}
