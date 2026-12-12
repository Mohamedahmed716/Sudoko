export type GameMode = 'ai-solve' | 'custom-input' | 'interactive';
export type Difficulty = 'easy' | 'intermediate' | 'hard';

export interface SolverArc {
  r1: number;
  c1: number;
  r2: number;
  c2: number;
}

export interface SolveStep {
  row: number;
  col: number;
  neighborRow: number;
  neighborCol: number;
  removedValue: number;
  assignedValue: number;
  remainingDomain: number[];
  domainChanged: boolean;
  removedValues: number[];
  addedArcs: SolverArc[];
  action: 'ARC_CHECK' | 'REVISE' | 'ASSIGN' | 'GUESS' | 'BACKTRACK';
}

export interface SolveResponse {
  solved: boolean;
  arcConsistent: boolean;
  solvedBoard: number[][];
  steps: SolveStep[];
  arcLog?: SolveStep[];
  totalArcChecks?: number;
  arcLogTruncated?: boolean;
  timeMs: number;
  message: string;
}

export interface ValidateResponse {
  valid: boolean;
  message: string;
}

export interface MoveCheckResponse {
  valid: boolean;
  conflictReason: string;
}
