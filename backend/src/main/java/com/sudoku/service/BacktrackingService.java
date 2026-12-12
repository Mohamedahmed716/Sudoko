package com.sudoku.service;

import org.springframework.stereotype.Service;

import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.concurrent.ThreadLocalRandom;

@Service
public class BacktrackingService {
    private static final int ALL_DIGITS_MASK = 0x3FE; // bits 1..9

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

    /** Solves in place using bitmask constraint tracking and the MRV heuristic. */
    public boolean solveWithBacktracking(int[][] board) {
        if (!hasValidShapeAndValues(board) || !hasNoConflicts(board)) return false;
        int[] rowMask = new int[9];
        int[] colMask = new int[9];
        int[] boxMask = new int[9];
        int[] emptyCells = new int[81];
        int emptyCount = 0;

        for (int r = 0; r < 9; r++) {
            for (int c = 0; c < 9; c++) {
                int val = board[r][c];
                if (val == 0) {
                    emptyCells[emptyCount++] = r * 9 + c;
                } else {
                    int bit = 1 << val;
                    int box = (r / 3) * 3 + (c / 3);
                    rowMask[r] |= bit;
                    colMask[c] |= bit;
                    boxMask[box] |= bit;
                }
            }
        }
        return solveBitmask(board, rowMask, colMask, boxMask, emptyCells, 0, emptyCount);
    }

    private boolean solveBitmask(int[][] board, int[] rowMask, int[] colMask, int[] boxMask,
                                 int[] emptyCells, int pos, int emptyCount) {
        if (pos == emptyCount) return true;

        int bestIdx = pos;
        int bestCount = 10;
        int bestMask = 0;
        for (int i = pos; i < emptyCount; i++) {
            int cell = emptyCells[i];
            int r = cell / 9;
            int c = cell % 9;
            int box = (r / 3) * 3 + (c / 3);
            int avail = ~(rowMask[r] | colMask[c] | boxMask[box]) & ALL_DIGITS_MASK;
            if (avail == 0) return false;
            int count = Integer.bitCount(avail);
            if (count < bestCount) {
                bestCount = count;
                bestIdx = i;
                bestMask = avail;
                if (count == 1) break;
            }
        }

        int chosenCell = emptyCells[bestIdx];
        emptyCells[bestIdx] = emptyCells[pos];
        emptyCells[pos] = chosenCell;

        int r = chosenCell / 9;
        int c = chosenCell % 9;
        int box = (r / 3) * 3 + (c / 3);

        int m = bestMask;
        while (m != 0) {
            int bit = m & -m;
            m ^= bit;
            int digit = Integer.numberOfTrailingZeros(bit);
            board[r][c] = digit;
            rowMask[r] |= bit;
            colMask[c] |= bit;
            boxMask[box] |= bit;

            if (solveBitmask(board, rowMask, colMask, boxMask, emptyCells, pos + 1, emptyCount)) {
                return true;
            }

            board[r][c] = 0;
            rowMask[r] ^= bit;
            colMask[c] ^= bit;
            boxMask[box] ^= bit;
        }

        emptyCells[pos] = emptyCells[bestIdx];
        emptyCells[bestIdx] = chosenCell;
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

    // check a user move against the current board and verify the board remains solvable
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

        int[][] candidateBoard = copyBoard(board);
        candidateBoard[row][col] = value;
        if (!isSolvable(candidateBoard)) {
            return "Move " + value + " at (" + (row + 1) + ", " + (col + 1) + ") leaves no valid solution.";
        }
        return null;
    }
}
