import { TestBed } from '@angular/core/testing';
import { of } from 'rxjs';
import { vi } from 'vitest';
import { App } from './app';
import { SudokuService } from './services/sudoku.service';
import { SolveResponse, ValidateResponse } from './models/sudoku.models';

function createEmptyGrid(): number[][] {
  return Array.from({ length: 9 }, () => Array(9).fill(0));
}

function createSolvedGrid(): number[][] {
  return [
    [5, 3, 4, 6, 7, 8, 9, 1, 2],
    [6, 7, 2, 1, 9, 5, 3, 4, 8],
    [1, 9, 8, 3, 4, 2, 5, 6, 7],
    [8, 5, 9, 7, 6, 1, 4, 2, 3],
    [4, 2, 6, 8, 5, 3, 7, 9, 1],
    [7, 1, 3, 9, 2, 4, 8, 5, 6],
    [9, 6, 1, 5, 3, 7, 2, 8, 4],
    [2, 8, 7, 4, 1, 9, 6, 3, 5],
    [3, 4, 5, 2, 8, 6, 1, 7, 9],
  ];
}

describe('App', () => {
  let sudokuServiceMock: {
    generatePuzzle: ReturnType<typeof vi.fn>;
    validateBoard: ReturnType<typeof vi.fn>;
    solveWithAc3: ReturnType<typeof vi.fn>;
    checkMove: ReturnType<typeof vi.fn>;
  };

  beforeEach(async () => {
    sudokuServiceMock = {
      generatePuzzle: vi.fn().mockReturnValue(of(createEmptyGrid())),
      validateBoard: vi.fn(),
      solveWithAc3: vi.fn(),
      checkMove: vi.fn(),
    };

    await TestBed.configureTestingModule({
      imports: [App],
      providers: [{ provide: SudokuService, useValue: sudokuServiceMock }],
    }).compileComponents();
  });

  it('should create the app', () => {
    const fixture = TestBed.createComponent(App);
    const app = fixture.componentInstance;
    expect(app).toBeTruthy();
  });

  it('should validate and immediately solve a valid custom board in Mode 2', () => {
    const solved = createSolvedGrid();
    const validateRes: ValidateResponse = { valid: true, message: 'Board is valid and solvable.' };
    const solveRes: SolveResponse = {
      solved: true,
      arcConsistent: true,
      solvedBoard: solved,
      steps: [
        {
          row: 0,
          col: 1,
          neighborRow: 0,
          neighborCol: 0,
          removedValue: 0,
          assignedValue: 3,
          remainingDomain: [3],
          domainChanged: false,
          removedValues: [],
          addedArcs: [],
          action: 'ASSIGN',
        },
      ],
      arcLog: [],
      timeMs: 7,
      message: 'Solved using AC-3 propagation with backtracking when needed.',
    };

    sudokuServiceMock.validateBoard.mockReturnValue(of(validateRes));
    sudokuServiceMock.solveWithAc3.mockReturnValue(of(solveRes));

    const fixture = TestBed.createComponent(App);
    const app = fixture.componentInstance;
    fixture.detectChanges();

    app.switchMode('custom-input');
    app.handleCustomBoardInput(0, 0, 5);
    app.validateAndSolveCustomBoard();
    fixture.detectChanges();

    expect(sudokuServiceMock.validateBoard).toHaveBeenCalledTimes(1);
    expect(sudokuServiceMock.solveWithAc3).toHaveBeenCalledTimes(1);
    expect(app.isBoardValid).toBe(true);
    expect(app.hasAttemptedSolve).toBe(true);
    expect(app.board).toEqual(solved);
    expect(app.initialBoard[0][0]).toBe(5);
    expect(app.initialBoard[0][1]).toBe(0);
    expect(app.currentStepIndex).toBe(1);

    // Editing a cell after solving restores custom clues before applying the edit.
    app.handleCustomBoardInput(0, 1, 4);
    expect(app.hasAttemptedSolve).toBe(false);
    expect(app.board[0][0]).toBe(5);
    expect(app.board[0][1]).toBe(4);
    expect(app.board[0][2]).toBe(0);
  });

  it('should not solve when Mode 2 validation fails', () => {
    sudokuServiceMock.validateBoard.mockReturnValue(
      of({ valid: false, message: 'Board is invalid or unsolvable.' })
    );

    const fixture = TestBed.createComponent(App);
    const app = fixture.componentInstance;
    fixture.detectChanges();

    app.switchMode('custom-input');
    app.handleCustomBoardInput(0, 0, 5);
    app.handleCustomBoardInput(0, 1, 5);
    app.validateAndSolveCustomBoard();

    expect(sudokuServiceMock.validateBoard).toHaveBeenCalledTimes(1);
    expect(sudokuServiceMock.solveWithAc3).not.toHaveBeenCalled();
    expect(app.isBoardValid).toBe(false);
    expect(app.validationMessage).toBe('Board is invalid or unsolvable.');
    expect(app.hasAttemptedSolve).toBe(false);
  });

  it('should display total arc checks when arcLog is truncated on very hard puzzles', () => {
    const solved = createSolvedGrid();
    sudokuServiceMock.validateBoard.mockReturnValue(
      of({ valid: true, message: 'Board is valid and solvable.' })
    );
    sudokuServiceMock.solveWithAc3.mockReturnValue(
      of({
        solved: true,
        arcConsistent: true,
        solvedBoard: solved,
        steps: [],
        arcLog: [
          {
            row: 0,
            col: 1,
            neighborRow: 0,
            neighborCol: 0,
            removedValue: 0,
            assignedValue: 0,
            remainingDomain: [1, 2, 3],
            domainChanged: false,
            removedValues: [],
            addedArcs: [],
            action: 'ARC_CHECK',
          },
        ],
        totalArcChecks: 250000,
        arcLogTruncated: true,
        timeMs: 12,
        message: 'Solved using AC-3 propagation with backtracking when needed.',
      })
    );

    const fixture = TestBed.createComponent(App);
    const app = fixture.componentInstance;
    fixture.detectChanges();

    app.switchMode('custom-input');
    app.handleCustomBoardInput(0, 0, 5);
    app.validateAndSolveCustomBoard();
    fixture.detectChanges();

    expect(app.totalArcChecks).toBe(250000);
    expect(app.arcLogTruncated).toBe(true);
    const text = (fixture.nativeElement as HTMLElement).textContent || '';
    expect(text).toContain('250,000 arcs checked');
    expect(text).toContain('first 1 recorded');
  });
});
