package com.sudoku;

import com.sudoku.model.SolveResponse;
import com.sudoku.service.ArcConsistencyService;
import com.sudoku.service.BacktrackingService;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.*;

class ArcConsistencyTest {

    @Test
    void easyBoardsSolveWithAc3() {
        BacktrackingService bt = new BacktrackingService();
        ArcConsistencyService ac3 = new ArcConsistencyService(bt);

        int[][] board1 = bt.generatePuzzle("easy");
        SolveResponse res1 = ac3.solve(board1);
        System.out.println("Board 1 solved=" + res1.isSolved() + " steps=" + res1.getSteps().size() + " msg=" + res1.getMessage());

        int[][] board2 = bt.generatePuzzle("easy");
        SolveResponse res2 = ac3.solve(board2);
        System.out.println("Easy 2 solved=" + res2.isSolved() + " steps=" + res2.getSteps().size() + " timeMs=" + res2.getTimeMs() + " msg=" + res2.getMessage());

        int[][] med = bt.generatePuzzle("intermediate");
        SolveResponse resMed = ac3.solve(med);
        System.out.println("Medium solved=" + resMed.isSolved() + " steps=" + resMed.getSteps().size() + " timeMs=" + resMed.getTimeMs() + " msg=" + resMed.getMessage());

        int[][] hard = bt.generatePuzzle("hard");
        SolveResponse resHard = ac3.solve(hard);
        System.out.println("Hard solved=" + resHard.isSolved() + " steps=" + resHard.getSteps().size() + " timeMs=" + resHard.getTimeMs() + " msg=" + resHard.getMessage());

        assertTrue(res1.getSteps().size() > 0);
        assertTrue(res2.getSteps().size() > 0);
    }

    @Test
    void checkMoveChecksDynamicSolvabilityAndSupportsMultipleSolutions() {
        BacktrackingService bt = new BacktrackingService();

        // A board with two valid solutions differing on a 2x2 interchangeable pair of 1s and 2s:
        // (0,0)/(0,1) and (3,0)/(3,1) can be either [1,2 / 2,1] or [2,1 / 1,2].
        int[][] board = {
                {0, 0, 3, 4, 5, 6, 7, 8, 9},
                {4, 5, 6, 7, 8, 9, 1, 2, 3},
                {7, 8, 9, 1, 2, 3, 4, 5, 6},
                {0, 0, 4, 3, 6, 5, 8, 9, 7},
                {3, 6, 5, 8, 9, 7, 2, 1, 4},
                {8, 9, 7, 2, 1, 4, 3, 6, 5},
                {5, 3, 1, 6, 4, 2, 9, 7, 8},
                {6, 4, 2, 9, 7, 8, 5, 3, 1},
                {9, 7, 8, 5, 3, 1, 6, 4, 2}
        };

        // Both valid branches are accepted dynamically
        assertNull(bt.checkMoveConflict(board, 0, 0, 1));
        assertNull(bt.checkMoveConflict(board, 0, 0, 2));

        // Direct constraint violation is caught
        assertNotNull(bt.checkMoveConflict(board, 0, 0, 3));

        // Unique-solution puzzle: placing 1 at (0,2) has no immediate row/col/box conflict,
        // yet leaves no valid final solution (the only valid value is 4).
        int[][] noPeerConflictBoard = {
                {5, 3, 0, 0, 7, 0, 0, 0, 0},
                {6, 0, 0, 1, 9, 5, 0, 0, 0},
                {0, 9, 8, 0, 0, 0, 0, 6, 0},
                {8, 0, 0, 0, 6, 0, 0, 0, 3},
                {4, 0, 0, 8, 0, 3, 0, 0, 1},
                {7, 0, 0, 0, 2, 0, 0, 0, 6},
                {0, 6, 0, 0, 0, 0, 2, 8, 0},
                {0, 0, 0, 4, 1, 9, 0, 0, 5},
                {0, 0, 0, 0, 8, 0, 0, 7, 9}
        };
        assertNull(bt.checkMoveConflict(noPeerConflictBoard, 0, 2, 4));
        String error = bt.checkMoveConflict(noPeerConflictBoard, 0, 2, 1);
        assertNotNull(error);
        assertTrue(error.toLowerCase().contains("leaves no valid solution"));
        assertNull(bt.checkMoveConflict(noPeerConflictBoard, 0, 2, 0));
    }

    @Test
    void veryHardPuzzlesSolveQuicklyWithBoundedArcLog() {
        BacktrackingService bt = new BacktrackingService();
        ArcConsistencyService ac3 = new ArcConsistencyService(bt);

        // Arto Inkala 2012 ("World's Hardest Sudoku")
        int[][] inkala = {
                {8, 0, 0, 0, 0, 0, 0, 0, 0},
                {0, 0, 3, 6, 0, 0, 0, 0, 0},
                {0, 7, 0, 0, 9, 0, 2, 0, 0},
                {0, 5, 0, 0, 0, 7, 0, 0, 0},
                {0, 0, 0, 0, 4, 5, 7, 0, 0},
                {0, 0, 0, 1, 0, 0, 0, 3, 0},
                {0, 0, 1, 0, 0, 0, 0, 6, 8},
                {0, 0, 8, 5, 0, 0, 0, 1, 0},
                {0, 9, 0, 0, 0, 0, 4, 0, 0}
        };

        // Classic worst-case anti-backtracking Sudoku
        int[][] wikiWorst = {
                {0, 0, 0, 0, 0, 0, 0, 0, 0},
                {0, 0, 0, 0, 0, 3, 0, 8, 5},
                {0, 0, 1, 0, 2, 0, 0, 0, 0},
                {0, 0, 0, 5, 0, 7, 0, 0, 0},
                {0, 0, 4, 0, 0, 0, 1, 0, 0},
                {0, 9, 0, 0, 0, 0, 0, 0, 0},
                {5, 0, 0, 0, 0, 0, 0, 7, 3},
                {0, 0, 2, 0, 1, 0, 0, 0, 0},
                {0, 0, 0, 0, 4, 0, 0, 0, 9}
        };

        for (int[][] puzzle : new int[][][]{inkala, wikiWorst}) {
            assertTrue(bt.isSolvable(puzzle));
            SolveResponse res = ac3.solve(puzzle);
            assertTrue(res.isSolved());
            assertTrue(res.isArcConsistent());
            assertTrue(res.getSteps().size() > 0);
            assertTrue(res.getArcLog().size() <= ArcConsistencyService.MAX_ARC_LOG_ENTRIES);
            assertTrue(res.getTotalArcChecks() >= res.getArcLog().size());
            assertEquals(res.getTotalArcChecks() > res.getArcLog().size(), res.isArcLogTruncated());

            int[][] solved = res.getSolvedBoard();
            for (int r = 0; r < 9; r++) {
                for (int c = 0; c < 9; c++) {
                    assertTrue(solved[r][c] >= 1 && solved[r][c] <= 9);
                    if (puzzle[r][c] != 0) {
                        assertEquals(puzzle[r][c], solved[r][c]);
                    }
                    assertTrue(bt.isValidPlacement(solved, r, c, solved[r][c]));
                }
            }
        }
    }
}
