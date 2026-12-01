# Sudoku CSP Solver (Assignment 2 - Part B)

Full-stack Sudoku constraint-satisfaction solver with an Angular frontend and Spring Boot backend.

## Features

- AC-3 domain propagation over Sudoku row, column, and box constraints.
- Recursive backtracking when propagation reaches a stable state with empty cells. The solver chooses the unfilled cell with the smallest domain, tries a value, and runs AC-3 again under that choice.
- Board validation for malformed boards, conflicting clues, and unsolvable inputs.
- Random solvable puzzle generation with easy, intermediate, and hard clue-count bands. Puzzle uniqueness and exact solver effort are not guaranteed by the difficulty label.
- Complete per-arc AC-3 log showing every checked arc, whether its source domain changed, removed values, the new domain, and arcs requeued as a result; the UI reveals the log in batches.
- Animated solver timeline showing forced assignments, guesses, and backtracks.
- Custom board input and an interactive play mode with move-conflict feedback.

## Run the application

### Backend

```bash
cd backend
mvn spring-boot:run
```

The backend listens on `http://localhost:8080`.

### Frontend

```bash
cd frontend
npm ci
npm start
```

The Angular development server listens on `http://localhost:4200`.

In AI Solver mode, choose a difficulty, select **New Puzzle**, then **Solve with AC-3 + Backtracking**. Use Next Step or Auto Play to follow the trace. In Custom Board mode, enter clues and choose **Validate & Solve**.

## Report files

- `REPORT.md`: editable Markdown version.
- `report.tex`: LaTeX source.
- `output/pdf/Assignment_2_Part_B_Report.pdf`: compiled report with measured sample runs, decision traces, and timing comparison.

Compile the PDF from the project root with:

```bash
mkdir -p output/pdf
pdflatex -interaction=nonstopmode -halt-on-error \
  -jobname=Assignment_2_Part_B_Report -output-directory=output/pdf report.tex
```
