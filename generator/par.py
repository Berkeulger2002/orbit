"""Exact minimum-swap solver for a level start state."""

from functools import lru_cache

def exact_par(start, solution):
    target = tuple(solution)

    # İlk yanlış hücreye doğru harfi getiren takasları özyinelemeli dener;
    # önbellek aynı tahta durumunun yeniden çözülmesini önler.
    @lru_cache(maxsize=None)
    def solve(board):
        wrong = next(
            (
                i for i, letter in enumerate(board)
                if letter != target[i]
            ),
            None,
        )

        if wrong is None:
            return 0

        options = []

        for other in range(wrong + 1, len(board)):
            if board[other] != target[wrong]:
                continue
            if board[other] == target[other]:
                continue

            changed = list(board)
            changed[wrong], changed[other] = (
                changed[other],
                changed[wrong],
            )
            options.append(1 + solve(tuple(changed)))

        return min(options)

    return solve(tuple(start))
