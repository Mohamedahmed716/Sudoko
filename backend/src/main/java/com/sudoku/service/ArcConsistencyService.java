package com.sudoku.service;

import com.sudoku.model.Arc;
import com.sudoku.model.SolveResponse;
import com.sudoku.model.SolveStep;
import org.springframework.stereotype.Service;

import java.util.*;

/** Solves by repeatedly propagating AC-3 and, when needed, branching with backtracking. */
@Service
public class ArcConsistencyService {
    public static final int MAX_ARC_LOG_ENTRIES = 10_000;
    private static final int ALL_DIGITS_MASK = 0x3FE; // bits 1..9
    private static final int QUEUE_CAPACITY = 16_384; // > 1620 + 81 * 8 * 19 = 13932
    private static final int QUEUE_MASK = QUEUE_CAPACITY - 1;
    private static final int[][] PEERS = buildPeers();
    private static final int[] ROOT_ARCS = buildRootArcs();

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

        int[] board = flattenBoard(initialBoard);
        int[] domains = new int[81];
        if (!seedInitialDomains(board, domains, null)) {
            return response(false, false, unflattenBoard(board), new ArrayList<>(), started,
                    "Inconsistency found during initial domain reduction.");
        }

        SearchState state = new SearchState();
        // The root starts with every directed peer arc. Later search nodes start from arcs
        // pointing into the newly guessed variable because the parent state is arc-consistent.
        DecisionNode solutionPath = search(board, domains, ROOT_ARCS, ROOT_ARCS.length, state, true);
        boolean solved = solutionPath != null;

        List<SolveStep> steps = replayPath(initialBoard, solutionPath, state.rootFailedCell, state.rootRejectedValues);
        int[][] finalBoard = unflattenBoard(board);
        SolveResponse result = response(solved, solved, finalBoard, steps, started,
                solved ? "Solved using AC-3 propagation with backtracking when needed."
                        : "Puzzle is consistent with its clues but has no solution.");
        result.setArcLog(state.arcLog);
        result.setTotalArcChecks(state.totalArcChecks);
        result.setArcLogTruncated(state.arcLogTruncated);
        return result;
    }

    /** One search node: enforce arc consistency, then branch on the most constrained cell (MRV + Degree + LCV). */
    private DecisionNode search(int[] board, int[] domains, int[] startingArcs, int startingArcCount,
                                SearchState state, boolean isRoot) {
        if (!runAc3Search(domains, board, startingArcs, startingArcCount, state)) {
            return null;
        }

        int bestCell = -1;
        int bestCount = 10;
        int bestDegree = -1;
        for (int i = 0; i < 81; i++) {
            if (board[i] != 0) continue;
            int count = Integer.bitCount(domains[i]);
            if (count == 0) return null;
            if (count < bestCount) {
                bestCount = count;
                bestCell = i;
                bestDegree = unassignedDegree(board, i);
            } else if (count == bestCount) {
                int degree = unassignedDegree(board, i);
                if (degree > bestDegree) {
                    bestDegree = degree;
                    bestCell = i;
                }
            }
        }
        if (bestCell < 0) {
            return DecisionNode.SOLVED;
        }

        int[] candidates = orderCandidatesLcv(board, domains, bestCell, bestCount);
        int[] affectedArcs = new int[20];
        int[] peers = PEERS[bestCell];
        for (int k = 0; k < 20; k++) {
            affectedArcs[k] = packArc(peers[k], bestCell);
        }

        int[] rejected = new int[bestCount];
        int rejectedCount = 0;

        for (int idx = 0; idx < bestCount; idx++) {
            int value = candidates[idx];
            int[] branchBoard = board.clone();
            int[] branchDomains = domains.clone();
            branchBoard[bestCell] = value;
            branchDomains[bestCell] = 1 << value;

            DecisionNode child = search(branchBoard, branchDomains, affectedArcs, 20, state, false);
            if (child != null) {
                System.arraycopy(branchBoard, 0, board, 0, 81);
                System.arraycopy(branchDomains, 0, domains, 0, 81);
                return new DecisionNode(bestCell, value, Arrays.copyOf(rejected, rejectedCount), child);
            }
            rejected[rejectedCount++] = value;
        }

        if (isRoot) {
            state.rootFailedCell = bestCell;
            state.rootRejectedValues = Arrays.copyOf(rejected, rejectedCount);
        }
        return null;
    }

    private boolean runAc3Search(int[] domains, int[] board, int[] startingArcs, int startingArcCount, SearchState state) {
        int[] queue = state.queue;
        System.arraycopy(startingArcs, 0, queue, 0, startingArcCount);
        int head = 0;
        int tail = startingArcCount;

        while (head != tail) {
            int packed = queue[head];
            head = (head + 1) & QUEUE_MASK;
            int c1 = packed >> 7;
            int c2 = packed & 127;

            state.totalArcChecks++;
            boolean recordLog = state.arcLog.size() < MAX_ARC_LOG_ENTRIES;
            if (!recordLog) {
                state.arcLogTruncated = true;
            }

            int d2 = domains[c2];
            if (d2 == 0) {
                return false;
            }

            boolean revised = false;
            int removedDigit = 0;
            if ((d2 & (d2 - 1)) == 0) {
                int d1 = domains[c1];
                if ((d1 & d2) != 0) {
                    d1 &= ~d2;
                    domains[c1] = d1;
                    revised = true;
                    removedDigit = Integer.numberOfTrailingZeros(d2);
                }
            }

            int d1 = domains[c1];
            if (d1 == 0) {
                if (recordLog) {
                    List<Integer> removedList = revised ? List.of(removedDigit) : Collections.emptyList();
                    state.arcLog.add(SolveStep.arcCheck(
                            c1 / 9, c1 % 9, c2 / 9, c2 % 9,
                            revised, removedList, Collections.emptyList(), Collections.emptyList()));
                }
                return false;
            }

            List<Arc> addedArcs = recordLog ? (revised ? new ArrayList<>(19) : Collections.emptyList()) : null;
            if (revised) {
                int r1 = c1 / 9;
                int col1 = c1 % 9;
                for (int peer : PEERS[c1]) {
                    if (peer != c2) {
                        queue[tail] = packArc(peer, c1);
                        tail = (tail + 1) & QUEUE_MASK;
                        if (recordLog) {
                            addedArcs.add(new Arc(peer / 9, peer % 9, r1, col1));
                        }
                    }
                }
            }

            if (recordLog) {
                List<Integer> removedList = revised ? List.of(removedDigit) : Collections.emptyList();
                state.arcLog.add(SolveStep.arcCheck(
                        c1 / 9, c1 % 9, c2 / 9, c2 % 9,
                        revised, removedList, maskToList(d1), addedArcs));
            }

            if (revised && (d1 & (d1 - 1)) == 0 && board[c1] == 0) {
                board[c1] = Integer.numberOfTrailingZeros(d1);
            }
        }
        return true;
    }

    /** Replays only the winning path (or root propagation on unsolvable inputs) to build the UI step timeline. */
    private List<SolveStep> replayPath(int[][] initialBoard, DecisionNode solutionPath,
                                       int rootFailedCell, int[] rootRejectedValues) {
        List<SolveStep> steps = new ArrayList<>();
        int[] board = flattenBoard(initialBoard);
        int[] domains = new int[81];
        if (!seedInitialDomains(board, domains, steps)) {
            return steps;
        }

        int[] queue = new int[QUEUE_CAPACITY];
        if (!runAc3Trace(domains, board, ROOT_ARCS, ROOT_ARCS.length, queue, steps)) {
            return steps;
        }

        if (solutionPath == null) {
            if (rootFailedCell >= 0 && rootRejectedValues != null) {
                int r = rootFailedCell / 9;
                int c = rootFailedCell % 9;
                List<Integer> remaining = maskToList(domains[rootFailedCell]);
                for (int rej : rootRejectedValues) {
                    steps.add(new SolveStep(r, c, r, c, rej, 0, new ArrayList<>(remaining), "BACKTRACK"));
                }
            }
            return steps;
        }

        int[] affectedArcs = new int[20];
        DecisionNode node = solutionPath;
        while (node != null && node != DecisionNode.SOLVED) {
            int cell = node.cell;
            int r = cell / 9;
            int c = cell % 9;
            if (node.rejectedValues.length > 0) {
                List<Integer> remaining = maskToList(domains[cell]);
                for (int rej : node.rejectedValues) {
                    steps.add(new SolveStep(r, c, r, c, rej, 0, new ArrayList<>(remaining), "BACKTRACK"));
                }
            }

            board[cell] = node.chosenValue;
            domains[cell] = 1 << node.chosenValue;
            steps.add(new SolveStep(r, c, r, c, 0, node.chosenValue, List.of(node.chosenValue), "GUESS"));

            int[] peers = PEERS[cell];
            for (int k = 0; k < 20; k++) {
                affectedArcs[k] = packArc(peers[k], cell);
            }
            runAc3Trace(domains, board, affectedArcs, 20, queue, steps);
            node = node.next;
        }
        return steps;
    }

    private boolean runAc3Trace(int[] domains, int[] board, int[] startingArcs, int startingArcCount,
                                int[] queue, List<SolveStep> steps) {
        System.arraycopy(startingArcs, 0, queue, 0, startingArcCount);
        int head = 0;
        int tail = startingArcCount;

        while (head != tail) {
            int packed = queue[head];
            head = (head + 1) & QUEUE_MASK;
            int c1 = packed >> 7;
            int c2 = packed & 127;
            int r1 = c1 / 9, col1 = c1 % 9;
            int r2 = c2 / 9, col2 = c2 % 9;

            int d2 = domains[c2];
            if (d2 == 0) return false;

            boolean revised = false;
            int removedDigit = 0;
            if ((d2 & (d2 - 1)) == 0) {
                int d1 = domains[c1];
                if ((d1 & d2) != 0) {
                    d1 &= ~d2;
                    domains[c1] = d1;
                    revised = true;
                    removedDigit = Integer.numberOfTrailingZeros(d2);
                    steps.add(new SolveStep(r1, col1, r2, col2, removedDigit, 0, maskToList(d1), "REVISE"));
                }
            }

            int d1 = domains[c1];
            if (d1 == 0) {
                List<Integer> removedList = revised ? List.of(removedDigit) : Collections.emptyList();
                steps.add(SolveStep.arcCheck(r1, col1, r2, col2, revised, removedList,
                        Collections.emptyList(), Collections.emptyList()));
                return false;
            }

            List<Arc> addedArcs = revised ? new ArrayList<>(19) : Collections.emptyList();
            if (revised) {
                for (int peer : PEERS[c1]) {
                    if (peer != c2) {
                        queue[tail] = packArc(peer, c1);
                        tail = (tail + 1) & QUEUE_MASK;
                        addedArcs.add(new Arc(peer / 9, peer % 9, r1, col1));
                    }
                }
            }

            List<Integer> removedList = revised ? List.of(removedDigit) : Collections.emptyList();
            List<Integer> remaining = maskToList(d1);
            steps.add(SolveStep.arcCheck(r1, col1, r2, col2, revised, removedList, remaining, addedArcs));

            if (revised && (d1 & (d1 - 1)) == 0 && board[c1] == 0) {
                int value = Integer.numberOfTrailingZeros(d1);
                board[c1] = value;
                steps.add(new SolveStep(r1, col1, r2, col2, 0, value, remaining, "ASSIGN"));
            }
        }
        return true;
    }

    private boolean seedInitialDomains(int[] board, int[] domains, List<SolveStep> steps) {
        for (int i = 0; i < 81; i++) {
            if (board[i] != 0) {
                domains[i] = 1 << board[i];
            } else {
                int mask = ALL_DIGITS_MASK;
                for (int peer : PEERS[i]) {
                    int val = board[peer];
                    if (val != 0) {
                        mask &= ~(1 << val);
                    }
                }
                if (mask == 0) {
                    return false;
                }
                domains[i] = mask;
                if ((mask & (mask - 1)) == 0) {
                    int value = Integer.numberOfTrailingZeros(mask);
                    board[i] = value;
                    if (steps != null) {
                        int r = i / 9;
                        int c = i % 9;
                        steps.add(new SolveStep(r, c, r, c, 0, value, List.of(value), "ASSIGN"));
                    }
                }
            }
        }
        return true;
    }

    private int unassignedDegree(int[] board, int cell) {
        int degree = 0;
        for (int peer : PEERS[cell]) {
            if (board[peer] == 0) degree++;
        }
        return degree;
    }

    private int[] orderCandidatesLcv(int[] board, int[] domains, int cell, int count) {
        int[] values = new int[count];
        int[] impact = new int[count];
        int mask = domains[cell];
        int n = 0;
        int[] peers = PEERS[cell];
        for (int d = 1; d <= 9; d++) {
            int bit = 1 << d;
            if ((mask & bit) != 0) {
                int ruledOut = 0;
                for (int peer : peers) {
                    if (board[peer] == 0 && (domains[peer] & bit) != 0) {
                        ruledOut++;
                    }
                }
                values[n] = d;
                impact[n] = ruledOut;
                n++;
            }
        }
        for (int i = 1; i < n; i++) {
            int val = values[i];
            int score = impact[i];
            int j = i - 1;
            while (j >= 0 && impact[j] > score) {
                values[j + 1] = values[j];
                impact[j + 1] = impact[j];
                j--;
            }
            values[j + 1] = val;
            impact[j + 1] = score;
        }
        return values;
    }

    private static int packArc(int c1, int c2) {
        return (c1 << 7) | c2;
    }

    private static List<Integer> maskToList(int mask) {
        if (mask == 0) return Collections.emptyList();
        List<Integer> list = new ArrayList<>(Integer.bitCount(mask));
        int m = mask;
        while (m != 0) {
            int bit = m & -m;
            list.add(Integer.numberOfTrailingZeros(bit));
            m ^= bit;
        }
        return list;
    }

    private static int[][] buildPeers() {
        int[][] table = new int[81][20];
        for (int i = 0; i < 81; i++) {
            int row = i / 9;
            int col = i % 9;
            boolean[] seen = new boolean[81];
            seen[i] = true;
            int idx = 0;
            for (int k = 0; k < 9; k++) {
                int rowPeer = row * 9 + k;
                if (!seen[rowPeer]) {
                    table[i][idx++] = rowPeer;
                    seen[rowPeer] = true;
                }
                int colPeer = k * 9 + col;
                if (!seen[colPeer]) {
                    table[i][idx++] = colPeer;
                    seen[colPeer] = true;
                }
            }
            int br = (row / 3) * 3;
            int bc = (col / 3) * 3;
            for (int r = br; r < br + 3; r++) {
                for (int c = bc; c < bc + 3; c++) {
                    int boxPeer = r * 9 + c;
                    if (!seen[boxPeer]) {
                        table[i][idx++] = boxPeer;
                        seen[boxPeer] = true;
                    }
                }
            }
        }
        return table;
    }

    private static int[] buildRootArcs() {
        int[] arcs = new int[81 * 20];
        int idx = 0;
        for (int i = 0; i < 81; i++) {
            for (int peer : PEERS[i]) {
                arcs[idx++] = packArc(i, peer);
            }
        }
        return arcs;
    }

    private boolean isValidInput(int[][] board) {
        if (board == null || board.length != 9) return false;
        for (int[] row : board) if (row == null || row.length != 9) return false;
        for (int r = 0; r < 9; r++) {
            for (int c = 0; c < 9; c++) {
                int value = board[r][c];
                if (value < 0 || value > 9) return false;
                if (value != 0 && !backtrackingService.isValidPlacement(board, r, c, value)) return false;
            }
        }
        return true;
    }

    private int[] flattenBoard(int[][] board) {
        int[] flat = new int[81];
        for (int r = 0; r < 9; r++) {
            System.arraycopy(board[r], 0, flat, r * 9, 9);
        }
        return flat;
    }

    private int[][] unflattenBoard(int[] flat) {
        int[][] board = new int[9][9];
        for (int r = 0; r < 9; r++) {
            System.arraycopy(flat, r * 9, board[r], 0, 9);
        }
        return board;
    }

    private int[][] copyBoard(int[][] source) {
        int[][] copy = new int[9][9];
        for (int r = 0; r < 9; r++) System.arraycopy(source[r], 0, copy[r], 0, 9);
        return copy;
    }

    private int[][] safeCopy(int[][] source) {
        if (source == null || source.length != 9) return new int[9][9];
        for (int[] row : source) if (row == null || row.length != 9) return new int[9][9];
        return copyBoard(source);
    }

    private SolveResponse response(boolean solved, boolean consistent, int[][] board,
                                   List<SolveStep> steps, long started, String message) {
        return new SolveResponse(solved, consistent, board, steps, (System.nanoTime() - started) / 1_000_000, message);
    }

    private static final class SearchState {
        final int[] queue = new int[QUEUE_CAPACITY];
        final List<SolveStep> arcLog = new ArrayList<>();
        long totalArcChecks = 0;
        boolean arcLogTruncated = false;
        int rootFailedCell = -1;
        int[] rootRejectedValues = null;
    }

    private static final class DecisionNode {
        static final DecisionNode SOLVED = new DecisionNode(-1, 0, new int[0], null);
        final int cell;
        final int chosenValue;
        final int[] rejectedValues;
        final DecisionNode next;

        DecisionNode(int cell, int chosenValue, int[] rejectedValues, DecisionNode next) {
            this.cell = cell;
            this.chosenValue = chosenValue;
            this.rejectedValues = rejectedValues;
            this.next = next;
        }
    }
}
