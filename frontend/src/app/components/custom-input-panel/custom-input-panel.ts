import { Component, EventEmitter, Input, Output } from '@angular/core';
import { CommonModule } from '@angular/common';
import { GameMode } from '../../models/sudoku.models';

@Component({
  selector: 'app-custom-input-panel',
  standalone: true,
  imports: [CommonModule],
  templateUrl: './custom-input-panel.html',
  styleUrl: './custom-input-panel.css'
})
export class CustomInputPanelComponent {
  @Input() mode: GameMode = 'custom-input';
  @Input() validationMessage = '';
  @Input() isBoardValid: boolean | null = null;
  @Input() mistakes = 0;

  @Output() clearBoardClicked = new EventEmitter<void>();
  @Output() validateAndSolveClicked = new EventEmitter<void>();
  @Output() newPlayPuzzleClicked = new EventEmitter<void>();

  onClearBoard(): void {
    this.clearBoardClicked.emit();
  }

  onValidateAndSolve(): void {
    this.validateAndSolveClicked.emit();
  }

  onNewPlayPuzzle(): void {
    this.newPlayPuzzleClicked.emit();
  }
}
