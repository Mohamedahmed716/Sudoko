import { ChangeDetectorRef, Component, HostListener, OnDestroy, OnInit } from '@angular/core';
import { CommonModule } from '@angular/common';
import { SudokuBoardComponent } from './components/sudoku-board/sudoku-board';
import { CustomInputPanelComponent } from './components/custom-input-panel/custom-input-panel';
import { SudokuService } from './services/sudoku.service';
import { Difficulty, GameMode, SolveStep } from './models/sudoku.models';

@Component({
  selector: 'app-root',
  standalone: true,
  imports: [CommonModule, SudokuBoardComponent, CustomInputPanelComponent],
  templateUrl: './app.html',
  styleUrl: './app.css'
})
export class App implements OnInit, OnDestroy {
  mode: GameMode = 'ai-solve';
  difficulty: Difficulty = 'easy';

  board: number[][] = [];
  initialBoard: number[][] = [];
  domains: number[][][] = [];
  conflictCells: boolean[][] = [];

  selectedCell: { row: number; col: number } | null = null;
  activeAc3Cell: { row: number; col: number } | null = null;
  showDomains = true;

  // ac-3 solver trace state
  steps: SolveStep[] = [];
  arcLog: SolveStep[] = [];
  totalArcChecks = 0;
  arcLogTruncated = false;
  arcLogVisibleCount = 100;
  solvedBoard: number[][] | null = null;
  hasAttemptedSolve = false;
  currentStepIndex = 0;
  isPlaying = false;
  solveTimeMs: number | null = null;
  solverMessage = '';
  private playTimer: ReturnType<typeof setInterval> | null = null;

  // member 2 state for mode 2 and bonus
  validationMessage = '';
  isBoardValid: boolean | null = null;
  mistakes = 0;
  private puzzleLoadId = 0;

  digits = [1, 2, 3, 4, 5, 6, 7, 8, 9];

  constructor(
    private sudokuService: SudokuService,
    private cdr: ChangeDetectorRef
  ) {}

  ngOnInit(): void {
    this.initEmptyGrid();
    this.loadNewPuzzle();
  }

  ngOnDestroy(): void {
    this.stopPlayback();
  }

  switchMode(newMode: GameMode): void {
    this.stopPlayback();
    this.mode = newMode;
    this.selectedCell = null;
    this.activeAc3Cell = null;
    this.solverMessage = '';
    this.validationMessage = '';
    this.isBoardValid = null;

    if (newMode === 'custom-input') {
      this.clearBoard();
    } else {
      this.loadNewPuzzle();
    }
  }

  setDifficulty(diff: Difficulty): void {
    this.difficulty = diff;
    this.loadNewPuzzle();
  }

  loadNewPuzzle(): void {
    const loadId = ++this.puzzleLoadId;
    this.stopPlayback();
    this.steps = [];
    this.arcLog = [];
    this.totalArcChecks = 0;
    this.arcLogTruncated = false;
    this.arcLogVisibleCount = 100;
    this.solvedBoard = null;
    this.hasAttemptedSolve = false;
    this.currentStepIndex = 0;
    this.solveTimeMs = null;
    this.solverMessage = '';
    this.validationMessage = '';
    this.isBoardValid = null;
    this.activeAc3Cell = null;
    this.mistakes = 0;
    this.resetConflicts();

    this.sudokuService.generatePuzzle(this.difficulty).subscribe({
      next: (grid) => {
        if (loadId !== this.puzzleLoadId) return;
        this.initialBoard = this.copyGrid(grid);
        this.board = this.copyGrid(grid);
        this.initDomainsFromBoard(this.board);
        this.cdr.detectChanges();
      },
      error: () => {
        if (loadId !== this.puzzleLoadId) return;
        this.solverMessage = 'Could not reach backend on localhost:8080.';
        if (this.mode === 'interactive') {
          this.validationMessage = 'Could not reach backend on localhost:8080.';
          this.isBoardValid = false;
        }
        this.cdr.detectChanges();
      }
    });
  }

  solveWithAc3(autoFinish = false): void {
    const loadId = this.puzzleLoadId;
    this.stopPlayback();
    this.board = this.copyGrid(this.initialBoard);
    this.initDomainsFromBoard(this.board);
    this.steps = [];
    this.arcLog = [];
    this.totalArcChecks = 0;
    this.arcLogTruncated = false;
    this.arcLogVisibleCount = 100;
    this.solvedBoard = null;
    this.hasAttemptedSolve = false;
    this.currentStepIndex = 0;
    this.activeAc3Cell = null;
    this.cdr.detectChanges();

    this.sudokuService.solveWithAc3(this.initialBoard).subscribe({
      next: (res) => {
        if (loadId !== this.puzzleLoadId) return;
        this.steps = res.steps || [];
        this.arcLog = res.arcLog || [];
        this.totalArcChecks = res.totalArcChecks ?? this.arcLog.length;
        this.arcLogTruncated = !!res.arcLogTruncated;
        this.arcLogVisibleCount = 100;
        this.solvedBoard = res.solved && res.solvedBoard ? this.copyGrid(res.solvedBoard) : null;
        this.hasAttemptedSolve = true;
        this.solveTimeMs = res.timeMs;

        if (autoFinish) {
          this.solverMessage = res.message;
          if (this.solvedBoard) {
            if (this.mode === 'custom-input') {
              this.validationMessage = 'Board is valid and solved.';
              this.isBoardValid = true;
            }
            this.finishInstantly();
          } else {
            if (this.mode === 'custom-input') {
              this.validationMessage = res.message;
              this.isBoardValid = false;
            }
            this.cdr.detectChanges();
          }
          return;
        }

        this.solverMessage = this.steps.length > 0
          ? `${res.message} Use "Next Step" or "Finish All".`
          : res.message;
        this.cdr.detectChanges();
      },
      error: () => {
        if (loadId !== this.puzzleLoadId) return;
        this.solverMessage = 'Error calling /api/sudoku/solve.';
        if (this.mode === 'custom-input') {
          this.validationMessage = 'Board is valid, but could not solve with the backend.';
          this.isBoardValid = false;
        }
        this.cdr.detectChanges();
      }
    });
  }

  startPlayback(): void {
    if (this.currentStepIndex >= this.steps.length) return;
    this.isPlaying = true;
    this.cdr.detectChanges();
    this.playTimer = setInterval(() => {
      if (this.currentStepIndex < this.steps.length) {
        this.stepForward();
      } else {
        this.stopPlayback();
      }
    }, 80);
  }

  stopPlayback(): void {
    this.isPlaying = false;
    if (this.playTimer) {
      clearInterval(this.playTimer);
      this.playTimer = null;
    }
    this.cdr.detectChanges();
  }

  stepForward(): void {
    if (this.currentStepIndex >= this.steps.length) {
      this.stopPlayback();
      this.activeAc3Cell = null;
      this.cdr.detectChanges();
      return;
    }
    const step = this.steps[this.currentStepIndex];
    this.activeAc3Cell = { row: step.row, col: step.col };
    this.domains[step.row][step.col] = [...step.remainingDomain];
    if ((step.action === 'ASSIGN' || step.action === 'GUESS') && step.assignedValue !== 0) {
      this.board[step.row][step.col] = step.assignedValue;
      this.removeFromPeerDomains(step.row, step.col, step.assignedValue);
    } else if (step.action === 'BACKTRACK') {
      this.board[step.row][step.col] = 0;
      this.initDomainsFromBoard(this.board);
    }
    this.currentStepIndex++;

    if (this.currentStepIndex >= this.steps.length) {
      this.stopPlayback();
      this.activeAc3Cell = null;
    }
    this.cdr.detectChanges();
  }

  finishInstantly(): void {
    this.stopPlayback();
    while (this.currentStepIndex < this.steps.length) {
      const step = this.steps[this.currentStepIndex];
      this.domains[step.row][step.col] = [...step.remainingDomain];
      if ((step.action === 'ASSIGN' || step.action === 'GUESS') && step.assignedValue !== 0) {
        this.board[step.row][step.col] = step.assignedValue;
      } else if (step.action === 'BACKTRACK') {
        this.board[step.row][step.col] = 0;
      }
      this.currentStepIndex++;
    }
    if (this.solvedBoard) {
      this.board = this.copyGrid(this.solvedBoard);
      this.initDomainsFromBoard(this.board);
    }
    this.activeAc3Cell = null;
    this.cdr.detectChanges();
  }

  showMoreArcLog(): void {
    this.arcLogVisibleCount = Math.min(this.arcLogVisibleCount + 100, this.arcLog.length);
    this.cdr.detectChanges();
  }

  get displayedArcLogCount(): number {
    return Math.min(this.arcLogVisibleCount, this.arcLog.length);
  }

  resetBoard(): void {
    this.stopPlayback();
    this.board = this.copyGrid(this.initialBoard);
    this.initDomainsFromBoard(this.board);
    this.steps = [];
    this.arcLog = [];
    this.totalArcChecks = 0;
    this.arcLogTruncated = false;
    this.arcLogVisibleCount = 100;
    this.solvedBoard = null;
    this.hasAttemptedSolve = false;
    this.currentStepIndex = 0;
    this.solveTimeMs = null;
    this.solverMessage = '';
    this.activeAc3Cell = null;
    this.cdr.detectChanges();
  }

  resetToInitialClues(): void {
    this.stopPlayback();
    this.board = this.copyGrid(this.initialBoard);
    this.initDomainsFromBoard(this.board);
    this.currentStepIndex = 0;
    this.activeAc3Cell = null;
    this.cdr.detectChanges();
  }

  onCellSelected(pos: { row: number; col: number }): void {
    this.selectedCell = pos;
  }

  onNumberInput(num: number): void {
    if (!this.selectedCell) return;
    const { row, col } = this.selectedCell;

    if (this.mode === 'custom-input') {
      this.handleCustomBoardInput(row, col, num);
    } else if (this.mode === 'interactive') {
      this.handleInteractiveMove(row, col, num);
    }
  }

  @HostListener('window:keydown', ['$event'])
  handleKeyDown(event: KeyboardEvent): void {
    if (!this.selectedCell) return;
    if (event.key >= '1' && event.key <= '9') {
      this.onNumberInput(Number(event.key));
    } else if (event.key === 'Backspace' || event.key === 'Delete' || event.key === '0') {
      this.onNumberInput(0);
    }
  }

  clearBoard(): void {
    this.puzzleLoadId++;
    this.stopPlayback();
    this.initEmptyGrid();
    this.steps = [];
    this.arcLog = [];
    this.totalArcChecks = 0;
    this.arcLogTruncated = false;
    this.arcLogVisibleCount = 100;
    this.solvedBoard = null;
    this.hasAttemptedSolve = false;
    this.currentStepIndex = 0;
    this.solveTimeMs = null;
    this.solverMessage = '';
    this.activeAc3Cell = null;
    this.validationMessage = '';
    this.isBoardValid = null;
    this.cdr.detectChanges();
  }

  handleCustomBoardInput(row: number, col: number, num: number): void {
    if (row < 0 || row > 8 || col < 0 || col > 8 || num < 0 || num > 9) return;
    this.puzzleLoadId++;
    this.stopPlayback();
    if (this.hasAttemptedSolve) {
      this.board = this.copyGrid(this.initialBoard);
    }
    this.board[row][col] = num;
    this.initialBoard[row][col] = num;
    this.steps = [];
    this.arcLog = [];
    this.totalArcChecks = 0;
    this.arcLogTruncated = false;
    this.arcLogVisibleCount = 100;
    this.solvedBoard = null;
    this.hasAttemptedSolve = false;
    this.currentStepIndex = 0;
    this.solveTimeMs = null;
    this.solverMessage = '';
    this.activeAc3Cell = null;
    this.validationMessage = '';
    this.isBoardValid = null;
    this.resetConflicts();
    this.initDomainsFromBoard(this.board);
    this.cdr.detectChanges();
  }

  validateAndSolveCustomBoard(): void {
    const loadId = this.puzzleLoadId;
    this.stopPlayback();
    this.board = this.copyGrid(this.initialBoard);
    this.initDomainsFromBoard(this.board);
    this.steps = [];
    this.arcLog = [];
    this.totalArcChecks = 0;
    this.arcLogTruncated = false;
    this.arcLogVisibleCount = 100;
    this.solvedBoard = null;
    this.hasAttemptedSolve = false;
    this.currentStepIndex = 0;
    this.solveTimeMs = null;
    this.solverMessage = '';
    this.activeAc3Cell = null;
    this.cdr.detectChanges();

    this.sudokuService.validateBoard(this.initialBoard).subscribe({
      next: (res) => {
        if (loadId !== this.puzzleLoadId) return;
        this.isBoardValid = res.valid;
        this.validationMessage = res.message;
        this.cdr.detectChanges();
        if (res.valid) {
          this.solveWithAc3(true);
        }
      },
      error: () => {
        if (loadId !== this.puzzleLoadId) return;
        this.validationMessage = 'Could not validate the board with the backend.';
        this.isBoardValid = false;
        this.cdr.detectChanges();
      }
    });
  }

  // interactive play mode (bonus)
  handleInteractiveMove(row: number, col: number, num: number): void {
    if (this.initialBoard[row][col] !== 0) {
      return;
    }

    if (num === 0) {
      this.board[row][col] = 0;
      this.conflictCells[row][col] = false;
      this.validationMessage = '';
      this.isBoardValid = null;
      this.initDomainsFromBoard(this.board);
      this.cdr.detectChanges();
      return;
    }

    const loadId = this.puzzleLoadId;

    // Validate constraints and check dynamically that the board remains solvable after this move.
    this.sudokuService.checkMove(this.getValidPlayBoard(), row, col, num).subscribe({
      next: (res) => {
        if (loadId !== this.puzzleLoadId) return;
        this.board[row][col] = num;
        if (!res.valid) {
          this.conflictCells[row][col] = true;
          this.mistakes++;
          this.initDomainsFromBoard(this.board);
          this.validationMessage = res.conflictReason || 'Move leaves no valid solution!';
          this.isBoardValid = false;
        } else {
          this.conflictCells[row][col] = false;
          this.initDomainsFromBoard(this.board);
          if (this.isInteractiveWin()) {
            this.validationMessage = 'Puzzle completed with ' + this.mistakes + ' mistake(s)!';
            this.isBoardValid = true;
          } else {
            this.validationMessage = '';
            this.isBoardValid = null;
          }
        }
        this.cdr.detectChanges();
      },
      error: () => {
        if (loadId !== this.puzzleLoadId) return;
        this.validationMessage = 'Could not check move with backend.';
        this.isBoardValid = false;
        this.cdr.detectChanges();
      }
    });
  }

  private getValidPlayBoard(): number[][] {
    return this.board.map((rowVals, r) =>
      rowVals.map((val, c) => (this.conflictCells?.[r]?.[c] ? 0 : val))
    );
  }

  private isInteractiveWin(): boolean {
    for (let r = 0; r < 9; r++) {
      for (let c = 0; c < 9; c++) {
        if (this.board[r][c] === 0 || this.conflictCells[r][c]) {
          return false;
        }
      }
    }
    return true;
  }

  private initEmptyGrid(): void {
    this.board = Array.from({ length: 9 }, () => Array(9).fill(0));
    this.initialBoard = Array.from({ length: 9 }, () => Array(9).fill(0));
    this.initDomainsFromBoard(this.board);
    this.resetConflicts();
  }

  private resetConflicts(): void {
    this.conflictCells = Array.from({ length: 9 }, () => Array(9).fill(false));
  }

  private initDomainsFromBoard(grid: number[][]): void {
    this.domains = Array.from({ length: 9 }, (_, r) =>
      Array.from({ length: 9 }, (_, c) => {
        if (grid[r][c] !== 0) {
          return [grid[r][c]];
        }
        return this.getValidCandidates(grid, r, c);
      })
    );
  }

  private getValidCandidates(grid: number[][], row: number, col: number): number[] {
    const used = new Set<number>();
    for (let i = 0; i < 9; i++) {
      if (grid[row][i] !== 0 && !this.conflictCells?.[row]?.[i]) used.add(grid[row][i]);
      if (grid[i][col] !== 0 && !this.conflictCells?.[i]?.[col]) used.add(grid[i][col]);
    }
    const boxR = Math.floor(row / 3) * 3;
    const boxC = Math.floor(col / 3) * 3;
    for (let r = boxR; r < boxR + 3; r++) {
      for (let c = boxC; c < boxC + 3; c++) {
        if (grid[r][c] !== 0 && !this.conflictCells?.[r]?.[c]) used.add(grid[r][c]);
      }
    }
    return [1, 2, 3, 4, 5, 6, 7, 8, 9].filter((n) => !used.has(n));
  }

  private removeFromPeerDomains(row: number, col: number, value: number): void {
    const boxR = Math.floor(row / 3) * 3;
    const boxC = Math.floor(col / 3) * 3;
    for (let r = 0; r < 9; r++) {
      for (let c = 0; c < 9; c++) {
        if (r === row && c === col) continue;
        const sameBox = r >= boxR && r < boxR + 3 && c >= boxC && c < boxC + 3;
        if (r === row || c === col || sameBox) {
          this.domains[r][c] = this.domains[r][c].filter((v) => v !== value);
        }
      }
    }
  }

  private copyGrid(grid: number[][]): number[][] {
    return grid.map((row) => [...row]);
  }
}
